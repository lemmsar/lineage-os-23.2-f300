/*
 * Copyright (C) 2015 The CyanogenMod Project
 * Copyright (C) 2026 The LineageOS Project
 *
 * SPDX-License-Identifier: Apache-2.0
 */

#include "ParameterFixups.h"

#include "ParameterMap.h"

namespace camera_wrapper {
namespace {

// Keys and values as android::CameraParameters spells them.
constexpr char kKeyRecordingHint[] = "recording-hint";
constexpr char kKeyExposureTime[] = "exposure-time";
constexpr char kKeyExposureTimeValues[] = "exposure-time-values";
constexpr char kKeySupportedSceneModes[] = "scene-mode-values";
constexpr char kKeyFocusMode[] = "focus-mode";
constexpr char kKeyFlashMode[] = "flash-mode";
constexpr char kFocusModeAuto[] = "auto";
constexpr char kFocusModeContinuousPicture[] = "continuous-picture";
constexpr char kFocusModeContinuousVideo[] = "continuous-video";
constexpr char kFlashModeOff[] = "off";

// The exposure-time values the rear camera offers; 0 turns slow shutter off.
constexpr char kRearExposureTimeValues[] =
        "0,1,500000,1000000,2000000,4000000,8000000,16000000,32000000,64000000";

// The vendor HAL's front camera scene modes without hdr.
constexpr char kFrontSceneModes[] =
        "auto,asd,landscape,snow,beach,sunset,night,portrait,backlight,sports,steadyphoto,"
        "flowers,candlelight,fireworks,party,night-portrait,theatre,action,AR";

bool isVideoMode(const ParameterMap &parameters) {
    return parameters.get(kKeyRecordingHint) == "true";
}

}  // namespace

std::string fixGetParameters(int cameraId, const std::string &vendorParameters) {
    ParameterMap parameters(vendorParameters);

    if (!isVideoMode(parameters)) {
        if (cameraId == kRearCameraId)
            parameters.set(kKeyExposureTimeValues, kRearExposureTimeValues);
        if (cameraId == kFrontCameraId)
            parameters.set(kKeySupportedSceneModes, kFrontSceneModes);
    }

    return parameters.flatten();
}

std::string fixSetParameters(int cameraId, const std::string &appParameters,
        const DeviceQuirks &quirks) {
    ParameterMap parameters(appParameters);
    const bool videoMode = isVideoMode(parameters);

    if (quirks.rearVideoCaf && videoMode && cameraId == kRearCameraId) {
        const std::string focusMode = parameters.get(kKeyFocusMode);
        if (focusMode == kFocusModeAuto || focusMode == kFocusModeContinuousPicture)
            parameters.set(kKeyFocusMode, kFocusModeContinuousVideo);
    }

    const std::string exposureTime = parameters.get(kKeyExposureTime);
    const bool slowShutter = !exposureTime.empty() && exposureTime != "0";
    if (!videoMode && cameraId == kRearCameraId && slowShutter)
        parameters.set(kKeyFlashMode, kFlashModeOff);

    return parameters.flatten();
}

}  // namespace camera_wrapper
