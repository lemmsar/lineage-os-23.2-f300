LOCAL_PATH := $(call my-dir)
include $(CLEAR_VARS)

LOCAL_SRC_FILES := \
    CameraWrapper.cpp

ifeq ($(TARGET_DEVICE),f300)
LOCAL_CFLAGS += -DCAMERA_USE_VIDEO_CAF
endif

LOCAL_HEADER_LIBRARIES += \
    libnativebase_headers

LOCAL_STATIC_LIBRARIES := libbase libarect
LOCAL_SHARED_LIBRARIES := \
    libhardware \
    liblog \
    libcamera_client \
    libgui \
    libhidltransport \
    libsensor \
    libutils \
    android.hidl.token@1.0-utils \
    android.hardware.graphics.bufferqueue@1.0

LOCAL_C_INCLUDES += \
    system/media/camera/include

LOCAL_MODULE_RELATIVE_PATH := hw
LOCAL_MODULE := camera.$(TARGET_BOARD_PLATFORM)
LOCAL_MODULE_TAGS := optional
# A system module: it links libgui, libsensor and libcamera_client, which Android 14
# keeps out of vendor. The camera provider is a vendor process and looks for HALs only in
# /vendor/lib/hw, so a copy goes there; the device is not Treble, so it can still load the
# system libraries.
LOCAL_POST_INSTALL_CMD := \
    mkdir -p $(TARGET_OUT_VENDOR_SHARED_LIBRARIES)/hw && \
    cp $(TARGET_OUT_SHARED_LIBRARIES)/hw/camera.$(TARGET_BOARD_PLATFORM).so \
        $(TARGET_OUT_VENDOR_SHARED_LIBRARIES)/hw/

include $(BUILD_SHARED_LIBRARY)
#include $(BUILD_HEAPTRACKED_SHARED_LIBRARY)
