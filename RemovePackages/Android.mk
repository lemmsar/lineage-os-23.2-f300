LOCAL_PATH := $(call my-dir)

# Never installed; it only keeps the gestural navigation overlays out of the image. An ETC
# prebuilt (LOCAL_OVERRIDES_MODULES) instead of a fake APK: Android 16 runs zipalign and the
# uses-library manifest check on prebuilt APKs, which an empty file cannot pass.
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
