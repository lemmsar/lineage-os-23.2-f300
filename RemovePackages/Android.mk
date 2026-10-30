LOCAL_PATH := $(call my-dir)

include $(CLEAR_VARS)
LOCAL_MODULE := RemoveGestureNavigation
LOCAL_MODULE_CLASS := APPS
LOCAL_MODULE_TAGS := optional
# No gesture navigation: without these overlays Settings and the setup wizard offer only the
# button navigation modes, and the framework default is 3-button.
LOCAL_OVERRIDES_PACKAGES := \
    NavigationBarModeGesturalOverlay \
    NavigationBarModeGesturalOverlayNarrowBack \
    NavigationBarModeGesturalOverlayWideBack \
    NavigationBarModeGesturalOverlayExtraWideBack
LOCAL_UNINSTALLABLE_MODULE := true
LOCAL_CERTIFICATE := PRESIGNED
LOCAL_SRC_FILES := /dev/null
include $(BUILD_PREBUILT)
