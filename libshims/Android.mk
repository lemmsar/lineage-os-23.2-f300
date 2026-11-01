# Copyright (C) 2017 The LineageOS Project
#
# Licensed under the Apache License, Version 2.0 (the "License");
# you may not use this file except in compliance with the License.
# You may obtain a copy of the License at
#
#      http://www.apache.org/licenses/LICENSE-2.0
#
# Unless required by applicable law or agreed to in writing, software
# distributed under the License is distributed on an "AS IS" BASIS,
# WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
# See the License for the specific language governing permissions and
# limitations under the License.

LOCAL_PATH := $(call my-dir)

include $(CLEAR_VARS)

LOCAL_SRC_FILES := atomic.cpp
LOCAL_HEADER_LIBRARIES := libcutils_headers
LOCAL_MODULE := libshim_atomic
LOCAL_MODULE_CLASS := SHARED_LIBRARIES
LOCAL_PROPRIETARY_MODULE := true

include $(BUILD_SHARED_LIBRARY)

include $(CLEAR_VARS)

# CameraParameters for the vendor camera HAL and the camera wrapper: the vendor linker namespace
# cannot load libcamera_client. AOSP's implementation plus the LG keys.
LOCAL_SRC_FILES := \
    camera_parameters/CameraParameters.cpp \
    CameraParameters.cpp
LOCAL_C_INCLUDES := $(LOCAL_PATH)/camera_parameters/include
LOCAL_EXPORT_C_INCLUDE_DIRS := $(LOCAL_PATH)/camera_parameters/include
LOCAL_HEADER_LIBRARIES := libsystem_headers
LOCAL_SHARED_LIBRARIES := liblog libutils

LOCAL_MODULE := libshim_camera_parameters
LOCAL_MODULE_CLASS := SHARED_LIBRARIES
LOCAL_MODULE_TAGS := optional
LOCAL_PROPRIETARY_MODULE := true
LOCAL_32_BIT_ONLY := true

include $(BUILD_SHARED_LIBRARY)

include $(CLEAR_VARS)

LOCAL_SRC_FILES := libbinder_interface.cpp
LOCAL_MODULE := libshim_binder
LOCAL_MODULE_CLASS := SHARED_LIBRARIES
LOCAL_PROPRIETARY_MODULE := true
LOCAL_SHARED_LIBRARIES := libbinder libutils

include $(BUILD_SHARED_LIBRARY)

include $(CLEAR_VARS)

LOCAL_SRC_FILES := libshim_audiosystem.cpp
LOCAL_MODULE := libshim_audiosystem
LOCAL_MODULE_CLASS := SHARED_LIBRARIES
LOCAL_SHARED_LIBRARIES := liblog libutils
# The RIL that links it runs in the vendor namespace (rild)
LOCAL_VENDOR_MODULE := true

include $(BUILD_SHARED_LIBRARY)

include $(CLEAR_VARS)
LOCAL_SRC_FILES := libshims_thermal.cpp
LOCAL_SHARED_LIBRARIES := libutils
LOCAL_MODULE := libshims_thermal
LOCAL_MODULE_TAGS := optional
LOCAL_VENDOR_MODULE := true
include $(BUILD_SHARED_LIBRARY)
