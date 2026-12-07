/*
 * Copyright (C) 2026 The LineageOS Project
 *
 * SPDX-License-Identifier: Apache-2.0
 */

#pragma once

#include <hardware/camera_common.h>

// The rear flash LED is also the torch; the HAL owns it while a camera is open.

// camera_module_t entry points.
int camera_set_module_callbacks(const camera_module_callbacks_t *callbacks);
int camera_set_torch_mode(const char *camera_id, bool enabled);

// Every camera open calls torch_camera_opening first and, if the open fails, torch_camera_closed.
void torch_camera_opening();
void torch_camera_closed();
