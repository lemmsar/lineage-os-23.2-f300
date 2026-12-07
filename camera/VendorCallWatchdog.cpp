/*
 * Copyright (C) 2026 The LineageOS Project
 *
 * SPDX-License-Identifier: Apache-2.0
 */

#define LOG_TAG "CameraWrapper"
#include <cutils/log.h>

#include "VendorCallWatchdog.h"

#include <string.h>

#include <mutex>
#include <thread>

static std::mutex gPendingVendorCallsLock;
static std::list<PendingVendorCall> gPendingVendorCalls;

static void vendor_call_watchdog()
{
    for (;;) {
        std::this_thread::sleep_for(std::chrono::seconds(1));
        std::lock_guard<std::mutex> lock(gPendingVendorCallsLock);
        const auto now = std::chrono::steady_clock::now();
        for (const PendingVendorCall &call : gPendingVendorCalls) {
            if (now > call.deadline) {
                LOG_ALWAYS_FATAL("vendor %s did not return; aborting to restart the camera HAL",
                        call.name);
            }
        }
    }
}

VendorCallScope::VendorCallScope(const char *name)
{
    static std::once_flag watchdogStarted;
    std::call_once(watchdogStarted, [] { std::thread(vendor_call_watchdog).detach(); });
    // A low-light flash capture spends several seconds in take_picture.
    const auto limit = std::chrono::seconds(strcmp(name, "take_picture") ? 10 : 20);
    std::lock_guard<std::mutex> lock(gPendingVendorCallsLock);
    mCall = gPendingVendorCalls.insert(gPendingVendorCalls.end(),
            {name, std::chrono::steady_clock::now() + limit});
}

VendorCallScope::~VendorCallScope()
{
    std::lock_guard<std::mutex> lock(gPendingVendorCallsLock);
    gPendingVendorCalls.erase(mCall);
}
