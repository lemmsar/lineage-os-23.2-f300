#
# Copyright (C) 2015-2016 The CyanogenMod Project
#               2017-2018 The LineageOS Project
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

$(call inherit-product-if-exists, vendor/lge/f300/f300-vendor.mk)

COMMON_PATH := device/lge/g2-common

# Platform cgroup layout; cpuset (CPUSETS is off for mpdecision) and memory (no memcg) are
# optional v1 controllers, as on 21.0.
PRODUCT_COPY_FILES += \
    $(LOCAL_PATH)/configs/cgroups.json:$(TARGET_COPY_OUT_VENDOR)/etc/cgroups.json

# Overlays
DEVICE_PACKAGE_OVERLAYS += \
    $(LOCAL_PATH)/overlay \
    $(LOCAL_PATH)/overlay-lineage

PRODUCT_ENFORCE_RRO_TARGETS := *
PRODUCT_ENFORCE_RRO_EXCLUDED_OVERLAYS += \
	$(LOCAL_PATH)/overlay-lineage/lineage-sdk

# Permissions
PRODUCT_COPY_FILES += \
    frameworks/native/data/etc/android.hardware.audio.low_latency.xml:system/vendor/etc/permissions/android.hardware.audio.low_latency.xml \
    frameworks/native/data/etc/android.hardware.bluetooth_le.xml:system/vendor/etc/permissions/android.hardware.bluetooth_le.xml \
    frameworks/native/data/etc/android.hardware.camera.flash-autofocus.xml:system/vendor/etc/permissions/android.hardware.camera.flash-autofocus.xml \
    frameworks/native/data/etc/android.hardware.camera.front.xml:system/vendor/etc/permissions/android.hardware.camera.front.xml \
    frameworks/native/data/etc/android.hardware.consumerir.xml:system/vendor/etc/permissions/android.hardware.consumerir.xml \
    frameworks/native/data/etc/android.hardware.location.gps.xml:system/vendor/etc/permissions/android.hardware.location.gps.xml \
    frameworks/native/data/etc/android.hardware.nfc.xml:system/vendor/etc/permissions/android.hardware.nfc.xml \
    frameworks/native/data/etc/android.hardware.sensor.gyroscope.xml:system/vendor/etc/permissions/android.hardware.sensor.gyroscope.xml \
    frameworks/native/data/etc/android.hardware.sensor.light.xml:system/vendor/etc/permissions/android.hardware.sensor.light.xml \
    frameworks/native/data/etc/android.hardware.sensor.proximity.xml:system/vendor/etc/permissions/android.hardware.sensor.proximity.xml \
    frameworks/native/data/etc/android.hardware.sensor.stepcounter.xml:system/vendor/etc/permissions/android.hardware.sensor.stepcounter.xml \
    frameworks/native/data/etc/android.hardware.sensor.stepdetector.xml:system/vendor/etc/permissions/android.hardware.sensor.stepdetector.xml \
    frameworks/native/data/etc/android.software.sip.voip.xml:system/vendor/etc/permissions/android.software.sip.voip.xml \
    frameworks/native/data/etc/android.hardware.telephony.cdma.xml:system/vendor/etc/permissions/android.hardware.telephony.cdma.xml \
    frameworks/native/data/etc/android.hardware.telephony.gsm.xml:system/vendor/etc/permissions/android.hardware.telephony.gsm.xml \
    frameworks/native/data/etc/android.hardware.telephony.ims.xml:system/vendor/etc/permissions/android.hardware.telephony.ims.xml \
    frameworks/native/data/etc/android.hardware.touchscreen.multitouch.jazzhand.xml:system/vendor/etc/permissions/android.hardware.touchscreen.multitouch.jazzhand.xml \
    frameworks/native/data/etc/android.hardware.usb.accessory.xml:system/vendor/etc/permissions/android.hardware.usb.accessory.xml \
    frameworks/native/data/etc/android.hardware.usb.host.xml:system/vendor/etc/permissions/android.hardware.usb.host.xml \
    frameworks/native/data/etc/android.hardware.wifi.direct.xml:system/vendor/etc/permissions/android.hardware.wifi.direct.xml \
    frameworks/native/data/etc/android.hardware.wifi.xml:system/vendor/etc/permissions/android.hardware.wifi.xml \
    frameworks/native/data/etc/com.android.nfc_extras.xml:system/vendor/etc/permissions/com.android.nfc_extras.xml \
    frameworks/native/data/etc/handheld_core_hardware.xml:system/vendor/etc/permissions/handheld_core_hardware.xml

# System properties
-include $(COMMON_PATH)/system_prop.mk

# Screen density
PRODUCT_AAPT_CONFIG := normal
PRODUCT_AAPT_PREF_CONFIG := xhdpi

# Boot animation
TARGET_BOOTANIMATION_HALF_RES := true
TARGET_SCREEN_HEIGHT := 1280
TARGET_SCREEN_WIDTH := 960

# APEX
PRODUCT_COPY_FILES += \
    $(COMMON_PATH)/configs/ld.config.txt:$(TARGET_COPY_OUT_SYSTEM)/etc/swcodec/ld.config.txt

# Audio
PRODUCT_PACKAGES += \
    android.hardware.audio.service \
    android.hardware.audio@6.0-impl:32 \
    android.hardware.audio.effect@6.0-impl:32 \
    android.hardware.bluetooth.audio-impl \
    audio.bluetooth.default \
    audio.primary.msm8974 \
    audio.r_submix.default \
    audio.usb.default \
    libaudio-resampler \
    libqcompostprocbundle \
    libqcomvisualizer \
    libqcomvoiceprocessing \
    libqcomvoiceprocessingdescriptors

PRODUCT_COPY_FILES += \
    $(COMMON_PATH)/configs/audio_effects.xml:system/vendor/etc/audio_effects.xml \
    $(COMMON_PATH)/configs/audio_policy_configuration.xml:system/vendor/etc/audio_policy_configuration.xml \
    $(COMMON_PATH)/configs/mixer_paths.xml:system/vendor/etc/mixer_paths.xml

PRODUCT_COPY_FILES += \
    frameworks/av/services/audiopolicy/config/bluetooth_audio_policy_configuration.xml:system/vendor/etc/bluetooth_audio_policy_configuration.xml \
    frameworks/av/services/audiopolicy/config/audio_policy_volumes.xml:system/vendor/etc/audio_policy_volumes.xml \
    frameworks/av/services/audiopolicy/config/default_volume_tables.xml:system/vendor/etc/default_volume_tables.xml \
    frameworks/av/services/audiopolicy/config/r_submix_audio_policy_configuration.xml:system/vendor/etc/r_submix_audio_policy_configuration.xml \
    frameworks/av/services/audiopolicy/config/usb_audio_policy_configuration.xml:system/vendor/etc/usb_audio_policy_configuration.xml

# Media volume in 30 steps instead of 15: the music stream is scaled in software along the volume
# curve, so the steps are real (about 1.4 dB each near the top instead of 2.8 dB).
PRODUCT_SYSTEM_PROPERTIES += \
    ro.config.media_vol_steps=30

# Bluetooth
PRODUCT_PACKAGES += \
    hwaddrs \
    libbt-vendor \
    android.hardware.bluetooth@1.0-impl \
    android.hardware.bluetooth@1.0-service

# libbt-vendor is a namespaced blueprint module; vnd_vu3.txt carries the UART, LPM and the
# SCO PCM setup at firmware load (BTHW_FW_EXTENDED_CONFIGURATION)
PRODUCT_SOONG_NAMESPACES += \
    hardware/broadcom/libbt

$(call soong_config_set,brcm_libbt,custom_bt_config,:f300_libbt_vnd_vu3)
$(call soong_config_set,brcm_libbt,bdroid_buildcfg_include_dir,device/lge/f300/bluetooth)

# Binder support symbols
PRODUCT_PACKAGES += \
    libshim_binder

# ConfigStore: base_vendor.mk installs the HIDL configstore service, which Android 16
# surfaceflinger no longer uses and which aborts because the manifest does not declare it
PRODUCT_PACKAGES += \
    disable_configstore

# Vendor variants of the platform libraries the blobs link: Android 16 always isolates the vendor
# linker namespace (libstdc++ for most blobs, libsqlite for the RIL, libnetutils for netmgrd,
# libpower for the sensors HAL)
PRODUCT_PACKAGES += \
    libnetutils.vendor \
    libpower.vendor \
    libsqlite.vendor \
    libstdc++_vendor \
    libstdc++_vendor_link

# BoringSSL compatability wrapper (EVP_Seal*/EVP_Open* for libmmqjpeg_codec via libqomx_jpegenc)
PRODUCT_PACKAGES += \
    libboringssl-compat \
    libboringssl-compat.vendor

# Camera
PRODUCT_PACKAGES += \
    android.hardware.camera.provider@2.4-impl \
    android.hardware.camera.provider@2.4-service \
    camera.device@1.0-impl \
    camera.msm8974 \
    libshim_atomic \
    libshim_camera_parameters

# Display
PRODUCT_PACKAGES += \
    android.hardware.graphics.allocator@2.0-impl \
    android.hardware.graphics.allocator@2.0-service \
    android.hardware.graphics.mapper@2.0-impl-2.1 \
    android.hardware.graphics.composer@2.1-service \
    android.hardware.memtrack@1.0-impl \
    android.hardware.memtrack@1.0-service \
    gralloc.msm8974 \
    hwcomposer.msm8974 \
    memtrack.msm8974

# DRM
PRODUCT_PACKAGES += \
    android.hardware.drm@1.0-impl \
    android.hardware.drm@1.0-service

# Fonts: Spoqa Han Sans Neo as the system UI font. fonts/fonts_customization.xml takes the place
# of vendor/lineage's, which is left out with the GoogleSansFlex font; the family names stay the
# same, so FontGoogleSansFlexOverlay stays.
TARGET_PROVIDES_FONTS_CUSTOMIZATION := true

PRODUCT_PACKAGES += \
    fonts_customization.xml.f300 \
    SpoqaHanSansNeo-Bold.ttf \
    SpoqaHanSansNeo-Light.ttf \
    SpoqaHanSansNeo-Medium.ttf \
    SpoqaHanSansNeo-Regular.ttf

# Gatekeeper
PRODUCT_PACKAGES += \
    android.hardware.gatekeeper@1.0-service.software

# GPS
PRODUCT_PACKAGES += \
    android.hardware.gnss@1.0-impl.legacy \
    android.hardware.gnss@1.0-service.legacy \
    gps.msm8974

PRODUCT_COPY_FILES += \
    $(COMMON_PATH)/gps/etc/flp.conf:system/etc/flp.conf \
    $(COMMON_PATH)/gps/etc/gps.conf:system/etc/gps.conf \
    $(COMMON_PATH)/gps/etc/izat.conf:system/etc/izat.conf \
    $(COMMON_PATH)/gps/etc/quipc.conf:system/etc/quipc.conf \
    $(COMMON_PATH)/gps/etc/sap.conf:system/etc/sap.conf

# Health
PRODUCT_PACKAGES += \
    android.hardware.health-service.qti \
    android.hardware.health-service.qti_recovery

# HIDL: Android 16 always enforces the VINTF manifest (g2-common configs/manifest.xml, target-level
# 5); HALs the platform matrices no longer list are in DEVICE_FRAMEWORK_COMPATIBILITY_MATRIX_FILE.

# Init
PRODUCT_PACKAGES += \
    fstab.g2 \
    init.g2.rc \
    init.g2.power.rc \
    init.g2.usb.rc \
    set_baseband.sh \
    ueventd.g2.rc

# IMS: PhhIms, an open-source IMS service (SIP, IPsec and RTP in the app) for VoLTE. It does
# nothing until persist.sys.phhims.enabled=1; the CarrierConfig overlay sets the SK Telecom
# values (User-Agent, CS emergency calls, VoLTE switch off by default).
PRODUCT_PACKAGES += \
    CarrierConfigOverlayF300 \
    PhhIms

PRODUCT_COPY_FILES += \
    $(LOCAL_PATH)/permissions/privapp-permissions-me.phh.ims.xml:$(TARGET_COPY_OUT_SYSTEM)/etc/permissions/privapp-permissions-me.phh.ims.xml

# The stock SKT RIL told the modem whether a VoLTE call is active (LG VSS QMI,
# LGE_MODEM_INFO_SKT_VTCALL_STATE); vss_volte_state does it for PhhIms.
PRODUCT_PACKAGES += \
    vss_volte_state

# IRDA
PRODUCT_PACKAGES += \
    android.hardware.ir@1.0-impl \
    android.hardware.ir@1.0-service

# IRSC
PRODUCT_COPY_FILES += \
    $(COMMON_PATH)/configs/sec_config:system/vendor/etc/sec_config

# Keymaster
PRODUCT_PACKAGES += \
    android.hardware.keymaster@3.0-impl \
    android.hardware.keymaster@3.0-service

# Lights
PRODUCT_PACKAGES += \
    android.hardware.light@2.0-service.vu3

# LiveDisplay: color calibration through /sys/class/graphics/fb0/rgb (kcal)
PRODUCT_PACKAGES += \
    vendor.lineage.livedisplay-service.sysfs

$(call soong_config_set_bool,livedisplay_sysfs,enable_dcc,true)

# Offmode Charging
PRODUCT_PACKAGES += \
    charger_res_images

# OMX
PRODUCT_PACKAGES += \
    libc2dcolorconvert \
    libOmxCore \
    libOmxVdec \
    libOmxVenc \
    libstagefrighthw

PRODUCT_COPY_FILES += \
    $(COMMON_PATH)/configs/media_codecs.xml:system/vendor/etc/media_codecs.xml \
    $(COMMON_PATH)/configs/media_profiles_V1_0.xml:system/vendor/etc/media_profiles_V1_0.xml \
    frameworks/av/media/libstagefright/data/media_codecs_google_audio.xml:system/vendor/etc/media_codecs_google_audio.xml \
    frameworks/av/media/libstagefright/data/media_codecs_google_telephony.xml:system/vendor/etc/media_codecs_google_telephony.xml \
    frameworks/av/media/libstagefright/data/media_codecs_google_video.xml:system/vendor/etc/media_codecs_google_video.xml

# NFC
$(call inherit-product, device/lge/g2-common/nfc.mk)
PRODUCT_PACKAGES += \
    android.hardware.nfc@1.0-service \
    Tag \
    com.android.nfc_extras

PRODUCT_COPY_FILES += \
    $(COMMON_PATH)/nfc/libnfc-nci.conf:system/vendor/etc/libnfc-nci.conf \
    $(COMMON_PATH)/nfc/nfcee_access.xml:system/etc/nfcee_access.xml

# Power
PRODUCT_PACKAGES += \
    android.hardware.power-service-qti

# Qualcomm
PRODUCT_PACKAGES += \
    libshim_audiosystem \
    librmnetctl \
    libxml2

# RIL: Android 16 needs IRadio 1.4; the g2-common wrapper serves it on top of rild (IRadio 1.1)
PRODUCT_PACKAGES += \
    android.hardware.radio@1.4-service.g2

# Recovery
PRODUCT_PACKAGES += \
    librecovery_updater_g2 \
    fastbootd

# RenderScript HAL
PRODUCT_PACKAGES += \
    android.hardware.renderscript@1.0-impl

# Seccomp
PRODUCT_COPY_FILES += \
    $(COMMON_PATH)/seccomp/mediacodec.policy:system/vendor/etc/seccomp_policy/mediacodec.policy \
    $(COMMON_PATH)/seccomp/mediaextractor.policy:system/vendor/etc/seccomp_policy/mediaextractor.policy

# Sensors
PRODUCT_COPY_FILES += \
    $(COMMON_PATH)/configs/sensor_def_common.conf:system/vendor/etc/sensor_def_common.conf \
    $(LOCAL_PATH)/configs/sensor_def_f300.conf:$(TARGET_COPY_OUT_VENDOR)/etc/sensor_def_variable.conf

PRODUCT_PACKAGES += \
    android.hardware.sensors@1.0-impl \
    android.hardware.sensors@1.0-service

# APEX: pre-installed APEXes must be uncompressed. apexd mounts .apex files on /system straight
# from a loop device; compressed ones are decompressed to /data and then need dm-verity, which
# kernel 3.4 does not have (every .capex failed with "verity: unknown target type", among them
# tethering, so NetBpfLoad was missing and init rebooted).
PRODUCT_COMPRESSED_APEX := false

# ADB on USB from the first boot of userdebug/eng builds (keys are still required: ro.adb.secure=1).
# The build adds persist.sys.usb.config=adb only when ro.adb.secure=0.
ifneq ($(TARGET_BUILD_VARIANT),user)
PRODUCT_SYSTEM_PROPERTIES += \
    persist.sys.usb.config=adb
endif

# Partitions: non-A/B
$(call inherit-product, $(SRC_TARGET_DIR)/product/non_ab_device.mk)

# Shipping API level (for CTS backward compatibility)
PRODUCT_SHIPPING_API_LEVEL := 17

# Thermal
PRODUCT_COPY_FILES += \
    $(COMMON_PATH)/configs/thermal-engine-8974.conf:system/vendor/etc/thermal-engine-8974.conf

PRODUCT_PACKAGES += \
    libshims_thermal

# TimeKeep
PRODUCT_PACKAGES += \
    timekeep \
    TimeKeep

# Vibrator
PRODUCT_PACKAGES += \
    android.hardware.vibrator-service.g2

# Touchscreen
PRODUCT_COPY_FILES += \
    $(LOCAL_PATH)/keylayout/gpio-keys.kl:system/vendor/usr/keylayout/gpio-keys.kl \
    $(LOCAL_PATH)/keylayout/lgps11-keypad.kl:system/vendor/usr/keylayout/lgps11-keypad.kl \
    $(LOCAL_PATH)/keylayout/touch_dev.idc:system/vendor/usr/idc/touch_dev.idc

# Wifi
PRODUCT_PACKAGES += \
    android.hardware.wifi-service-lazy \
    libwpa_client \
    hostapd \
    wificond \
    wpa_supplicant \
    wpa_supplicant.conf

PRODUCT_COPY_FILES += \
    $(LOCAL_PATH)/configs/bcmdhd.cal:system/vendor/etc/wifi/bcmdhd.cal \
    $(COMMON_PATH)/configs/wpa_supplicant_overlay.conf:$(TARGET_COPY_OUT_VENDOR)/etc/wifi/wpa_supplicant_overlay.conf \
    $(COMMON_PATH)/configs/p2p_supplicant_overlay.conf:$(TARGET_COPY_OUT_VENDOR)/etc/wifi/p2p_supplicant_overlay.conf

# Tethering
PRODUCT_PACKAGES += \
    TetheringConfigOverlayF300

# Build the recovery image although BoardConfig.mk sets no size for it: non-A/B OTA packaging
# needs its fstab.
PRODUCT_BUILD_RECOVERY_IMAGE := true

# Charging control (LineageOS health HAL)
PRODUCT_PACKAGES += \
    vendor.lineage.health-service.default

# Navigation: buttons only
PRODUCT_PACKAGES += \
    RemoveGestureNavigation
