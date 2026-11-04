LOCAL_PATH := $(call my-dir)

# Never installed: it overrides the gestural navigation overlays. An ETC prebuilt, because
# prebuilt APKs must pass zipalign and the uses-library check.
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
