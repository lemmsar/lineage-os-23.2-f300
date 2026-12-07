/*
 * Copyright (C) 2015 The CyanogenMod Project
 * Copyright (C) 2026 The LineageOS Project
 *
 * SPDX-License-Identifier: Apache-2.0
 */

#pragma once

#include <string>

namespace camera_wrapper {

// The parameters get_parameters returns to the app, from those of the vendor HAL.
std::string fixGetParameters(int cameraId, const char *vendorParameters);

// The parameters set_parameters passes to the vendor HAL, from those of the app.
std::string fixSetParameters(int cameraId, const char *appParameters);

}  // namespace camera_wrapper
