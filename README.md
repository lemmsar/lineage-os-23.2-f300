# LineageOS 23.2 for the LG Vu 3 (F300)

LineageOS 23.2 (Android 16) for the LG Vu 3 (F300, MSM8974, 2 GB RAM, 32-bit, LG kernel 3.4).
Built on LineageOS 23.2 with the Ultra-Legacy-Hippeastrum `legacy_support_patches`, on gyu9907's
lineage-19.1 device and kernel trees as carried through the 21.0 port
([lineage-os-21.0-f300](https://github.com/lemmsar/lineage-os-21.0-f300)), and on an eBPF kernel
port from the Ultra-Legacy-Hippeastrum hammerhead (Nexus 5) kernel.
Clone, build, write the images from TWRP.

## Quick start

```sh
git clone https://github.com/lemmsar/lineage-os-23.2-f300
cd lineage-os-23.2-f300
cp config.env.example config.env    # optional: work dir, cores, memory

./f300 build                        # -> $WORK_DIR/dist/lineage-23.2-…-UNOFFICIAL-f300.zip and
                                    #    $WORK_DIR/dist/lineage-23.2-…-UNOFFICIAL-f300/ (TWRP images)
./f300 flash <images dir> --wipe --gapps <MindTheGapps-16.0.0-arm-….zip>   # first install
```

| Step | Needs |
|---|---|
| build | Linux x86-64, Docker, ~300 GB disk (source, out, ccache), 64 GB RAM recommended |
| flash | adb, python3, TWRP 3.7.0 in the recovery partition, USB debugging (works from macOS) |

**The zip cannot be installed from TWRP.** TWRP 3.7.0 runs on its own old kernel, which lacks
`MADV_WIPEONFORK`; the Android 16 updater aborts in `arc4random` before it writes anything. The
system image is rebuilt from the zip on the computer and written with dd, together with boot.img:
[docs/flashing.md](docs/flashing.md) has the steps; `./f300 flash` does them.

- `flash --wipe` is a factory reset (internal storage stays); use it for the first 23.2 install.
- Updates write system and boot again and keep data. GApps live on /system and addon.d does not
  run, so pass `--gapps` on every update.
- `./f300 images <zip>` makes the TWRP images from any zip of this ROM.

## Layout

| Branch | Content |
|---|---|
| `main` | `f300` script, build environment (`docker/`), manifests, patches for upstream projects, docs |
| `device` | `device/lge/f300`: gyu9907 lineage-19.1 + the 21.0 and 23.2 changes |
| `g2-common` | `device/lge/g2-common`: gyu9907 lineage-19.1 + the 21.0 and 23.2 changes |
| `kernel` | `kernel/lge/msm8974`: gyu9907 lineage-19.1 + the 21.0 changes + the eBPF port |
| `vendor` | `vendor/lge/f300`: LG/Qualcomm blobs from gyu9907 (lineage-18.1) + shim links |
| `phhims` | `packages/apps/PhhIms`: the IMS service for VoLTE, acroreiser/ims `hammerhead` + the f300 changes |

```
main ── manifests/pinned.xml ──┬── device     (pinned commit)
        patches/               ├── g2-common  (pinned commit)
                               ├── kernel     (pinned commit)
                               ├── vendor     (pinned commit)
                               └── phhims     (pinned commit)
```

- `main` is the manifest: one commit fixes the whole source tree. Every project is pinned in
  `manifests/pinned.xml` to its LineageOS 23.2 revision; `scripts/apply-patches.sh` then applies
  the `legacy_support_patches` and `patches/<project path>/`. `manifests/trees.txt` lists the
  resulting tree of every patched project, and the build checks it.
- The component branches continue the branches of lineage-os-21.0-f300: the import commit and the
  21.0 commits have the same ids there. `phhims` starts with an import commit of the upstream tree
  its changes are based on; its git submodules are separate projects in `manifests/pinned.xml`,
  pinned to their upstream commits. These branches are never merged into main and never rewritten.
- `manifests/f300-local.xml` is the local manifest for an existing LineageOS 23.2 checkout (it
  follows branch heads instead of pins).
- `./f300 check`, also run by `build`, verifies that every pin exists and matches its branch.

## Changes

[CHANGELOG.md](CHANGELOG.md) lists every change; the docs explain them.

| Area | Change | Doc |
|---|---|---|
| Kernel | eBPF, cgroup-bpf and the kernel version spoof Android 16 needs, ported from the hammerhead 23.2 kernel; descriptor table, `close_range`, `epoll_pwait2`, `renameat2`, `MADV_WIPEONFORK`; fix for a panic at Wi-Fi connects | [kernel.md](docs/kernel.md) |
| Android 16 bring-up | Non-A/B, uncompressed APEXes, /metadata on tmpfs, vendor linker namespace, AIDL HALs, VINTF, sepolicy, cgroups | [porting.md](docs/porting.md) |
| Platform | legacy_support_patches; HALv1 camera; libhidl, lmkd, libmeminfo, telephony, audio, sepolicy test fixes | [porting.md](docs/porting.md#platform) |
| Camera | HALv1 camera restored in cameraserver; camera2 apps use a LEGACY shim with fixed video frame rates | [camera.md](docs/camera.md) |
| Memory | Low-memory tuning from the hammerhead 23.2 tree | [porting.md](docs/porting.md#memory) |
| GPS | Legacy GNSS HAL in g2-common; SUPL 2.0 without TLS: supl.google.com:7276, SKT's server for SKT SIMs; the 2026 GPS week rollover corrected; XTRA re-injection as on 21.0 | [gps.md](docs/gps.md) |
| Charging | LineageOS charging control on the PMIC charge pause | [charging-control.md](docs/charging-control.md) |
| Thermal | The stock F300S throttling steps, CPU only | [porting.md](docs/porting.md#device) |
| Keys and look | Menu key opens the recent apps (long press: menu), the key above the volume rocker as an assist key with settable actions, the volume panel on the left, media volume in 30 steps, no navigation bar page in the setup wizard, Spoqa Han Sans Neo as the system UI font | [porting.md](docs/porting.md#device) |
| VoLTE | PhhIms, an open-source IMS service, on by default for SK Telecom: sec-agree (IPsec) registration at SKT's IPsec P-CSCF, ISIM identities, TTA-VoLTE User-Agent, AMR in both RFC 4867 formats, incoming and outgoing calls over VoLTE | [volte.md](docs/volte.md) |

More: [build](docs/build.md), [flashing](docs/flashing.md).

## Status

Works:
- boot with SELinux enforcing from the boot partition, TWRP 3.7.0 in recovery; adb from the first boot;
- voice calls in and out: earpiece audio, speakerphone and microphone; LTE data;
- VoLTE on SK Telecom: registration with IPsec, outgoing and incoming calls with two-way audio
  (incoming also after hours of idle), SMS over CS both ways, a de-REGISTER when VoLTE is turned
  off ([volte.md](docs/volte.md));
- camera: photo and video with both cameras (Aperture, fixed 24 and 30 fps), Quick Settings flashlight;
- GPS fix, with assisted fixes over SUPL;
- microSD read and write;
- charging control (charge pause);
- the clock is restored at boot before the network (TimeKeep);
- NFC and IR HALs; sensors, vibration, notification LED; Wi-Fi scan and connect; the hotspot
  starts; Bluetooth turns on;
- MindTheGapps 16.0.0 arm installed from TWRP; the first boot reaches the Google setup wizard;
- `dumpsys meminfo` and the memory reports of system_server (no GPU memory map on this kernel);
- the menu key, the assist key, the setup wizard without the navigation page.

Known issues:
- **Rear camera 4:3 and SD video drop to 20 fps in dim light.** By sensor design: every video size
  but 1920x1080 uses the IMX135's binned 4:3 mode, whose auto exposure stretches frames to 20 fps
  in low light. 1920x1080 (16:9) keeps 30 fps.
- **VoLTE limits:** SK Telecom only (other networks are neither configured nor tested); the SKT
  P-CSCF address is fixed in the carrier policy (the modem gets none from the network); emergency
  calls go over CS (no IMS emergency calls); no SRVCC, so a VoLTE call drops when the phone leaves
  LTE; no video or Wi-Fi calling. The SIM's VoLTE switch turns it off; see
  [volte.md](docs/volte.md).
- The zip does not install from TWRP (see above); GApps have to be installed again after every update.
- APEX updates from Google Play system updates cannot be activated: updated APEXes on /data need
  dm-verity, which kernel 3.4 does not have. The APEXes of the build run from /system.
- /metadata is a tmpfs (the phone has no metadata partition): server-side feature flag overrides,
  staged APEX sessions and the boot reason history do not survive a reboot.
- Skipping the setup wizard leaves mobile data and assisted GPS off; turn them on in Settings.
- After a factory reset the clock can be wrong until the network time arrives: TimeKeep keeps the
  RTC offset (`ats_2`) in /data/vendor/time, which the reset erases.
- On the first boot with GApps, Digital Wellbeing and Google TTS crash once each before the first
  unlock ("Cannot access credential-protected data from direct boot"); they do not crash again.
- Tombstones carry no registers or backtrace: `crash_dump` cannot read the registers on this kernel.
- Empty `uid_*/pid_*` cgroups are not removed: the kernel's cgroup v2 compatibility root has no
  `cgroup.events`.

Untested: Bluetooth audio and calls (A2DP, HFP), hotspot clients, USB tethering, NFC tags, IR
transmission, Android Auto, `./f300 flash` itself (its steps were run by hand); for VoLTE: hold,
DTMF, Bluetooth audio in a call, a call longer than the one hour registration, a registration kept
over days, roaming; GPS: assisted fixes with KT and LG U+ SIMs (Google's server on port 7276,
checked with an SKT SIM).

Builds are userdebug (debuggable, `ro.adb.secure=1`) and signed with test-keys.

## Releases

None yet.
