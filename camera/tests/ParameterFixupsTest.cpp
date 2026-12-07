/*
 * Copyright (C) 2026 The LineageOS Project
 *
 * SPDX-License-Identifier: Apache-2.0
 */

#include "ParameterFixups.h"

#include <gtest/gtest.h>

#include <initializer_list>
#include <string>

namespace camera_wrapper {
namespace {

constexpr int kOtherCameraId = 2;

constexpr DeviceQuirks kG2Quirks{/* rearVideoCaf */ false};
constexpr DeviceQuirks kF300Quirks{/* rearVideoCaf */ true};

constexpr char kRearExposureTimeValues[] =
        "exposure-time-values=0,1,500000,1000000,2000000,4000000,8000000,16000000,32000000,"
        "64000000";
constexpr char kFrontSceneModes[] =
        "scene-mode-values=auto,asd,landscape,snow,beach,sunset,night,portrait,backlight,sports,"
        "steadyphoto,flowers,candlelight,fireworks,party,night-portrait,theatre,action,AR";

// A parameter string from its entries, in the given order.
std::string join(std::initializer_list<std::string> entries) {
    std::string joined;
    for (const std::string &entry : entries) {
        if (!joined.empty())
            joined += ';';
        joined += entry;
    }
    return joined;
}

// get_parameters

TEST(ParameterFixupsTest, GetRearPhotoReplacesExposureTimeValues) {
    EXPECT_EQ(join({kRearExposureTimeValues, "recording-hint=false", "scene-mode-values=auto,hdr"}),
              fixGetParameters(kRearCameraId, join({"recording-hint=false",
                                                    "exposure-time-values=1,2",
                                                    "scene-mode-values=auto,hdr"})));
}

TEST(ParameterFixupsTest, GetRearPhotoAddsExposureTimeValues) {
    EXPECT_EQ(join({kRearExposureTimeValues, "preview-size=640x480"}),
              fixGetParameters(kRearCameraId, "preview-size=640x480"));
}

TEST(ParameterFixupsTest, GetRearVideoKeepsVendorValues) {
    EXPECT_EQ("exposure-time-values=1,2;recording-hint=true",
              fixGetParameters(kRearCameraId, "recording-hint=true;exposure-time-values=1,2"));
}

TEST(ParameterFixupsTest, GetFrontPhotoReplacesSceneModes) {
    EXPECT_EQ(join({"exposure-time-values=1,2", kFrontSceneModes}),
              fixGetParameters(kFrontCameraId, "scene-mode-values=auto,hdr;exposure-time-values=1,2"));
}

TEST(ParameterFixupsTest, GetFrontPhotoAddsSceneModes) {
    EXPECT_EQ(join({"preview-size=640x480", kFrontSceneModes}),
              fixGetParameters(kFrontCameraId, "preview-size=640x480"));
}

TEST(ParameterFixupsTest, GetFrontVideoKeepsVendorSceneModes) {
    EXPECT_EQ("recording-hint=true;scene-mode-values=auto,hdr",
              fixGetParameters(kFrontCameraId, "scene-mode-values=auto,hdr;recording-hint=true"));
}

TEST(ParameterFixupsTest, GetVideoModeNeedsRecordingHintTrue) {
    for (const char *hint : {"false", "TRUE", "1", "true "}) {
        const std::string recordingHint = std::string("recording-hint=") + hint;
        EXPECT_EQ(join({kRearExposureTimeValues, recordingHint}),
                  fixGetParameters(kRearCameraId, recordingHint))
                << hint;
    }
    EXPECT_EQ(join({kRearExposureTimeValues, "recording-hint="}),
              fixGetParameters(kRearCameraId, "recording-hint="));
}

TEST(ParameterFixupsTest, GetOtherCamerasOnlyNormalize) {
    for (int cameraId : {kOtherCameraId, -1}) {
        EXPECT_EQ("a=3;b=2;scene-mode-values=auto,hdr",
                  fixGetParameters(cameraId, "scene-mode-values=auto,hdr;b=2;a=1;a=3"))
                << cameraId;
    }
}

TEST(ParameterFixupsTest, GetNormalizesWhenNoRuleApplies) {
    EXPECT_EQ("a=1;b=2;recording-hint=true",
              fixGetParameters(kRearCameraId, "recording-hint=true;b=2;a=1;junk"));
}

TEST(ParameterFixupsTest, GetRearPhotoFullString) {
    const std::string vendor = join({
            "preview-size=1920x1080",
            "preview-size-values=1920x1080,1280x720,960x720,800x480,640x480,320x240",
            "picture-size=4160x3120",
            "picture-size-values=4160x3120,4160x2340,3264x2448,2048x1536,1280x960,640x480",
            "focus-mode=auto",
            "focus-mode-values=auto,infinity,macro,continuous-video,continuous-picture",
            "flash-mode=auto",
            "flash-mode-values=off,auto,on,torch",
            "scene-mode=auto",
            "scene-mode-values=auto,asd,landscape,night,portrait,sports,hdr",
            "recording-hint=false",
            "exposure-time=0",
            "preview-fps-range=10000,30000",
            "preview-fps-range-values=(1000,30000),(10000,30000)",
    });
    EXPECT_EQ(join({
                      "exposure-time=0",
                      kRearExposureTimeValues,
                      "flash-mode=auto",
                      "flash-mode-values=off,auto,on,torch",
                      "focus-mode=auto",
                      "focus-mode-values=auto,infinity,macro,continuous-video,continuous-picture",
                      "picture-size=4160x3120",
                      "picture-size-values=4160x3120,4160x2340,3264x2448,2048x1536,1280x960,"
                      "640x480",
                      "preview-fps-range=10000,30000",
                      "preview-fps-range-values=(1000,30000),(10000,30000)",
                      "preview-size=1920x1080",
                      "preview-size-values=1920x1080,1280x720,960x720,800x480,640x480,320x240",
                      "recording-hint=false",
                      "scene-mode=auto",
                      "scene-mode-values=auto,asd,landscape,night,portrait,sports,hdr",
              }),
              fixGetParameters(kRearCameraId, vendor));
}

// set_parameters: flash off with slow shutter

TEST(ParameterFixupsTest, SetRearSlowShutterTurnsFlashOff) {
    for (const DeviceQuirks &quirks : {kG2Quirks, kF300Quirks}) {
        EXPECT_EQ("exposure-time=500000;flash-mode=off",
                  fixSetParameters(kRearCameraId, "flash-mode=on;exposure-time=500000", quirks));
        EXPECT_EQ("exposure-time=1;flash-mode=off;recording-hint=false",
                  fixSetParameters(kRearCameraId, "recording-hint=false;exposure-time=1", quirks));
    }
}

TEST(ParameterFixupsTest, SetAnyExposureTimeButZeroIsSlowShutter) {
    for (const char *exposureTime : {"00", "-1", "abc"}) {
        const std::string entry = std::string("exposure-time=") + exposureTime;
        EXPECT_EQ(join({entry, "flash-mode=off"}),
                  fixSetParameters(kRearCameraId, join({entry, "flash-mode=auto"}), kG2Quirks))
                << exposureTime;
    }
}

TEST(ParameterFixupsTest, SetRearWithoutSlowShutterKeepsFlash) {
    // An empty exposure-time reads as unset.
    for (const char *app : {"exposure-time=0;flash-mode=on", "exposure-time=;flash-mode=on",
                            "flash-mode=on"}) {
        EXPECT_EQ(app, fixSetParameters(kRearCameraId, app, kG2Quirks)) << app;
    }
}

TEST(ParameterFixupsTest, SetRearVideoSlowShutterKeepsFlash) {
    EXPECT_EQ("exposure-time=500000;flash-mode=torch;recording-hint=true",
              fixSetParameters(kRearCameraId,
                               "recording-hint=true;exposure-time=500000;flash-mode=torch",
                               kG2Quirks));
}

TEST(ParameterFixupsTest, SetOtherCamerasSlowShutterKeepsFlash) {
    for (int cameraId : {kFrontCameraId, kOtherCameraId, -1}) {
        EXPECT_EQ("exposure-time=500000;flash-mode=on",
                  fixSetParameters(cameraId, "flash-mode=on;exposure-time=500000", kF300Quirks))
                << cameraId;
    }
}

TEST(ParameterFixupsTest, SetNormalizesWhenNoRuleApplies) {
    EXPECT_EQ("a=1;b=2", fixSetParameters(kRearCameraId, "b=2;a=1;junk", kG2Quirks));
}

// set_parameters: F300 rear video focus

TEST(ParameterFixupsTest, SetF300RearVideoPictureFocusBecomesContinuousVideo) {
    for (const char *focusMode : {"auto", "continuous-picture"}) {
        EXPECT_EQ("focus-mode=continuous-video;recording-hint=true",
                  fixSetParameters(kRearCameraId,
                                   std::string("recording-hint=true;focus-mode=") + focusMode,
                                   kF300Quirks))
                << focusMode;
    }
}

TEST(ParameterFixupsTest, SetF300RearVideoOtherFocusModesUnchanged) {
    for (const char *focusMode : {"macro", "infinity", "continuous-video", "fixed", "AUTO", ""}) {
        const std::string app = std::string("focus-mode=") + focusMode + ";recording-hint=true";
        EXPECT_EQ(app, fixSetParameters(kRearCameraId, app, kF300Quirks)) << focusMode;
    }
}

TEST(ParameterFixupsTest, SetF300RearPhotoFocusUnchanged) {
    for (const char *app : {"focus-mode=auto;recording-hint=false", "focus-mode=auto"}) {
        EXPECT_EQ(app, fixSetParameters(kRearCameraId, app, kF300Quirks)) << app;
    }
}

TEST(ParameterFixupsTest, SetF300OtherCamerasVideoFocusUnchanged) {
    for (int cameraId : {kFrontCameraId, kOtherCameraId, -1}) {
        EXPECT_EQ("focus-mode=auto;recording-hint=true",
                  fixSetParameters(cameraId, "recording-hint=true;focus-mode=auto", kF300Quirks))
                << cameraId;
    }
}

TEST(ParameterFixupsTest, SetG2RearVideoFocusUnchanged) {
    EXPECT_EQ("focus-mode=continuous-picture;recording-hint=true",
              fixSetParameters(kRearCameraId, "recording-hint=true;focus-mode=continuous-picture",
                               kG2Quirks));
}

TEST(ParameterFixupsTest, SetF300RearVideoFullString) {
    const std::string app = join({
            "recording-hint=true",
            "focus-mode=continuous-picture",
            "flash-mode=torch",
            "exposure-time=500000",
            "video-size=1920x1080",
            "preview-size=1920x1080",
            "preview-fps-range=30000,30000",
            "focus-areas=(0,0,0,0,0)",
    });
    EXPECT_EQ(join({
                      "exposure-time=500000",
                      "flash-mode=torch",
                      "focus-areas=(0,0,0,0,0)",
                      "focus-mode=continuous-video",
                      "preview-fps-range=30000,30000",
                      "preview-size=1920x1080",
                      "recording-hint=true",
                      "video-size=1920x1080",
              }),
              fixSetParameters(kRearCameraId, app, kF300Quirks));
}

}  // namespace
}  // namespace camera_wrapper
