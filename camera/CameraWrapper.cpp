/*
 * Copyright (C) 2015, The CyanogenMod Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

/**
* @file CameraWrapper.cpp
*
* This file wraps a vendor camera module.
*
*/

//#define LOG_NDEBUG 0

#define LOG_TAG "CameraWrapper"
#include <cutils/log.h>

#include <utils/threads.h>
#include <utils/String8.h>
#include <hardware/hardware.h>
#include <hardware/camera.h>
#include <camera/Camera.h>
#include <camera/CameraParameters.h>

#include <fcntl.h>
#include <unistd.h>

#include <chrono>
#include <list>
#include <mutex>
#include <thread>

static android::Mutex gCameraWrapperLock;
static camera_module_t *gVendorModule = 0;

static camera_notify_callback gUserNotifyCb = NULL;
static camera_data_callback gUserDataCb = NULL;
static camera_data_timestamp_callback gUserDataCbTimestamp = NULL;
static camera_request_memory gUserGetMemory = NULL;
static void *gUserCameraDevice = NULL;

static char **fixed_set_params = NULL;

static int camera_device_open(const hw_module_t *module, const char *name,
        hw_device_t **device);
static int camera_get_number_of_cameras(void);
static int camera_get_camera_info(int camera_id, struct camera_info *info);
static int camera_set_module_callbacks(const camera_module_callbacks_t *callbacks);
static int camera_set_torch_mode(const char *camera_id, bool enabled);
static int camera_device_close(hw_device_t *device);

static struct hw_module_methods_t camera_module_methods = {
    .open = camera_device_open
};

camera_module_t HAL_MODULE_INFO_SYM = {
    .common = {
         .tag = HARDWARE_MODULE_TAG,
         .module_api_version = CAMERA_MODULE_API_VERSION_2_4,
         .hal_api_version = HARDWARE_HAL_API_VERSION,
         .id = CAMERA_HARDWARE_MODULE_ID,
         .name = "G2 Camera Wrapper",
         .author = "The CyanogenMod Project",
         .methods = &camera_module_methods,
         .dso = NULL, /* remove compilation warnings */
         .reserved = {0}, /* remove compilation warnings */
    },
    .get_number_of_cameras = camera_get_number_of_cameras,
    .get_camera_info = camera_get_camera_info,
    .set_callbacks = camera_set_module_callbacks,
    .get_vendor_tag_ops = NULL, /* remove compilation warnings */
    .open_legacy = NULL, /* remove compilation warnings */
    .set_torch_mode = camera_set_torch_mode,
    .init = NULL, /* remove compilation warnings */
    .reserved = {0}, /* remove compilation warnings */
};

typedef struct wrapper_camera_device {
    camera_device_t base;
    int id;
    camera_device_t *vendor;
} wrapper_camera_device_t;

/*
 * The vendor HAL waits for the camera daemon without a timeout (a flash capture waits for the
 * pre-flash estimation). When the answer never comes, the call never returns: the provider,
 * cameraserver and the app stay blocked on it, every later open fails and the flash LED can
 * stay on until a reboot. A vendor call that exceeds its limit aborts the provider instead;
 * init restarts it together with the camera daemon (init.g2.rc), which ends the session and
 * releases the LED.
 */
struct PendingVendorCall {
    const char *name;
    std::chrono::steady_clock::time_point deadline;
};

static std::mutex gPendingVendorCallsLock;
static std::list<PendingVendorCall> gPendingVendorCalls;

static void vendor_call_watchdog()
{
    for (;;) {
        std::this_thread::sleep_for(std::chrono::seconds(1));
        std::lock_guard<std::mutex> lock(gPendingVendorCallsLock);
        const auto now = std::chrono::steady_clock::now();
        for (const PendingVendorCall &call : gPendingVendorCalls) {
            if (now > call.deadline) {
                LOG_ALWAYS_FATAL("vendor %s did not return; aborting to restart the camera HAL",
                        call.name);
            }
        }
    }
}

class VendorCallScope {
  public:
    VendorCallScope(const char *name) {
        static std::once_flag watchdogStarted;
        std::call_once(watchdogStarted, [] { std::thread(vendor_call_watchdog).detach(); });
        // A flash capture spends several seconds in take_picture (pre-flash, focus) in low
        // light; the other calls return within a second or two.
        const auto limit = std::chrono::seconds(strcmp(name, "take_picture") ? 10 : 20);
        std::lock_guard<std::mutex> lock(gPendingVendorCallsLock);
        mCall = gPendingVendorCalls.insert(gPendingVendorCalls.end(),
                {name, std::chrono::steady_clock::now() + limit});
    }
    ~VendorCallScope() {
        std::lock_guard<std::mutex> lock(gPendingVendorCallsLock);
        gPendingVendorCalls.erase(mCall);
    }

  private:
    std::list<PendingVendorCall>::iterator mCall;
};

#define VENDOR_CALL(device, func, ...) ({ \
    wrapper_camera_device_t *__wrapper_dev = (wrapper_camera_device_t*) device; \
    VendorCallScope __scope(#func); \
    __wrapper_dev->vendor->ops->func(__wrapper_dev->vendor, ##__VA_ARGS__); \
})

#define CAMERA_ID(device) (((wrapper_camera_device_t *)(device))->id)

static int check_vendor_module()
{
    int rv = 0;
    ALOGV("%s", __FUNCTION__);

    if (gVendorModule)
        return 0;

    rv = hw_get_module_by_class("camera", "vendor",
            (const hw_module_t**)&gVendorModule);
    if (rv)
        ALOGE("failed to open vendor camera module");
    return rv;
}

static const char *KEY_EXPOSURE_TIME = "exposure-time";
static const char *KEY_EXPOSURE_TIME_VALUES = "exposure-time-values";

static char *camera_fixup_getparams(int id, const char *settings)
{
    bool videoMode = false;
    const char *exposureTimeValues = "0,1,500000,1000000,2000000,4000000,8000000,16000000,32000000,64000000";
    const char *supportedSceneModes = "auto,asd,landscape,snow,beach,sunset,night,portrait,backlight,sports,steadyphoto,flowers,candlelight,fireworks,party,night-portrait,theatre,action,AR";

    android::CameraParameters params;
    params.unflatten(android::String8(settings));

#if !LOG_NDEBUG
    ALOGV("%s: original parameters:", __FUNCTION__);
    params.dump();
#endif

    if (params.get(android::CameraParameters::KEY_RECORDING_HINT)) {
        videoMode = (!strcmp(params.get(
                android::CameraParameters::KEY_RECORDING_HINT), "true"));
    }

    if (!videoMode) {
        /* Back camera */
        if (id == 0) {
            /* Set supported exposure time values */
            params.set(KEY_EXPOSURE_TIME_VALUES, exposureTimeValues);
        }

        /* Front camera */
        if (id == 1) {
            /* Remove HDR scene mode */
            params.set(android::CameraParameters::KEY_SUPPORTED_SCENE_MODES,
                    supportedSceneModes);
        }
    }

#if !LOG_NDEBUG
    ALOGV("%s: fixed parameters:", __FUNCTION__);
    params.dump();
#endif

    android::String8 strParams = params.flatten();
    char *ret = strdup(strParams.c_str());

    return ret;
}

static char *camera_fixup_setparams(int id, const char *settings)
{
    bool videoMode = false;
    bool slowShutterMode = false;

    android::CameraParameters params;
    params.unflatten(android::String8(settings));

#if !LOG_NDEBUG
    ALOGV("%s: original parameters:", __FUNCTION__);
    params.dump();
#endif

    if (params.get(android::CameraParameters::KEY_RECORDING_HINT)) {
        videoMode = (!strcmp(params.get(
                android::CameraParameters::KEY_RECORDING_HINT), "true"));
    }

    if (params.get(KEY_EXPOSURE_TIME)) {
        slowShutterMode = (strcmp(params.get(KEY_EXPOSURE_TIME), "0"));
    }

#ifdef CAMERA_USE_VIDEO_CAF
    // Camera2 a1ec04a9f uses picture/touch AF during video preview. The legacy
    // f300 HAL never completes those scans with recording-hint=true; use its
    // native video CAF path, including its real focus-result callback.
    const char *focusMode = params.get(android::CameraParameters::KEY_FOCUS_MODE);
    if (videoMode && id == 0 && focusMode &&
            (!strcmp(focusMode, android::CameraParameters::FOCUS_MODE_AUTO) ||
             !strcmp(focusMode, android::CameraParameters::FOCUS_MODE_CONTINUOUS_PICTURE))) {
        params.set(android::CameraParameters::KEY_FOCUS_MODE,
                android::CameraParameters::FOCUS_MODE_CONTINUOUS_VIDEO);
    }
#endif

    /* Disable flash if slow shutter is enabled */
    if (!videoMode) {
        if (id == 0) {
            if (slowShutterMode) {
                params.set(android::CameraParameters::KEY_FLASH_MODE,
                        android::CameraParameters::FLASH_MODE_OFF);
            }
        }
    }

#if !LOG_NDEBUG
    ALOGV("%s: fixed parameters:", __FUNCTION__);
    params.dump();
#endif

    android::String8 strParams = params.flatten();
    if (fixed_set_params[id])
        free(fixed_set_params[id]);
    fixed_set_params[id] = strdup(strParams.c_str());
    char *ret = fixed_set_params[id];

    return ret;
}

/*
 * The flash LED of the rear camera is also the torch, driven through the torch-light device
 * of the camera flash driver. While a camera is open the HAL owns the LED, so the torch is off
 * and reported unavailable.
 */
static const char kTorchCameraId[] = "0";
static const char kTorchBrightnessPath[] = "/sys/class/leds/torch-light/brightness";

static std::mutex gTorchLock;
static const camera_module_callbacks_t *gModuleCallbacks = NULL;  // guarded by gTorchLock
static bool gTorchOn = false;                                     // guarded by gTorchLock
static int gOpenCameras = 0;                                      // guarded by gTorchLock

static int write_torch_brightness(bool on)
{
    int fd = open(kTorchBrightnessPath, O_WRONLY | O_CLOEXEC);
    if (fd < 0) {
        int err = errno;
        ALOGE("%s: cannot open %s: %s", __FUNCTION__, kTorchBrightnessPath, strerror(err));
        return -err;
    }
    // The LED limits the value to its maximum torch current.
    const char *value = on ? "255" : "0";
    ssize_t len = write(fd, value, strlen(value));
    int err = errno;
    close(fd);
    if (len < 0) {
        ALOGE("%s: cannot write %s: %s", __FUNCTION__, kTorchBrightnessPath, strerror(err));
        return -err;
    }
    return 0;
}

// Called without gTorchLock held: the provider forwards the status to cameraserver.
static void report_torch_status(int status)
{
    const camera_module_callbacks_t *callbacks;
    {
        std::lock_guard<std::mutex> lock(gTorchLock);
        callbacks = gModuleCallbacks;
    }
    if (callbacks && callbacks->torch_mode_status_change)
        callbacks->torch_mode_status_change(callbacks, kTorchCameraId, status);
}

static int camera_set_module_callbacks(const camera_module_callbacks_t *callbacks)
{
    std::lock_guard<std::mutex> lock(gTorchLock);
    gModuleCallbacks = callbacks;
    // A torch left on by a provider that died has no owner any more.
    write_torch_brightness(false);
    gTorchOn = false;
    return 0;
}

static int camera_set_torch_mode(const char *camera_id, bool enabled)
{
    if (!camera_id || strcmp(camera_id, kTorchCameraId))
        return -ENOSYS;
    {
        std::lock_guard<std::mutex> lock(gTorchLock);
        if (gOpenCameras > 0)
            return -EBUSY;
        int rv = write_torch_brightness(enabled);
        if (rv)
            return rv;
        gTorchOn = enabled;
    }
    report_torch_status(enabled ? TORCH_MODE_STATUS_AVAILABLE_ON
                                : TORCH_MODE_STATUS_AVAILABLE_OFF);
    return 0;
}

static void torch_camera_opening()
{
    {
        std::lock_guard<std::mutex> lock(gTorchLock);
        gOpenCameras++;
        if (gTorchOn) {
            write_torch_brightness(false);
            gTorchOn = false;
        }
    }
    report_torch_status(TORCH_MODE_STATUS_NOT_AVAILABLE);
}

static void torch_camera_closed()
{
    bool available;
    {
        std::lock_guard<std::mutex> lock(gTorchLock);
        available = --gOpenCameras == 0;
    }
    if (available)
        report_torch_status(TORCH_MODE_STATUS_AVAILABLE_OFF);
}

/*******************************************************************
 * implementation of camera_device_ops functions
 *******************************************************************/

static int camera_set_preview_window(struct camera_device *device,
        struct preview_stream_ops *window)
{
    if (!device)
        return -EINVAL;

    ALOGV("%s->%08X->%08X", __FUNCTION__, (uintptr_t)device,
            (uintptr_t)(((wrapper_camera_device_t*)device)->vendor));

    return VENDOR_CALL(device, set_preview_window, window);
}

// Legacy blobs may return a camera ID instead of the CameraDevice user pointer.
// Preserve the original pointer for the standard camera HAL callbacks.
static void camera_notify_cb(int32_t msg_type, int32_t ext1, int32_t ext2,
        void *user __unused) {
    gUserNotifyCb(msg_type, ext1, ext2, gUserCameraDevice);
}

static void camera_data_cb(int32_t msg_type, const camera_memory_t *data,
        unsigned int index, camera_frame_metadata_t *metadata, void *user __unused) {
    gUserDataCb(msg_type, data, index, metadata, gUserCameraDevice);
}

static void camera_data_cb_timestamp(int64_t timestamp, int32_t msg_type,
        const camera_memory_t *data, unsigned int index, void *user __unused) {
    gUserDataCbTimestamp(timestamp, msg_type, data, index, gUserCameraDevice);
}

static camera_memory_t *camera_get_memory(int fd, size_t buf_size,
        unsigned int num_bufs, void *user __unused) {
    return gUserGetMemory(fd, buf_size, num_bufs, gUserCameraDevice);
}

static void camera_set_callbacks(struct camera_device *device,
        camera_notify_callback notify_cb,
        camera_data_callback data_cb,
        camera_data_timestamp_callback data_cb_timestamp,
        camera_request_memory get_memory,
        void *user)
{
    if (!device)
        return;

    ALOGV("%s->%08X->%08X", __FUNCTION__, (uintptr_t)device,
            (uintptr_t)(((wrapper_camera_device_t*)device)->vendor));

    gUserNotifyCb = notify_cb;
    gUserDataCb = data_cb;
    gUserDataCbTimestamp = data_cb_timestamp;
    gUserGetMemory = get_memory;
    gUserCameraDevice = user;

    VENDOR_CALL(device, set_callbacks, camera_notify_cb, camera_data_cb,
            camera_data_cb_timestamp, camera_get_memory, user);
}

static void camera_enable_msg_type(struct camera_device *device,
        int32_t msg_type)
{
    if (!device)
        return;

    ALOGV("%s->%08X->%08X", __FUNCTION__, (uintptr_t)device,
            (uintptr_t)(((wrapper_camera_device_t*)device)->vendor));

    VENDOR_CALL(device, enable_msg_type, msg_type);
}

static void camera_disable_msg_type(struct camera_device *device,
        int32_t msg_type)
{
    if (!device)
        return;

    ALOGV("%s->%08X->%08X", __FUNCTION__, (uintptr_t)device,
            (uintptr_t)(((wrapper_camera_device_t*)device)->vendor));

    VENDOR_CALL(device, disable_msg_type, msg_type);
}

static int camera_msg_type_enabled(struct camera_device *device,
        int32_t msg_type)
{
    if (!device)
        return 0;

    ALOGV("%s->%08X->%08X", __FUNCTION__, (uintptr_t)device,
            (uintptr_t)(((wrapper_camera_device_t*)device)->vendor));

    return VENDOR_CALL(device, msg_type_enabled, msg_type);
}

static int camera_start_preview(struct camera_device *device)
{

    if (!device)
        return -EINVAL;

    ALOGV("%s->%08X->%08X", __FUNCTION__, (uintptr_t)device,
            (uintptr_t)(((wrapper_camera_device_t*)device)->vendor));

    return VENDOR_CALL(device, start_preview);
}

static void camera_stop_preview(struct camera_device *device)
{
    if (!device)
        return;

    ALOGV("%s->%08X->%08X", __FUNCTION__, (uintptr_t)device,
            (uintptr_t)(((wrapper_camera_device_t*)device)->vendor));

    VENDOR_CALL(device, stop_preview);
}

static int camera_preview_enabled(struct camera_device *device)
{
    if (!device)
        return -EINVAL;

    ALOGV("%s->%08X->%08X", __FUNCTION__, (uintptr_t)device,
            (uintptr_t)(((wrapper_camera_device_t*)device)->vendor));

    return VENDOR_CALL(device, preview_enabled);
}

static int camera_store_meta_data_in_buffers(struct camera_device *device,
        int enable)
{
    if (!device)
        return -EINVAL;

    ALOGV("%s->%08X->%08X", __FUNCTION__, (uintptr_t)device,
            (uintptr_t)(((wrapper_camera_device_t*)device)->vendor));

    return VENDOR_CALL(device, store_meta_data_in_buffers, enable);
}

static int camera_start_recording(struct camera_device *device)
{
    if (!device)
        return EINVAL;

    ALOGV("%s->%08X->%08X", __FUNCTION__, (uintptr_t)device,
            (uintptr_t)(((wrapper_camera_device_t*)device)->vendor));

    return VENDOR_CALL(device, start_recording);
}

static void camera_stop_recording(struct camera_device *device)
{
    if (!device)
        return;

    ALOGV("%s->%08X->%08X", __FUNCTION__, (uintptr_t)device,
            (uintptr_t)(((wrapper_camera_device_t*)device)->vendor));

    VENDOR_CALL(device, stop_recording);
}

static int camera_recording_enabled(struct camera_device *device)
{
    if (!device)
        return -EINVAL;

    ALOGV("%s->%08X->%08X", __FUNCTION__, (uintptr_t)device,
            (uintptr_t)(((wrapper_camera_device_t*)device)->vendor));

    return VENDOR_CALL(device, recording_enabled);
}

static void camera_release_recording_frame(struct camera_device *device,
        const void *opaque)
{
    if (!device)
        return;

    ALOGV("%s->%08X->%08X", __FUNCTION__, (uintptr_t)device,
            (uintptr_t)(((wrapper_camera_device_t*)device)->vendor));

    VENDOR_CALL(device, release_recording_frame, opaque);
}

static int camera_auto_focus(struct camera_device *device)
{
    if (!device)
        return -EINVAL;

    ALOGV("%s->%08X->%08X", __FUNCTION__, (uintptr_t)device,
            (uintptr_t)(((wrapper_camera_device_t*)device)->vendor));

    return VENDOR_CALL(device, auto_focus);
}

static int camera_cancel_auto_focus(struct camera_device *device)
{
    if (!device)
        return -EINVAL;

    ALOGV("%s->%08X->%08X", __FUNCTION__, (uintptr_t)device,
            (uintptr_t)(((wrapper_camera_device_t*)device)->vendor));

    return VENDOR_CALL(device, cancel_auto_focus);
}

static int camera_take_picture(struct camera_device *device)
{
    if (!device)
        return -EINVAL;

    ALOGV("%s->%08X->%08X", __FUNCTION__, (uintptr_t)device,
            (uintptr_t)(((wrapper_camera_device_t*)device)->vendor));

    return VENDOR_CALL(device, take_picture);
}

static int camera_cancel_picture(struct camera_device *device)
{
    if (!device)
        return -EINVAL;

    ALOGV("%s->%08X->%08X", __FUNCTION__, (uintptr_t)device,
            (uintptr_t)(((wrapper_camera_device_t*)device)->vendor));

    return VENDOR_CALL(device, cancel_picture);
}

static int camera_set_parameters(struct camera_device *device,
        const char *params)
{
    if (!device)
        return -EINVAL;

    ALOGV("%s->%08X->%08X", __FUNCTION__, (uintptr_t)device,
            (uintptr_t)(((wrapper_camera_device_t*)device)->vendor));

    char *tmp = NULL;
    tmp = camera_fixup_setparams(CAMERA_ID(device), params);

    int ret = VENDOR_CALL(device, set_parameters, tmp);
    return ret;
}

static char *camera_get_parameters(struct camera_device *device)
{
    if (!device)
        return NULL;

    ALOGV("%s->%08X->%08X", __FUNCTION__, (uintptr_t)device,
            (uintptr_t)(((wrapper_camera_device_t*)device)->vendor));

    char *params = VENDOR_CALL(device, get_parameters);

    char *tmp = camera_fixup_getparams(CAMERA_ID(device), params);
    VENDOR_CALL(device, put_parameters, params);
    params = tmp;

    return params;
}

static void camera_put_parameters(struct camera_device *device, char *params)
{
    if (params)
        free(params);

    ALOGV("%s->%08X->%08X", __FUNCTION__, (uintptr_t)device,
            (uintptr_t)(((wrapper_camera_device_t*)device)->vendor));
}

static int camera_send_command(struct camera_device *device,
        int32_t cmd, int32_t arg1, int32_t arg2)
{
    if (!device)
        return -EINVAL;

    ALOGV("%s->%08X->%08X", __FUNCTION__, (uintptr_t)device,
            (uintptr_t)(((wrapper_camera_device_t*)device)->vendor));

    return VENDOR_CALL(device, send_command, cmd, arg1, arg2);
}

static void camera_release(struct camera_device *device)
{
    if (!device)
        return;

    ALOGV("%s->%08X->%08X", __FUNCTION__, (uintptr_t)device,
            (uintptr_t)(((wrapper_camera_device_t*)device)->vendor));

    VENDOR_CALL(device, release);
}

static int camera_dump(struct camera_device *device, int fd)
{
    if (!device)
        return -EINVAL;

    ALOGV("%s->%08X->%08X", __FUNCTION__, (uintptr_t)device,
            (uintptr_t)(((wrapper_camera_device_t*)device)->vendor));

    return VENDOR_CALL(device, dump, fd);
}

extern "C" void heaptracker_free_leaked_memory(void);

static int close_wrapped_device(hw_device_t *device)
{
    int ret = 0;
    wrapper_camera_device_t *wrapper_dev = NULL;

    ALOGV("%s", __FUNCTION__);

    android::Mutex::Autolock lock(gCameraWrapperLock);

    if (!device) {
        ret = -EINVAL;
        goto done;
    }

    for (int i = 0; i < camera_get_number_of_cameras(); i++) {
        if (fixed_set_params[i])
            free(fixed_set_params[i]);
    }

    wrapper_dev = (wrapper_camera_device_t*) device;

    {
        VendorCallScope scope("close");
        wrapper_dev->vendor->common.close((hw_device_t*)wrapper_dev->vendor);
    }
    if (wrapper_dev->base.ops)
        free(wrapper_dev->base.ops);
    free(wrapper_dev);
done:
#ifdef HEAPTRACKER
    heaptracker_free_leaked_memory();
#endif
    return ret;
}

static int camera_device_close(hw_device_t *device)
{
    if (!device)
        return -EINVAL;
    int ret = close_wrapped_device(device);
    torch_camera_closed();
    return ret;
}

/*******************************************************************
 * implementation of camera_module functions
 *******************************************************************/

/* open device handle to one of the cameras
 *
 * assume camera service will keep singleton of each camera
 * so this function will always only be called once per camera instance
 */

static int open_wrapped_device(const hw_module_t *module, const char *name,
        hw_device_t **device)
{
    int rv = 0;
    int num_cameras = 0;
    int cameraid;
    wrapper_camera_device_t *camera_device = NULL;
    camera_device_ops_t *camera_ops = NULL;

    android::Mutex::Autolock lock(gCameraWrapperLock);

    ALOGV("%s", __FUNCTION__);

    if (name != NULL) {
        if (check_vendor_module())
            return -EINVAL;

        cameraid = atoi(name);
        num_cameras = gVendorModule->get_number_of_cameras();

        fixed_set_params = (char **) malloc(sizeof(char *) * num_cameras);
        if (!fixed_set_params) {
            ALOGE("parameter memory allocation fail");
            rv = -ENOMEM;
            goto fail;
        }
        memset(fixed_set_params, 0, sizeof(char *) * num_cameras);

        if (cameraid > num_cameras) {
            ALOGE("camera service provided cameraid out of bounds, "
                    "cameraid = %d, num supported = %d",
                    cameraid, num_cameras);
            rv = -EINVAL;
            goto fail;
        }

        camera_device = (wrapper_camera_device_t*)malloc(sizeof(*camera_device));
        if (!camera_device) {
            ALOGE("camera_device allocation fail");
            rv = -ENOMEM;
            goto fail;
        }
        memset(camera_device, 0, sizeof(*camera_device));
        camera_device->id = cameraid;

        {
            VendorCallScope scope("open");
            rv = gVendorModule->common.methods->open(
                    (const hw_module_t*)gVendorModule, name,
                    (hw_device_t**)&(camera_device->vendor));
        }
        if (rv) {
            ALOGE("vendor camera open fail");
            goto fail;
        }
        ALOGV("%s: got vendor camera device 0x%08X",
                __FUNCTION__, (uintptr_t)(camera_device->vendor));

        camera_ops = (camera_device_ops_t*)malloc(sizeof(*camera_ops));
        if (!camera_ops) {
            ALOGE("camera_ops allocation fail");
            rv = -ENOMEM;
            goto fail;
        }

        memset(camera_ops, 0, sizeof(*camera_ops));

        camera_device->base.common.tag = HARDWARE_DEVICE_TAG;
        camera_device->base.common.version = HARDWARE_DEVICE_API_VERSION(1, 0);
        camera_device->base.common.module = (hw_module_t *)(module);
        camera_device->base.common.close = camera_device_close;
        camera_device->base.ops = camera_ops;

        camera_ops->set_preview_window = camera_set_preview_window;
        camera_ops->set_callbacks = camera_set_callbacks;
        camera_ops->enable_msg_type = camera_enable_msg_type;
        camera_ops->disable_msg_type = camera_disable_msg_type;
        camera_ops->msg_type_enabled = camera_msg_type_enabled;
        camera_ops->start_preview = camera_start_preview;
        camera_ops->stop_preview = camera_stop_preview;
        camera_ops->preview_enabled = camera_preview_enabled;
        camera_ops->store_meta_data_in_buffers = camera_store_meta_data_in_buffers;
        camera_ops->start_recording = camera_start_recording;
        camera_ops->stop_recording = camera_stop_recording;
        camera_ops->recording_enabled = camera_recording_enabled;
        camera_ops->release_recording_frame = camera_release_recording_frame;
        camera_ops->auto_focus = camera_auto_focus;
        camera_ops->cancel_auto_focus = camera_cancel_auto_focus;
        camera_ops->take_picture = camera_take_picture;
        camera_ops->cancel_picture = camera_cancel_picture;
        camera_ops->set_parameters = camera_set_parameters;
        camera_ops->get_parameters = camera_get_parameters;
        camera_ops->put_parameters = camera_put_parameters;
        camera_ops->send_command = camera_send_command;
        camera_ops->release = camera_release;
        camera_ops->dump = camera_dump;

        *device = &camera_device->base.common;
    }

    return rv;

fail:
    if (camera_device) {
        free(camera_device);
        camera_device = NULL;
    }
    if (camera_ops) {
        free(camera_ops);
        camera_ops = NULL;
    }
    *device = NULL;
    return rv;
}

static int camera_device_open(const hw_module_t *module, const char *name,
        hw_device_t **device)
{
    torch_camera_opening();
    int rv = open_wrapped_device(module, name, device);
    if (rv || *device == NULL)
        torch_camera_closed();
    return rv;
}

static int camera_get_number_of_cameras(void)
{
    ALOGV("%s", __FUNCTION__);
    if (check_vendor_module())
        return 0;
    return gVendorModule->get_number_of_cameras();
}

static int camera_get_camera_info(int camera_id, struct camera_info *info)
{
    ALOGV("%s", __FUNCTION__);
    if (check_vendor_module())
        return 0;
    int rv = gVendorModule->get_camera_info(camera_id, info);
    // As a module API 2.4 HAL this wrapper reports what the vendor (API 1.0) module does not.
    // The vendor HAL opens one camera at a time, hence the full resource cost.
    info->device_version = CAMERA_DEVICE_API_VERSION_1_0;
    info->static_camera_characteristics = NULL;
    info->resource_cost = 100;
    info->conflicting_devices = NULL;
    info->conflicting_devices_length = 0;
    return rv;
}
