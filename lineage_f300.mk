# Inherit some common Lineage stuff.
$(call inherit-product, vendor/lineage/config/common_full_phone.mk)

# Inherit device configuration
$(call inherit-product, device/lge/f300/f300.mk)

# userdebug stays debuggable (ro.debuggable=1, as on 21.0); vendor/lineage common.mk turns it off.
# Empty, not "false": the build passes it on as a bool that is true for any non-empty value.
# ADB authentication stays on (ro.adb.secure=1 from common.mk).
PRODUCT_NOT_DEBUGGABLE_IN_USERDEBUG :=

## Device identifier. This must come after all inclusions
PRODUCT_DEVICE := f300
PRODUCT_NAME := lineage_f300
PRODUCT_BRAND := LGE
PRODUCT_MODEL := LG-F300
PRODUCT_MANUFACTURER := lge

PRODUCT_BUILD_PROP_OVERRIDES += \
    BuildDesc=vu3_skt_kr-user 4.4.2 KOT49I.F300S20m F300S20m.1442799082 release-keys

BUILD_FINGERPRINT := lge/vu3_skt_kr/vu3:4.4.2/KOT49I.F300S20m/F300S20m.1442799082:user/release-keys
