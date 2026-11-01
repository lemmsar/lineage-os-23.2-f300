/*
 * Copyright (C) 2020 The LineageOS Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

/*
 * The LG RIL (libril-qc-qmi-1.so) was linked against libmedia's AudioSystem: its audio
 * manager (qcril_am) passes "vsid=...;call_state=..." to the audio HAL and reads it back, and
 * it registers an error callback. On Android 16 rild runs in the vendor linker namespace,
 * which cannot load libmedia or libaudioclient. These definitions keep the RIL loadable; the
 * audio HAL learns about voice calls from the audio mode the framework sets.
 */

#define LOG_TAG "libshim_audiosystem"

#include <log/log.h>
#include <utils/Errors.h>
#include <utils/String8.h>

namespace android {

class AudioSystem {
  public:
    static String8 getParameters(int ioHandle, const String8& keys);
    static status_t setParameters(int ioHandle, const String8& keyValuePairs);
    static void setErrorCallback(void (*cb)(int));
};

String8 AudioSystem::getParameters(int ioHandle, const String8& keys) {
    ALOGD("getParameters(%d, \"%s\") is not forwarded", ioHandle, keys.c_str());
    return String8();
}

status_t AudioSystem::setParameters(int ioHandle, const String8& keyValuePairs) {
    ALOGD("setParameters(%d, \"%s\") is not forwarded", ioHandle, keyValuePairs.c_str());
    return NO_ERROR;
}

void AudioSystem::setErrorCallback(void (*)(int)) {}

}  // namespace android
