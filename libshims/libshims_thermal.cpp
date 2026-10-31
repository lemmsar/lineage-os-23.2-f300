/*
 * Copyright (C) 2018 The LineageOS Project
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

#include <utils/RefBase.h>
#include <utils/StrongPointer.h>

namespace android {

class IBinder;

/*
 * thermal-engine asks the power manager to restore the LCD brightness when an LCD mitigation
 * ends. The native interface it was built against is gone, so report none: thermal-engine then
 * skips the restore. The result has to be written, because the caller reads the sp it passes in
 * (otherwise it dereferences whatever was left on its stack).
 */
class IPowerManager : public virtual RefBase {
  public:
    static sp<IPowerManager> asInterface(const sp<IBinder>& binder);
};

sp<IPowerManager> IPowerManager::asInterface(const sp<IBinder>& /* binder */) {
    return nullptr;
}

}  // namespace android
