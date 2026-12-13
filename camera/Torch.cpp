/*
 * Copyright (C) 2026 The LineageOS Project
 *
 * SPDX-License-Identifier: Apache-2.0
 */

#define LOG_TAG "CameraWrapper"
#include <cutils/log.h>

#include "Torch.h"

#include <errno.h>
#include <fcntl.h>
#include <string.h>
#include <unistd.h>

#include <mutex>

static const char kTorchCameraId[] = "0";
static const char kTorchBrightnessPath[] = "/sys/class/leds/torch-light/brightness";

static std::mutex gTorchLock;  // guards the three variables below
static const camera_module_callbacks_t *gModuleCallbacks = NULL;
static bool gTorchOn = false;
static int gOpenCameras = 0;

static int write_torch_brightness(bool on)
{
    int fd = open(kTorchBrightnessPath, O_WRONLY | O_CLOEXEC);
    if (fd < 0) {
        int err = errno;
        ALOGE("%s: cannot open %s: %s", __FUNCTION__, kTorchBrightnessPath, strerror(err));
        return -err;
    }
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

int camera_set_module_callbacks(const camera_module_callbacks_t *callbacks)
{
    std::lock_guard<std::mutex> lock(gTorchLock);
    gModuleCallbacks = callbacks;
    // A torch left on by a provider that died has no owner any more.
    write_torch_brightness(false);
    gTorchOn = false;
    return 0;
}

int camera_set_torch_mode(const char *camera_id, bool enabled)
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

void torch_camera_opening()
{
    {
        std::lock_guard<std::mutex> lock(gTorchLock);
        gOpenCameras++;
        if (gTorchOn && write_torch_brightness(false) == 0)
            gTorchOn = false;
    }
    report_torch_status(TORCH_MODE_STATUS_NOT_AVAILABLE);
}

void torch_camera_closed()
{
    bool available;
    bool on;
    {
        std::lock_guard<std::mutex> lock(gTorchLock);
        available = --gOpenCameras == 0;
        // Still on only if switching it off for the camera failed.
        if (available && gTorchOn && write_torch_brightness(false) == 0)
            gTorchOn = false;
        on = gTorchOn;
    }
    if (available)
        report_torch_status(on ? TORCH_MODE_STATUS_AVAILABLE_ON : TORCH_MODE_STATUS_AVAILABLE_OFF);
}
