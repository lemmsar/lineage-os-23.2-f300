LOCAL_PATH := $(call my-dir)

include $(CLEAR_VARS)
LOCAL_C_INCLUDES := \
    bootable/deprecated-ota/updater/include \
    bootable/deprecated-ota/edify/include \
    bootable/recovery/otautil/include \
    system/libbase/include

LOCAL_SRC_FILES := recovery_updater.cpp
LOCAL_MODULE := librecovery_updater_g2
include $(BUILD_STATIC_LIBRARY)
