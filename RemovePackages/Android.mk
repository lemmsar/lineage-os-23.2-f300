LOCAL_PATH := $(call my-dir)

include $(CLEAR_VARS)
LOCAL_MODULE := RemoveGestureNavigation
LOCAL_MODULE_CLASS := ETC
LOCAL_MODULE_TAGS := optional
LOCAL_OVERRIDES_MODULES := \
    NavigationBarModeGesturalOverlay \
    NavigationBarModeGesturalOverlayNarrowBack \
    NavigationBarModeGesturalOverlayWideBack \
    NavigationBarModeGesturalOverlayExtraWideBack
LOCAL_UNINSTALLABLE_MODULE := true
LOCAL_PREBUILT_MODULE_FILE := /dev/null
include $(BUILD_PREBUILT)
