/*
 * Copyright (C) 2015 The CyanogenMod Project
 * Copyright (C) 2026 The LineageOS Project
 *
 * SPDX-License-Identifier: Apache-2.0
 */

#pragma once

#include <string>

namespace camera_wrapper {

// Camera ids of the vendor HAL.
constexpr int kRearCameraId = 0;
constexpr int kFrontCameraId = 1;

// Rules for some devices only; each field names the devices whose builds set it.
struct DeviceQuirks {
    // F300 (CAMERA_USE_VIDEO_CAF): while recording-hint is true, the rear camera returns no focus
    // result for auto or continuous-picture focus, and apps that wait for one stall. Such a
    // request gets continuous-video focus, which reports its results.
    bool rearVideoCaf = false;
};

// Both fix-ups parse and flatten the whole string with ParameterMap: the result comes back sorted
// by key and without repeated keys even when no rule changes a value.

// The parameters get_parameters returns to the app, from those of the vendor HAL.
std::string fixGetParameters(int cameraId, const std::string &vendorParameters);

// The parameters set_parameters passes to the vendor HAL, from those of the app.
std::string fixSetParameters(int cameraId, const std::string &appParameters,
        const DeviceQuirks &quirks);

}  // namespace camera_wrapper
