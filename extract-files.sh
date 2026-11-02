#!/bin/bash
#
# Copyright (C) 2016 The CyanogenMod Project
# Copyright (C) 2017-2020 The LineageOS Project
#
# SPDX-License-Identifier: Apache-2.0
#

set -e

DEVICE=f300
VENDOR=lge

# Load extractutils and do some sanity checks
MY_DIR="${BASH_SOURCE%/*}"
if [[ ! -d "$MY_DIR" ]]; then MY_DIR="$PWD"; fi

ANDROID_ROOT="$MY_DIR/../../.."

HELPER="$ANDROID_ROOT/tools/extract-utils/extract_utils.sh"
if [ ! -f "$HELPER" ]; then
    echo "Unable to find helper script at $HELPER"
    exit 1
fi
. "$HELPER"

# default to not sanitizing the vendor folder before extraction
clean_vendor=false

while [ "$1" != "" ]; do
    case $1 in
        -p | --path )           shift
                                SRC=$1
                                ;;
        -s | --section )        shift
                                SECTION=$1
                                clean_vendor=false
                                ;;
        -c | --clean-vendor )   clean_vendor=true
                                ;;
    esac
    shift
done

if [ -z "$SRC" ]; then
    SRC=adb
fi

function blob_fixup() {
    case "${1}" in
        vendor/etc/permissions/qcnvitems.xml)
            ;&
        vendor/etc/permissions/qcrilhook.xml)
            sed -i 's|/system/framework|/vendor/framework|g' "${2}"
            ;;
        vendor/bin/thermal-engine)
            sed -i 's|/system/etc|/vendor/etc|g' "${2}"
            "${PATCHELF}" --add-needed libshims_thermal.so "${2}"
            "${PATCHELF}" --remove-needed libpowermanager.so "${2}"
            ;;
        # Shims (23.2 has no TARGET_LD_SHIM_LIBS)
        vendor/lib/libqomx_jpegenc.so|vendor/lib/libmmqjpeg_codec.so)
            "${PATCHELF}" --add-needed libboringssl-compat.so "${2}"
            ;;
        vendor/lib/libmmcamera2_stats_algorithm.so|vendor/bin/mpdecision|vendor/bin/mm-qcamera-daemon)
            "${PATCHELF}" --add-needed libshim_atomic.so "${2}"
            ;;
        vendor/lib/hw/camera.vendor.msm8974.so)
            "${PATCHELF}" --add-needed libshim_camera_parameters.so "${2}"
            "${PATCHELF}" --add-needed libshim_atomic.so "${2}"
            # vendor namespace: CameraParameters comes from libshim_camera_parameters
            "${PATCHELF}" --remove-needed libcamera_client.so "${2}"
            "${PATCHELF}" --remove-needed libgui.so "${2}"
            "${PATCHELF}" --remove-needed libandroid.so "${2}"
            ;;
        vendor/lib/libperipheral_client.so)
            "${PATCHELF}" --add-needed libshim_binder.so "${2}"
            ;;
        vendor/lib/libril-qc-qmi-1.so)
            "${PATCHELF}" --add-needed libshim_audiosystem.so "${2}"
            "${PATCHELF}" --remove-needed libmedia.so "${2}"
            ;;
    esac
}

# Initialize the helper for device
setup_vendor "$DEVICE" "$VENDOR" "$ANDROID_ROOT" false $clean_vendor

extract "$MY_DIR"/proprietary-files.txt "$SRC" "$SECTION"

"$MY_DIR"/setup-makefiles.sh
