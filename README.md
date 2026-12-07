Copyright 2015 - The CyanogenMod Project

Copyright 2017 - The LineageOS Project

Common device configuration for the LG G2 family
================================================

The MSM8974 devices of the LG G2 family share this tree. A device tree, such as
`device/lge/f300` for the LG Vu 3, includes and inherits its makefiles and adds only
what its own hardware needs.

Layout
------

Path | Contents
-----|---------
`BoardConfigCommon.mk` | Board configuration. The device `BoardConfig.mk` includes it first and sets its kernel defconfig, DTS target, OTA assert names, screen density and partition sizes.
`g2.mk` | Product configuration: permissions, HAL packages, configuration files, init scripts and the overlay of this tree. The device makefile inherits it.
`system_prop.mk` | System and vendor properties; `g2.mk` includes it.
`nfc.mk` | The Broadcom NFC controller; `g2.mk` inherits it.
`overlay/` | Resource overlays. The device overlays come first in `DEVICE_PACKAGE_OVERLAYS` and win.
`Android.bp` | The `libstdc++.so` link that the blobs need among the vendor libraries.
`Android.mk` | Links in `/vendor/firmware` to the firmware images on `/firmware` and the audio calibration in `/data/misc/audio`.
`board-info.txt`, `config.fs` | Trustzone versions the OTA package accepts; vendor AIDs and the owners of the root folders.
`configs/`, `gps/etc/`, `nfc/`, `seccomp/` | Configuration files that `g2.mk` installs.
`rootdir/` | fstab, init and ueventd scripts.
`camera/`, `gnss/`, `gps/`, `libshims/`, `nfc/hal/`, `radio/`, `recovery/`, `vibrator/`, `voice_processing/` | HALs, shims and libraries built from source.
`releasetools/` | Boot image and OTA packaging.
`sepolicy/` | SELinux policy.

The vendor blobs come from the device tree: its `proprietary-files.txt` and
`extract-files.sh` fill `vendor/lge/<device>`.

LG G2
-----

Basic   | Spec Sheet
-------:|:-------------------------
CPU     | Quad-core 2.26 GHz Krait 400
CHIPSET | Qualcomm MSM8974 Snapdragon 800
GPU     | Adreno 330
Memory  | 2GB RAM
Shipped Android Version | 4.2.2
Storage | 16/32GB
Battery | 3000 mAh
Dimensions | 138.5 x 70.9 x 8.9 mm
Display | 1920 x 1080 pixels, 5.2 in IPS LCD
Rear Camera  | 13 MP
Front Camera | 2.1 MP
Release Date | August 2013


![LG G2](http://www.lg.com/us/images/cell-phones/ls980/gallery/large02.jpg "LG G2")
