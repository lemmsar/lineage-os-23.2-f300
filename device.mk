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

# Security patch level of the vendor blobs
PRODUCT_PROPERTY_OVERRIDES += \
    ro.lineage.build.vendor_security_patch=2015-12-01

# Overlays
DEVICE_PACKAGE_OVERLAYS += \
    $(LOCAL_PATH)/overlay \
    $(LOCAL_PATH)/overlay-lineage

PRODUCT_ENFORCE_RRO_EXCLUDED_OVERLAYS += \
	$(LOCAL_PATH)/overlay-lineage/lineage-sdk

$(call inherit-product, device/lge/g2-common/g2.mk)

# Screen density
PRODUCT_AAPT_CONFIG := normal
PRODUCT_AAPT_PREF_CONFIG := xhdpi

# Boot animation
TARGET_BOOTANIMATION_HALF_RES := true
TARGET_SCREEN_HEIGHT := 1280
TARGET_SCREEN_WIDTH := 960

# Audio: config_safe_media_volume_index in the overlay is an index into these steps.
PRODUCT_SYSTEM_PROPERTIES += \
    ro.config.media_vol_steps=30

# Bluetooth and Wi-Fi addresses: init.g2.rc runs hwaddrs as conn_init.
PRODUCT_PACKAGES += \
    hwaddrs

# Bluetooth
$(call soong_config_set,brcm_libbt,custom_bt_config,:f300_libbt_vnd_vu3)
$(call soong_config_set,brcm_libbt,bdroid_buildcfg_include_dir,device/lge/f300/bluetooth)

# Fonts
TARGET_PROVIDES_FONTS_CUSTOMIZATION := true

PRODUCT_PACKAGES += \
    fonts_customization.xml.f300 \
    SpoqaHanSansNeo-Bold.ttf \
    SpoqaHanSansNeo-Light.ttf \
    SpoqaHanSansNeo-Medium.ttf \
    SpoqaHanSansNeo-Regular.ttf

# IMS
PRODUCT_COPY_FILES += \
    frameworks/native/data/etc/android.hardware.telephony.ims.xml:system/vendor/etc/permissions/android.hardware.telephony.ims.xml

PRODUCT_PACKAGES += \
    CarrierConfigOverlayF300 \
    PhhIms

PRODUCT_COPY_FILES += \
    $(LOCAL_PATH)/permissions/privapp-permissions-me.phh.ims.xml:$(TARGET_COPY_OUT_SYSTEM)/etc/permissions/privapp-permissions-me.phh.ims.xml

PRODUCT_PACKAGES += \
    vss_volte_state

# cgroups.json: cpuset (CPUSETS is off for mpdecision) and memory (no memcg) are optional v1.
PRODUCT_COPY_FILES += \
    $(LOCAL_PATH)/configs/cgroups.json:$(TARGET_COPY_OUT_VENDOR)/etc/cgroups.json

# Lights
PRODUCT_PACKAGES += \
    android.hardware.light@2.0-service.vu3

# Navigation
PRODUCT_PACKAGES += \
    RemoveGestureNavigation

# Sensors
PRODUCT_COPY_FILES += \
    $(LOCAL_PATH)/configs/sensor_def_f300.conf:$(TARGET_COPY_OUT_VENDOR)/etc/sensor_def_variable.conf

# Tethering
PRODUCT_PACKAGES += \
    TetheringConfigOverlayF300

# Thermal
PRODUCT_COPY_FILES += \
    $(LOCAL_PATH)/configs/thermal-engine-8974.conf:system/vendor/etc/thermal-engine-8974.conf

# Input
PRODUCT_COPY_FILES += \
    $(LOCAL_PATH)/keylayout/gpio-keys.kl:system/vendor/usr/keylayout/gpio-keys.kl \
    $(LOCAL_PATH)/keylayout/lgps11-keypad.kl:system/vendor/usr/keylayout/lgps11-keypad.kl \
    $(LOCAL_PATH)/keylayout/touch_dev.idc:system/vendor/usr/idc/touch_dev.idc

# Wifi
PRODUCT_COPY_FILES += \
    $(LOCAL_PATH)/configs/bcmdhd.cal:system/vendor/etc/wifi/bcmdhd.cal

PRODUCT_PACKAGES += \
    WifiOverlayF300
