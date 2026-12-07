/*
 * Copyright (C) 2026 The LineageOS Project
 *
 * SPDX-License-Identifier: Apache-2.0
 */

#pragma once

// Verbose traces of the wrapper. ALOGV compiles to nothing unless the including file defines
// LOG_NDEBUG 0 before its first log header.

#include <log/log.h>
#include <stdint.h>

// A camera_device_ops call: the wrapper device and the vendor device it goes to.
#define TRACE_DEVICE_CALL(device, vendorDevice) \
    ALOGV("%s->%08X->%08X", __FUNCTION__, (uintptr_t)(device), (uintptr_t)(vendorDevice))

// A parameter string as one side passes it: "app" or "vendor".
#define TRACE_PARAMETERS(side, parameters) \
    ALOGV("%s: %s parameters: %s", __FUNCTION__, side, parameters)
