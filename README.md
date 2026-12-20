# LineageOS 23.2 for the LG Vu 3 (F300)

Unofficial LineageOS 23.2 (Android 16) for the LG Vu 3 (F300: MSM8974, 2 GB RAM, 32-bit, LG kernel
3.4). Tested on an F300S on SK Telecom. Builds are userdebug, signed with test-keys.

`main` pins every project and carries the patches, the build and install scripts and the docs; the
device, kernel, vendor and IMS sources are branches of this repository.

## Status

**Works:** voice calls, LTE data, VoLTE on SK Telecom (calls both ways, SMS over CS), Wi-Fi, Wi-Fi
hotspot (2.4 and 5 GHz, WPA2), Bluetooth (pairing, audio, calls), both cameras (photo, video,
flashlight), GPS with SUPL assistance, sensors, microSD, charging control, MindTheGapps 16.0.0 arm.
SELinux is enforcing.

**Known issues**
- VoLTE: SK Telecom only; emergency calls go over CS; no SRVCC (a call drops when the phone leaves
  LTE); no video or Wi-Fi calling.
- Rear camera: every video size but 1920x1080 drops to 20 fps in dim light (the sensor's binned
  4:3 mode).
- No Google Play system updates: LineageOS builds the mainline modules (APEXes) from source and
  signs them itself, so only a release of this ROM updates them.
- /data is not encrypted: kernel 3.4 has no fscrypt.
- /metadata is a tmpfs (the phone has no metadata partition): feature flag overrides and the boot
  reason history are lost at reboot.
- Skipping the setup wizard leaves mobile data and assisted GPS off.
- Wi-Fi hotspot: no WPA3 (the Wi-Fi chip cannot run a hotspot with it). An app that asks for a
  5 GHz only hotspot gets an error, because the driver cannot set the hotspot's country; the 5 GHz
  choice in Settings works.
- GPS: since the GPS week rollover the modem rejects XTRA data and the ROM injects no time, so
  without mobile data (no SUPL) the first fix is a cold start
  ([gps.md](docs/gps.md#gps-week-rollover)).

**Untested:** USB tethering, NFC tags and IR transmission (their HALs run), Android Auto; VoLTE
hold, DTMF and calls over an hour; GPS assistance with KT and LG U+ SIMs; updates through the
Updater app; the factory reset of `./f300 flash --wipe` (the rest of the command is tested); the
F300K and F300L.

## Build

Needs Linux x86-64, Docker, Python 3, about 300 GB of disk and 64 GB of RAM.

```sh
git clone https://github.com/lemmsar/lineage-os-23.2-f300
cd lineage-os-23.2-f300
cp config.env.example config.env    # set WORK_DIR, CPUS, MEMORY and JOBS for this host
./f300 build                        # -> $WORK_DIR/dist/: the zip and its flash images
```

The defaults (24 CPUs, 64 GB, 24 jobs) fail on smaller hosts: Docker refuses more CPUs than the
host has, and a first build needs about 4 GB per job ([build.md](docs/build.md#resources)).

`./f300 build` syncs the pinned tree, applies the patches, checks the patched trees and builds.
`./f300 build --no-sync` rebuilds the existing tree.

## Install

The phone needs TWRP and the bootloader and TrustZone versions the zip checks
([flashing.md](docs/flashing.md#from-twrp)); putting TWRP on a phone with the stock LG firmware is
not covered here. The zips are in the
[releases](https://github.com/lemmsar/lineage-os-23.2-f300/releases), or build one (above).

- **From TWRP**, with TWRP 3.7.0 on this ROM's kernel in the recovery partition
  (`twrp-3.7.0-f300-lineage23-kernel.img.gz` in the [`originals` release][originals]; TWRP's own
  kernel cannot run the Android 16 updater): install the zip like any ROM zip; addon.d keeps GApps
  across updates. First install over another ROM or Android version: factory reset, the zip, then
  MindTheGapps 16.0.0 arm.
- **From a computer**, with either TWRP (needs adb, python3 and brotli):
  `./f300 flash <flash images dir> [--wipe] [--gapps <zip>]` writes the system and boot images with
  dd and verifies them; GApps go in again with every update.

[flashing.md](docs/flashing.md) has the steps, including writing the TWRP image.

[originals]: https://github.com/lemmsar/lineage-os-23.2-f300/releases/tag/originals

## Releases

Monthly, within two weeks of LineageOS merging the month's security bulletin, and out of band for
urgent fixes: LineageOS gets no Google Play system updates, so a release is the only way the
mainline modules get fixes. [releasing.md](docs/releasing.md) has the policy and the checklist.

## Repository layout

| Branch | Content |
|---|---|
| `main` | `f300` script, Docker build, `manifests/`, `patches/`, docs |
| `device` | `device/lge/f300` |
| `g2-common` | `device/lge/g2-common` (includes the legacy GNSS HAL) |
| `kernel` | `kernel/lge/msm8974` |
| `vendor` | `vendor/lge/f300`: LG and Qualcomm blobs |
| `phhims` | `packages/apps/PhhIms`: the IMS service for VoLTE |

- `manifests/pinned.xml` pins every project to an exact commit, the component branches included:
  one commit of `main` fixes the whole source tree. `./f300 check` (run by `build`) verifies the
  pins.
- `patches/<project path>/` holds the changes to upstream projects, applied after the
  Ultra-Legacy-Hippeastrum `legacy_support_patches`; the build checks the result against
  `manifests/trees.txt`.

## Contributing

All branches are protected against force pushes and deletion: published commits are never
rewritten.

- **Device, kernel, vendor or IMS code:** commit on the component branch, pin it on a branch of
  `main` and build that branch (`./f300` keeps unpushed commits of the component branches):

  ```sh
  git switch device                     # or g2-common, kernel, vendor, phhims; edit, commit
  git switch -c my-change main
  ./f300 pin && git commit -am "pin: <what changed>"
  ./f300 build                          # builds the pins of the checked-out branch
  ```

  Then open a pull request against the component branch and one against `main` with the pin.
  The component pull request lands as a fast-forward, its commits pushed to the branch as they
  are (GitHub then shows it merged); the component branches have a linear history. A squash or
  rebase merge would replace the commits, and the pin would then name a commit outside the branch
  history (`./f300 check` fails on that).
  Pull requests against `main` may be squashed.
- **Upstream projects (frameworks, system, …):** change `patches/<project>/` and its line in
  `manifests/trees.txt` ([build.md](docs/build.md#manifest-and-patches)).
- Run `./f300 test` before opening a pull request (the unit tests of `scripts/`; needs only
  Python 3).
- Commit messages: the area and the change as the subject (`g2-common: gps: …`), the reason in the
  body. Docs state current facts and constraints, not history; the history of a decision worth
  keeping goes into a [decision record](docs/decisions/).

## Documentation

| Doc | Covers |
|---|---|
| [build.md](docs/build.md) | Build settings and resources, how the build works, manifest and patches, tests, partial builds |
| [flashing.md](docs/flashing.md) | The TWRP image, installing from TWRP or with `./f300 flash`, manual steps, GApps, first boot |
| [porting.md](docs/porting.md) | How the port is assembled on LineageOS 23.2: sources, platform patches, device tree, memory tuning |
| [kernel.md](docs/kernel.md) | eBPF port, own kernel changes, configuration, limits |
| [volte.md](docs/volte.md) | PhhIms, SK Telecom settings, turning VoLTE off, known issues |
| [gps.md](docs/gps.md) | GNSS HAL, SUPL servers, GPS week rollover, XTRA |
| [camera.md](docs/camera.md) | HALv1 camera path, video frame rates |
| [charging-control.md](docs/charging-control.md) | Charging control on the PMIC charge pause |
| [releasing.md](docs/releasing.md) | Release policy, versions, steps, test checklist, rollback |
| [decisions/](docs/decisions/) | Decision records: context, decision, consequences, evidence |
| [CHANGELOG.md](CHANGELOG.md) | Changes of each release, by area |

## Based on

[LineageOS](https://github.com/LineageOS) 23.2;
[Ultra-Legacy-Hippeastrum](https://github.com/Ultra-Legacy-Hippeastrum) `legacy_support_patches`
and the eBPF work of its hammerhead (Nexus 5) kernel; gyu9907's lineage-19.1 F300 device and kernel
trees ([gyu9907](https://github.com/gyu9907)); PhhIms from
[acroreiser/ims](https://github.com/acroreiser/ims) (a fork of
[phhusson/ims](https://github.com/phhusson/ims)).
