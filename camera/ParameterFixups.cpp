/*
 * Copyright (C) 2015 The CyanogenMod Project
 * Copyright (C) 2026 The LineageOS Project
 *
 * SPDX-License-Identifier: Apache-2.0
 */

#define LOG_TAG "CameraWrapper"
#include <cutils/log.h>

#include "ParameterFixups.h"

#include <camera/CameraParameters.h>
#include <utils/String8.h>

#include <string.h>

namespace camera_wrapper {

static const char *KEY_EXPOSURE_TIME = "exposure-time";
static const char *KEY_EXPOSURE_TIME_VALUES = "exposure-time-values";

std::string fixGetParameters(int id, const char *settings)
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
    return strParams.c_str();
}

std::string fixSetParameters(int id, const char *settings)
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
    return strParams.c_str();
}

}  // namespace camera_wrapper
