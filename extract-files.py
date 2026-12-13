#!/usr/bin/env -S PYTHONPATH=../../../tools/extract-utils python3
#
# SPDX-FileCopyrightText: 2016 The CyanogenMod Project
# SPDX-FileCopyrightText: 2017-2020 The LineageOS Project
# SPDX-License-Identifier: Apache-2.0
#

from extract_utils.fixups_blob import (
    blob_fixup,
    blob_fixups_user_type,
)
from extract_utils.main import (
    ExtractUtils,
    ExtractUtilsModule,
)

blob_fixups: blob_fixups_user_type = {
    ('vendor/etc/permissions/qcnvitems.xml', 'vendor/etc/permissions/qcrilhook.xml'): blob_fixup()
        .regex_replace('/system/framework', '/vendor/framework'),
    'vendor/bin/thermal-engine': blob_fixup()
        .binary_regex_replace(b'/system/etc', b'/vendor/etc')
        .add_needed('libshims_thermal.so')
        .remove_needed('libpowermanager.so'),
    ('vendor/lib/libqomx_jpegenc.so', 'vendor/lib/libmmqjpeg_codec.so'): blob_fixup()
        .add_needed('libboringssl-compat.so'),
    ('vendor/lib/libmmcamera2_stats_algorithm.so', 'vendor/bin/mpdecision', 'vendor/bin/mm-qcamera-daemon'): blob_fixup()
        .add_needed('libshim_atomic.so'),
    'vendor/lib/hw/camera.vendor.msm8974.so': blob_fixup()
        .add_needed('libshim_camera_parameters.so')
        .add_needed('libshim_atomic.so')
        .remove_needed('libcamera_client.so')
        .remove_needed('libgui.so')
        .remove_needed('libandroid.so'),
    'vendor/lib/libperipheral_client.so': blob_fixup()
        .add_needed('libshim_binder.so'),
    'vendor/lib/libril-qc-qmi-1.so': blob_fixup()
        .add_needed('libshim_audiosystem.so')
        .remove_needed('libmedia.so'),
}  # fmt: skip

module = ExtractUtilsModule(
    'f300',
    'lge',
    blob_fixups=blob_fixups,
    # The libraries and programs are copied as files, not built as modules.
    check_elf=False,
)

if __name__ == '__main__':
    utils = ExtractUtils.device(module)
    utils.run()
