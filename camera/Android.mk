LOCAL_PATH := $(call my-dir)
include $(CLEAR_VARS)

LOCAL_SRC_FILES := \
    CameraWrapper.cpp \
    ParameterFixups.cpp \
    ParameterMap.cpp \
    Torch.cpp \
    VendorCallWatchdog.cpp

ifeq ($(TARGET_DEVICE),f300)
LOCAL_CFLAGS += -DCAMERA_USE_VIDEO_CAF
endif
# The HAL loader looks up HMI only; everything else stays internal to the module.
LOCAL_CFLAGS += -fvisibility=hidden

LOCAL_HEADER_LIBRARIES += \
    libnativebase_headers

LOCAL_STATIC_LIBRARIES := libbase libarect
# Vendor libraries only: the camera provider loads the wrapper in the vendor linker namespace.
LOCAL_SHARED_LIBRARIES := \
    libcutils \
    libhardware \
    liblog \
    libutils

LOCAL_C_INCLUDES += \
    system/media/camera/include

LOCAL_MODULE_RELATIVE_PATH := hw
LOCAL_MODULE := camera.$(TARGET_BOARD_PLATFORM)
LOCAL_MODULE_TAGS := optional
LOCAL_VENDOR_MODULE := true

include $(BUILD_SHARED_LIBRARY)
#include $(BUILD_HEAPTRACKED_SHARED_LIBRARY)
