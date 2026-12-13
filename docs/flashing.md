# Installing

## Recovery

The boot partition holds this ROM's `boot.img`, the recovery partition TWRP 3.7.0 (the Android 16
recovery does not fit the 16 MB partition). Recovery: `adb reboot recovery`, or power off, then
hold volume down + power.

TWRP 3.7.0 for the F300 runs on its own LG 3.4 kernel, which has no `MADV_WIPEONFORK`. The Android
16 `update-binary` uses `arc4random`, whose fork safety needs that flag, and aborts before it
writes anything. This ROM's kernel has the backport, so the same TWRP with this ROM's kernel
installs the zip. Both images are in the [`originals` release][originals], with their SHA256SUMS:

| Image | Kernel | Installs the zip |
|---|---|---|
| `twrp-3.7.0-f300-lineage23-kernel.img.gz` | this ROM's | yes |
| `twrp-3.7.0-f300-recovery.img.gz` | TWRP's own (TWRP 3.7.0 for the F300 as gyu9907 built it) | no: use [`./f300 flash`](#with-f300) |

`scripts/twrp-image.py <boot.img> twrp-3.7.0-f300-recovery.img.gz <output>` makes the first from
the second: TWRP's ramdisk and command line with the kernel, device tree and load addresses of a
boot.img of this ROM, the LG bump magic, padded to the 16 MiB partition. The released image was
made from a boot.img with sha256 `818144c58cf23799344c774e347765aa3a4a3f5f2e752ab53844754e9aa82f04`
(kernel branch at `f1665bff`); another boot.img gives an image with another hash. TWRP does not
have to follow kernel updates.

Write it from TWRP, or from this ROM after `adb root` (Developer options > Rooted debugging; use
/data/local/tmp instead of /tmp):

```sh
gunzip twrp-3.7.0-f300-lineage23-kernel.img.gz
adb push twrp-3.7.0-f300-lineage23-kernel.img /tmp/twrp.img
adb shell 'dd if=/tmp/twrp.img of=/dev/block/platform/msm_sdcc.1/by-name/recovery && sync'
adb shell sha256sum /dev/block/platform/msm_sdcc.1/by-name/recovery     # as in SHA256SUMS
```

`adb reboot recovery` then starts it. If it does not start, the phone still boots the installed
ROM (the boot partition is untouched): write the other image back the same way.

[originals]: https://github.com/lemmsar/lineage-os-23.2-f300/releases/tag/originals

The system image carries the LineageOS recovery files of the OTA packaging (`install-recovery.sh`,
`recovery.img`) but not applypatch, which would write them: "Update recovery" in the Updater
settings has no effect, and TWRP stays.

## From TWRP

Wait for the TWRP main screen first (about 20 s after adb appears: TWRP re-enumerates USB when it
starts MTP).

```sh
adb push lineage-23.2-…-UNOFFICIAL-f300.zip /data/media/0/
adb shell twrp install /data/media/0/lineage-23.2-…-UNOFFICIAL-f300.zip    # or Install in TWRP
```

The zip checks the device name, the bootloader (`aboot` with `mdss_mdp.panel=`) and the TrustZone
version (`TZ.BF.2.0-2.0.0086` or `0091`), writes the system and boot partitions and runs the
addon.d scripts, so GApps installed on /system stay across updates. TWRP's adb returns no exit
status: the install worked if

```sh
adb shell 'grep -e "^Installing zip" -e "Updater process ended" /tmp/recovery.log | tail -n 2'
```

prints the name of this zip and, below it, a line with `RC=0` (the log also holds the earlier
installs since TWRP started). Otherwise read the messages at the end of the log:

- "Failed to back up the add-ons": nothing was changed. Restart TWRP, which empties its /tmp, and
  try again. If that does not help, the add-ons do not fit there or cannot be read: use
  `./f300 flash <zip> --gapps <GApps zip>` ([below](#with-f300)).
- "not all add-ons (addon.d) could be restored": the new system and boot are written; install GApps
  again before you reboot.
- "Failed to write boot.img" or "/boot does not read back": do not reboot; install the zip again.

First install over another ROM or Android version (an upgrade over its data is untested):

```sh
adb shell 'twrp wipe data; twrp wipe cache; twrp wipe dalvik'    # factory reset; internal storage stays
adb shell twrp install /data/media/0/lineage-23.2-…-UNOFFICIAL-f300.zip
adb push MindTheGapps-16.0.0-arm-….zip /data/media/0/gapps.zip
adb shell 'setprop ro.bionic.arch arm; twrp install /data/media/0/gapps.zip'
```

The MindTheGapps installer compares its arch with `ro.bionic.arch`, which TWRP 3.7.0 leaves
empty; setting it spares the comparison a shell error.

## With ./f300

`./f300 flash` works with either TWRP: it writes the zip's two images with dd. The system image is
rebuilt from the zip's block-based OTA (`system.new.dat.br` + `system.transfer.list`) into a raw
ext4 image padded to the system filesystem (655360 blocks of 4096 bytes); boot.img is written as
is. dd skips the zip's checks of the device, bootloader and TrustZone ([above](#from-twrp)): use
it only on an F300 whose bootloader and TrustZone the zip accepts (`./f300 images` refuses a zip
for another device). It also skips the addon.d scripts: pass `--gapps` on every update.

```sh
./f300 images lineage-23.2-…-UNOFFICIAL-f300.zip      # -> lineage-23.2-…-UNOFFICIAL-f300/ (./f300 build makes it too)
./f300 flash lineage-23.2-…-UNOFFICIAL-f300/ --wipe --gapps MindTheGapps-16.0.0-arm-….zip   # first install
./f300 flash lineage-23.2-…-UNOFFICIAL-f300/ --gapps MindTheGapps-16.0.0-arm-….zip          # update, keeps data
```

`./f300 images` (scripts/zip2img.py; needs python3 and the `brotli` tool or Python module) writes
`boot.img`, `system.raw.img.gz`, `SHA256SUMS` and `zip.sha256`, the zip the images were made from.
`./f300 flash` takes the folder or the zip. When the zip lies next to the folder and `zip.sha256`
does not name it (a newer build of the same day, or a folder made before `zip.sha256` existed), it
makes the images again; a folder without its zip is used as it is. Then it:

1. checks the files against `SHA256SUMS` and that boot.img is a complete boot image that fits the
   16 MB boot partition; with `--wipe` it asks for confirmation;
2. reboots to TWRP;
3. copies the images (and GApps) to `/data/media/0/f300-flash` (about 1 GB of internal storage)
   and checks the copies;
4. unmounts system and stops if system or boot is still mounted;
5. writes system with dd and compares the partition with `SHA256SUMS`, then does the same with
   boot;
6. with `--wipe`: `twrp wipe data`, `cache` and `dalvik` (a factory reset;
   internal storage stays), each checked;
7. installs GApps, if given, and checks that the installer reported success;
8. removes the copies and reboots.

It stops at the first step that fails, before the reboot, and says what is written by then. Do not
reboot the phone then: TWRP keeps running, so fix the cause and run the command again.

## By hand

On the computer (python3 and brotli: `apt install brotli` or `brew install brotli`):

```sh
python3 scripts/zip2img.py lineage-23.2-…-UNOFFICIAL-f300.zip <dir>
```

It unpacks `system.new.dat.br` with brotli and rebuilds the raw ext4 image: every "new" range of
`system.transfer.list`, in order, takes the next blocks of `system.new.dat` ("erase" and "zero"
ranges stay zero). It pads the image to the full filesystem (655360 x 4096 bytes), so its sha256
can be compared with the partition, and writes `boot.img`, `system.raw.img.gz`, `SHA256SUMS` and
`zip.sha256`.

On the phone, in TWRP, one block at a time: go on only when its output is as described, and do not
reboot before everything is.

```sh
adb reboot recovery
adb shell mkdir -p /data/media/0/f300-flash
adb push <dir>/system.raw.img.gz <dir>/boot.img /data/media/0/f300-flash/

# The copies must have the checksums in SHA256SUMS: a damaged system.raw.img.gz would be written
# without an error.
adb shell 'cd /data/media/0/f300-flash && sha256sum system.raw.img.gz boot.img'

# Must print "not mounted". Never write to a mounted partition: if it prints "STILL MOUNTED",
# restart TWRP and start again.
adb shell 'umount /system 2>/dev/null; umount /system_root 2>/dev/null
  set -- $(stat -L -t /dev/block/platform/msm_sdcc.1/by-name/system)
  [ $# -ge 11 ] && ! grep " $((0x${10})):$((0x${11})) " /proc/self/mountinfo &&
    echo "not mounted" || echo "STILL MOUNTED"'

# System. Must print the checksum of system.raw.img in SHA256SUMS.
adb shell 'zcat /data/media/0/f300-flash/system.raw.img.gz | dd of=/dev/block/platform/msm_sdcc.1/by-name/system bs=4194304; sync'
adb shell 'head -c 2684354560 /dev/block/platform/msm_sdcc.1/by-name/system | sha256sum'

# Boot, only after system is right. Must print the checksum of boot.img in SHA256SUMS.
adb shell 'dd if=/data/media/0/f300-flash/boot.img of=/dev/block/platform/msm_sdcc.1/by-name/boot bs=1048576; sync'
adb shell 'head -c $(wc -c < /data/media/0/f300-flash/boot.img) /dev/block/platform/msm_sdcc.1/by-name/boot | sha256sum'

# First install only: factory reset (internal storage stays). Must print no error.
adb shell 'twrp wipe data; twrp wipe cache; twrp wipe dalvik'

# GApps (every install: the new system image has none). The MindTheGapps installer compares its
# arch with ro.bionic.arch, which TWRP 3.7.0 leaves empty. Must end with "Done!", and the last
# command must print RC=0.
adb push MindTheGapps-16.0.0-arm-….zip /data/media/0/f300-flash/gapps.zip
adb shell 'setprop ro.bionic.arch arm; twrp install /data/media/0/f300-flash/gapps.zip'
adb shell 'grep "Updater process ended" /tmp/recovery.log | tail -n 1'

# Optional: authorize this computer for adb before the first boot (after the factory reset,
# which removes /data/misc/adb).
adb push ~/.android/adbkey.pub /tmp/adbkey.pub
adb shell 'mkdir -p /data/misc/adb && cat /tmp/adbkey.pub > /data/misc/adb/adb_keys &&
  chown 1000:2000 /data/misc/adb /data/misc/adb/adb_keys && chmod 2750 /data/misc/adb &&
  chmod 0640 /data/misc/adb/adb_keys && chcon -R u:object_r:adb_keys_file:s0 /data/misc/adb'

adb shell rm -rf /data/media/0/f300-flash
adb reboot
```

If a checksum of a partition differs, write that partition again before you go on.

## GApps

MindTheGapps 16.0.0 arm installs this way: GmsCore, Phonesky, Velvet and SetupWizard go to
/system, leaving about 130 MB of the 2.5 GB system filesystem free. The first boot reaches the
Google setup wizard. Digital Wellbeing and Google TTS crash once each before the first unlock
("Cannot access credential-protected data from direct boot") and not again after it.

## First boot

- The first boot can stay on the LG logo for several minutes before the boot animation starts.
- USB debugging is on from the first boot (userdebug builds); the phone asks to authorize the
  computer unless its key was preloaded (above).
- After a factory reset the clock can be wrong until the network time arrives: TimeKeep keeps the
  RTC offset (`ats_2`) in /data/vendor/time, and `twrp wipe data` erases it. Internal storage
  (/data/media) survives the reset.
- Coming from another ROM or Android version, factory reset first: an upgrade over its data is
  untested.
- /data is not encrypted: kernel 3.4 has no fscrypt.

## Backups

Raw partition images (taken in TWRP with `adb exec-out dd`) contain user data and the IMEI
calibration. Keep them offline; never upload them.
