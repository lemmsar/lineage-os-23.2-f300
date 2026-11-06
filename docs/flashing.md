# Installing

## Why not the zip

TWRP 3.7.0, the recovery this phone has, cannot install LineageOS 23.2 zips. TWRP runs on its own
old 3.4 kernel, which has no `MADV_WIPEONFORK`. The Android 16 `update-binary` uses `arc4random`,
whose fork safety needs that flag, and aborts before it writes anything. (The 23.2 kernel of this
ROM has a `MADV_WIPEONFORK` backport; TWRP's kernel does not.)

So the zip is only a container. Its two images are written from TWRP with dd:
- **system**: the zip carries it as a block-based OTA (`system.new.dat.br` + `system.transfer.list`).
  It is rebuilt into a raw ext4 image on the computer, padded to the full system filesystem size
  (655360 blocks of 4096 bytes = 2684354560 bytes), then written to the system partition;
- **boot**: `boot.img` from the zip, written to the boot partition.

The zip's install script also checks the device name, the bootloader (`aboot` with
`mdss_mdp.panel=`) and the TrustZone version (`TZ.BF.2.0-2.0.0086` or `0091`). Writing the images
skips these checks: install only on an F300 that already runs this ROM, LineageOS 21.0 or 18.1 for
the F300 (they make the same checks).

Partition layout: boot partition = the 23.2 `boot.img`, recovery partition = TWRP 3.7.0 (image in
the `originals` release of `lineage-os-18.1-f300`, sha256 `c020ad09…`). Recovery: power off, then
hold volume down + power, or `adb reboot recovery`.

The system image carries the LineageOS recovery files of the OTA packaging (`install-recovery.sh`,
`recovery.img`) but not applypatch, which would write them: "Update recovery" in the Updater
settings has no effect, and TWRP stays.

## With ./f300

```sh
./f300 images lineage-23.2-…-UNOFFICIAL-f300.zip      # -> lineage-23.2-…-UNOFFICIAL-f300/ (./f300 build makes it too)
./f300 flash lineage-23.2-…-UNOFFICIAL-f300/ --wipe --gapps MindTheGapps-16.0.0-arm-….zip   # first install
./f300 flash lineage-23.2-…-UNOFFICIAL-f300/ --gapps MindTheGapps-16.0.0-arm-….zip          # update, keeps data
```

`./f300 images` (scripts/zip2img.py; needs python3 and the `brotli` tool or Python module) writes
`boot.img`, `system.raw.img.gz` and `SHA256SUMS`. `./f300 flash`:
1. checks the files against `SHA256SUMS`;
2. reboots to TWRP;
3. copies the images (and GApps) to `/data/media/0/f300-flash` (about 1 GB of internal storage);
4. writes system and boot with dd and compares the partitions with `SHA256SUMS`; it stops before
   anything else when they differ;
5. with `--wipe` (after confirmation): `twrp wipe data`, `cache` and `dalvik` (a factory reset;
   internal storage stays);
6. installs GApps, if given;
7. removes the copies and reboots.

## By hand

On the computer (Linux; on macOS `brew install brotli`):

```sh
unzip lineage-23.2-…-UNOFFICIAL-f300.zip system.new.dat.br system.transfer.list boot.img
brotli -d system.new.dat.br                  # -> system.new.dat
# Rebuild the raw image with the transfer list: every "new" range of system.transfer.list, in
# order, takes the next blocks of system.new.dat (what sdat2img.py does; "erase" and "zero" ranges
# stay zero).
python3 sdat2img.py system.transfer.list system.new.dat system.raw.img
# Pad to the full filesystem: 655360 x 4096 bytes.
python3 -c "open('system.raw.img', 'r+b').truncate(655360 * 4096)"
sha256sum system.raw.img boot.img            # note both (macOS: shasum -a 256)
gzip -1 system.raw.img                       # -> system.raw.img.gz
```

`scripts/zip2img.py <zip> <dir>` does all of this in one step.

On the phone, in TWRP:

```sh
adb reboot recovery
adb shell mkdir -p /data/media/0/f300-flash
adb push system.raw.img.gz boot.img /data/media/0/f300-flash/

adb shell 'umount /system; zcat /data/media/0/f300-flash/system.raw.img.gz | dd of=/dev/block/platform/msm_sdcc.1/by-name/system bs=4194304'
adb shell 'dd if=/data/media/0/f300-flash/boot.img of=/dev/block/platform/msm_sdcc.1/by-name/boot bs=1048576'
adb shell sync

# Both must print the checksums noted above (boot: the size of boot.img in bytes).
adb shell 'head -c 2684354560 /dev/block/platform/msm_sdcc.1/by-name/system | sha256sum'
adb shell 'head -c <boot.img size> /dev/block/platform/msm_sdcc.1/by-name/boot | sha256sum'

# First install only: factory reset (internal storage stays).
adb shell 'twrp wipe data; twrp wipe cache; twrp wipe dalvik'

# GApps (every install: the new system image has none). The MindTheGapps installer compares its
# arch with ro.bionic.arch, which TWRP 3.7.0 leaves empty. The install ends with "Done!".
adb push MindTheGapps-16.0.0-arm-….zip /data/media/0/f300-flash/gapps.zip
adb shell 'setprop ro.bionic.arch arm; twrp install /data/media/0/f300-flash/gapps.zip'

# Optional: authorize this computer for adb before the first boot (after the factory reset,
# which removes /data/misc/adb).
adb push ~/.android/adbkey.pub /tmp/adbkey.pub
adb shell 'mkdir -p /data/misc/adb && cat /tmp/adbkey.pub > /data/misc/adb/adb_keys &&
  chown 1000:2000 /data/misc/adb/adb_keys && chmod 0640 /data/misc/adb/adb_keys &&
  chcon u:object_r:adb_keys_file:s0 /data/misc/adb/adb_keys'

adb shell rm -rf /data/media/0/f300-flash
adb reboot
```

If a checksum differs, write the partition again before rebooting.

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
- Coming from 21.0 (Android 14) or 18.1, use the factory reset: an upgrade over their data is
  untested.
- /data is not encrypted: kernel 3.4 has no fscrypt.

## Backups

Raw partition images (taken in TWRP with `adb exec-out dd`) contain user data and the IMEI
calibration. Keep them offline; never upload them.
