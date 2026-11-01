/*
 * Copyright (C) 2018 The LineageOS Project
 * Copyright (C) 2024 The LineageOS Project
 *
 * SPDX-License-Identifier: Apache-2.0
 */

#define LOG_TAG "android.hardware.vibrator-service.g2"

#include "Vibrator.h"

#include <android-base/logging.h>
#include <android/binder_manager.h>
#include <android/binder_process.h>

#include <cerrno>
#include <cstring>

using ::aidl::android::hardware::vibrator::Vibrator;

static const char* ENABLE_PATH = "/sys/class/timed_output/vibrator/enable";
static const char* AMPLITUDE_PATH = "/sys/devices/platform/tspdrv/nforce_timed";

int main() {
    std::ofstream enable{ENABLE_PATH};
    if (!enable) {
        LOG(ERROR) << "Failed to open " << ENABLE_PATH << ": " << strerror(errno);
        return EXIT_FAILURE;
    }

    std::ofstream amplitude{AMPLITUDE_PATH};
    if (!amplitude) {
        LOG(ERROR) << "Failed to open " << AMPLITUDE_PATH << ": " << strerror(errno);
        return EXIT_FAILURE;
    }

    ABinderProcess_setThreadPoolMaxThreadCount(0);
    std::shared_ptr<Vibrator> vibrator =
            ndk::SharedRefBase::make<Vibrator>(std::move(enable), std::move(amplitude));

    const std::string instance = std::string() + Vibrator::descriptor + "/default";
    binder_status_t status =
            AServiceManager_addService(vibrator->asBinder().get(), instance.c_str());
    CHECK(status == STATUS_OK);

    ABinderProcess_joinThreadPool();
    return EXIT_FAILURE;  // should not reach
}
