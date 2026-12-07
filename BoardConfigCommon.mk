#
# Copyright (C) 2013-2015 The CyanogenMod Project
#               2017-2018, The LineageOS Project. All rights reserved.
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
#

# Board configuration that every G2 device shares. A device BoardConfig.mk includes this file
# first and adds its kernel defconfig, DTS target, OTA assert names, screen density and
# partition sizes.

COMMON_PATH := device/lge/g2-common

# Architecture
TARGET_ARCH := arm
TARGET_ARCH_VARIANT := armv7-a-neon
TARGET_BOARD_PLATFORM := msm8974
TARGET_BOARD_PLATFORM_GPU := qcom-adreno330
TARGET_CPU_ABI := armeabi-v7a
TARGET_CPU_ABI2 := armeabi
TARGET_CPU_VARIANT := krait
TARGET_CPU_VARIANT_RUNTIME := krait

# Assertions
TARGET_BOARD_INFO_FILE ?= $(COMMON_PATH)/board-info.txt

# Bootloader
TARGET_BOOTLOADER_BOARD_NAME := galbi
TARGET_NO_BOOTLOADER := true
TARGET_NO_RADIOIMAGE := true

# Kernel
BOARD_CUSTOM_BOOTIMG := true
BOARD_CUSTOM_BOOTIMG_MK := $(COMMON_PATH)/releasetools/mkbootimg.mk
BOARD_KERNEL_BASE := 0x00000000
BOARD_KERNEL_CMDLINE := androidboot.hardware=g2
BOARD_KERNEL_IMAGE_NAME := zImage
BOARD_KERNEL_PAGESIZE := 2048
BOARD_KERNEL_SEPARATED_DT := true
BOARD_MKBOOTIMG_ARGS := --ramdisk_offset 0x05000000 --tags_offset 0x00000100
TARGET_KERNEL_SOURCE := kernel/lge/msm8974
TARGET_KERNEL_CLANG_COMPILE := false

# Audio
AUDIO_FEATURE_ENABLED_FLUENCE := true
AUDIO_FEATURE_ENABLED_COMPRESS_VOIP := true
AUDIO_FEATURE_ENABLED_EXTN_FORMATS := true
AUDIO_FEATURE_ENABLED_EXTN_POST_PROC := true
AUDIO_FEATURE_ENABLED_HFP := true
AUDIO_FEATURE_ENABLED_NEW_SAMPLE_RATE := true
AUDIO_FEATURE_ENABLED_PROXY_DEVICE := true
BOARD_USES_ALSA_AUDIO := true

# Bluetooth
BOARD_HAVE_BLUETOOTH := true

# Camera
$(call soong_config_set,camera,legacy_hal1,true)

# Display
TARGET_USES_ION := true
TARGET_ADDITIONAL_GRALLOC_10_USAGE_BITS := 0x02000000U

# Filesystem
TARGET_FS_CONFIG_GEN := $(COMMON_PATH)/config.fs

# HIDL
DEVICE_MANIFEST_FILE := $(COMMON_PATH)/configs/manifest.xml
DEVICE_FRAMEWORK_COMPATIBILITY_MATRIX_FILE := $(COMMON_PATH)/configs/framework_compatibility_matrix.xml

# Partitions
BOARD_FLASH_BLOCK_SIZE := 131072
BOARD_CACHEIMAGE_FILE_SYSTEM_TYPE := ext4
# metadata: tmpfs mount point for the aconfig storage; there is no metadata partition.
BOARD_ROOT_EXTRA_FOLDERS := firmware metadata mpt persist persist-lg sns

# Power
$(call soong_config_set,qtipower,tap_to_wake_node,/sys/devices/virtual/input/lge_touch/touch_gesture)
$(call soong_config_set_bool,qtipower,interaction_boost,true)

# Qualcomm support
BOARD_USES_QCOM_HARDWARE := true

# OTA
AB_OTA_UPDATER := false

# Recovery
BOOTLOADER_MESSAGE_OFFSET := 128
TARGET_RECOVERY_FSTAB := $(COMMON_PATH)/rootdir/etc/fstab.g2
TARGET_RECOVERY_PIXEL_FORMAT := RGBX_8888
TARGET_RECOVERY_UPDATER_LIBS := librecovery_updater_g2
TARGET_USERIMAGES_USE_EXT4 := true
TARGET_USERIMAGES_USE_F2FS := true

# Releasetools
TARGET_RELEASETOOLS_EXTENSIONS := $(COMMON_PATH)/releasetools

# SELinux policies
include device/qcom/sepolicy-legacy/sepolicy.mk

BOARD_SEPOLICY_DIRS += \
    $(COMMON_PATH)/sepolicy

# The policy fails the neverallow checks, which would stop a user build (sepolicy.mk above
# already turns them off for userdebug and eng):
# - device/qcom/sepolicy-legacy grants most of the violations: dataservice_app,
#   qti-testscripts, mdtp, cnd, init_shell and the app rules, and it declares property
#   types without the system or vendor attribute (boot_animation_prop,
#   vendor_rild_libpath_prop, debug_gralloc_prop).
# - This policy keeps what the prebuilt blobs need: daemons and HALs reading property
#   names that have no vendor label (default_prop, system_prop, persist_debug_prop,
#   radio_prop, audio_prop, camera_prop) and audioserver, mediaserver and zygote reading
#   vendor_default_prop and bluetooth_prop; files in core data directories
#   (/data/misc/bluetooth, /data/misc/wifi, /data/misc/radio, /data/nfc, /data/system,
#   /data/cam_socket<n>); execmod for libmmcamera_faceproc; netmgrd running ip, iptables
#   and ndc from /system; hwaddrs reading the misc partition as root;
#   gsm.version.baseband, which radio and set_baseband both set; com.qualcomm.qcrilmsgtunnel
#   connecting to the rild socket; the camera HAL and the composer looking up the
#   allocator service; init.g2.rc running toybox_vendor restorecon in vendor_init.
SELINUX_IGNORE_NEVERALLOWS := true

# Wi-Fi
BOARD_WPA_SUPPLICANT_DRIVER := NL80211
WPA_SUPPLICANT_VERSION      := VER_0_8_X
BOARD_WPA_SUPPLICANT_PRIVATE_LIB := lib_driver_cmd_bcmdhd
BOARD_HOSTAPD_DRIVER        := NL80211
BOARD_HOSTAPD_PRIVATE_LIB   := lib_driver_cmd_bcmdhd
BOARD_WLAN_DEVICE           := bcmdhd
WIFI_DRIVER_FW_PATH_PARAM   := "/sys/module/bcmdhd/parameters/firmware_path"
WIFI_DRIVER_FW_PATH_STA     := "/system/vendor/firmware/fw_bcmdhd.bin"
WIFI_DRIVER_FW_PATH_AP      := "/system/vendor/firmware/fw_bcmdhd_apsta.bin"

# at_charge pauses charging on charger power; charging_enabled=0 would run on battery.
$(call soong_config_set,lineage_health,charging_control_charging_path,/sys/devices/qpnp-charger-14/at_charge)
$(call soong_config_set,lineage_health,charging_control_charging_enabled,1)
$(call soong_config_set,lineage_health,charging_control_charging_disabled,0)
$(call soong_config_set_bool,lineage_health,charging_control_supports_bypass,true)
