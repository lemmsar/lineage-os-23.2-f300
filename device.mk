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

# cpuset and memory are optional v1 controllers: mpdecision owns the CPUs and the kernel has no
# memcg.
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

# The music stream is attenuated in software, so finer steps are effective.
PRODUCT_SYSTEM_PROPERTIES += \
    ro.config.media_vol_steps=30

# Bluetooth
PRODUCT_PACKAGES += \
    hwaddrs \
    libbt-vendor \
    android.hardware.bluetooth@1.0-impl \
    android.hardware.bluetooth@1.0-service

# vnd_vu3.txt holds the UART, LPM and SCO PCM setup applied at firmware load.
PRODUCT_SOONG_NAMESPACES += \
    hardware/broadcom/libbt

$(call soong_config_set,brcm_libbt,custom_bt_config,:f300_libbt_vnd_vu3)
$(call soong_config_set,brcm_libbt,bdroid_buildcfg_include_dir,device/lge/f300/bluetooth)

# Binder support symbols
PRODUCT_PACKAGES += \
    libshim_binder

# ConfigStore: unused by surfaceflinger, and the service aborts without a manifest entry.
PRODUCT_PACKAGES += \
    disable_configstore

# The vendor linker namespace is isolated: the blobs need vendor variants of these libraries.
PRODUCT_PACKAGES += \
    libnetutils.vendor \
    libpower.vendor \
    libsqlite.vendor \
    libstdc++_vendor \
    libstdc++_vendor_link

# EVP_Seal*/EVP_Open* for libmmqjpeg_codec.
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

# Fonts: Spoqa Han Sans Neo under the Google Sans Flex family names, so the font overlay applies.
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

# HIDL: the VINTF manifest is enforced; HALs the platform matrices dropped are declared in the
# device matrix.

# Init
PRODUCT_PACKAGES += \
    fstab.g2 \
    init.g2.rc \
    init.g2.power.rc \
    init.g2.usb.rc \
    set_baseband.sh \
    ueventd.g2.rc

# IMS: PhhIms provides VoLTE; persist.sys.phhims.enabled=false disables it.
PRODUCT_PACKAGES += \
    CarrierConfigOverlayF300 \
    PhhIms

PRODUCT_COPY_FILES += \
    $(LOCAL_PATH)/permissions/privapp-permissions-me.phh.ims.xml:$(TARGET_COPY_OUT_SYSTEM)/etc/permissions/privapp-permissions-me.phh.ims.xml

# Reports the VoLTE call state to the modem through LG VSS, as the stock RIL did.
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

# LiveDisplay: color calibration through kcal.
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

# RIL: the g2-common wrapper serves IRadio 1.4 on top of rild (IRadio 1.1).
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

# APEX: uncompressed, because decompressed APEXes on /data need dm-verity, which kernel 3.4 lacks.
PRODUCT_COMPRESSED_APEX := false

# ADB from the first boot of debuggable builds; keys are still required.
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

# Non-A/B OTA packaging needs the recovery fstab, although BoardConfig.mk sets no recovery size.
PRODUCT_BUILD_RECOVERY_IMAGE := true

# Charging control (LineageOS health HAL)
PRODUCT_PACKAGES += \
    vendor.lineage.health-service.default

# Navigation: buttons only
PRODUCT_PACKAGES += \
    RemoveGestureNavigation
