/*
 * Copyright (C) 2026 The LineageOS Project
 *
 * SPDX-License-Identifier: Apache-2.0
 */

#pragma once

#include <chrono>
#include <list>

// A vendor call can wait forever for the camera daemon; abort so init restarts both.
struct PendingVendorCall {
    const char *name;
    std::chrono::steady_clock::time_point deadline;
};

// Puts a vendor call on the watchdog's list for the lifetime of the scope. name, the
// camera_device_ops member called, must outlive the scope: the abort message quotes it.
class VendorCallScope {
  public:
    VendorCallScope(const char *name);
    ~VendorCallScope();

  private:
    std::list<PendingVendorCall>::iterator mCall;
};
