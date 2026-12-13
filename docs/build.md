# Build

```sh
./f300 build            # sync the pinned tree, apply the patches, build -> $WORK_DIR/dist
./f300 build --no-sync  # rebuild the existing tree
```

Settings live in `config.env` (copy of `config.env.example`): `WORK_DIR`, `CPUS`, `MEMORY`,
`NICE` (0 = normal; about 10 on a shared host), `JOBS` (default `CPUS`), `SYNC_JOBS` (default 8)
and `CCACHE_SIZE` (default 60G).

`WORK_DIR` holds `src/` (the source tree), `ccache/`, `dist/` (zips, sha256 and the flash images)
and `logs/`. Only one build at a time runs in a `WORK_DIR`: the container is named after it, and
`./f300 build` stops with a message, without touching that container, while it still runs.

## Resources

- Disk: about 300 GB (the `--depth=1` source with its repo metadata, `out/`, and ccache).
- Memory: about one job per 4 GB of `MEMORY` (64 GB: `JOBS=16`). In the r8 phase each app's r8
  runs with a 4 GB heap next to an 8 GB ninja; more jobs run out of memory on a first build.
- On a host that runs other services, cap the container (`CPUS`, `MEMORY`) below what they need
  and raise `NICE`. The container has no swap of its own (`--memory-swap` = `--memory`).

## How it works

1. `f300` makes the component branches local (fast-forward only) and enables
   `uploadpack.allowReachableSHA1InWant`, so repo can fetch pinned commits from the clone.
2. `docker/Dockerfile` builds the image `lineage-os-23.2-f300-env` with the host uid/gid, so the
   outputs belong to the host user.
3. `scripts/in-container.sh`:
   1. `repo init` with this clone (read-only at `/mnt/lineage-os-23.2-f300`) as the manifest
      repository, the checked-out branch and `-m manifests/pinned.xml`; a pull request branch
      therefore builds its own pins;
   2. `repo sync -d`, which also drops patches applied by a previous run;
   3. `scripts/apply-patches.sh`: first the `legacy_support_patches`, then `patches/`
      ([below](#manifest-and-patches));
   4. `scripts/check-trees.sh` compares every patched project with `manifests/trees.txt` and warns
      when one differs from the expected tree;
   5. `lunch lineage_f300-bp4a-userdebug && m bacon`; the zip and its sha256 go to `/dist`;
   6. `scripts/zip2img.py` makes the flash images next to it (`dist/<zip name>/`:
      `boot.img`, `system.raw.img.gz`, `SHA256SUMS`, `zip.sha256`; see
      [flashing.md](flashing.md)).

repo reads the **committed** manifest; `patches/` is read from the working tree.

## Manifest and patches

`manifests/pinned.xml` pins every project: the LineageOS 23.2 projects and the projects of the
local manifest (`manifests/f300-local.xml`) at the revisions this ROM was built from, the five
f300 projects (`remote="f300"`: device, g2-common, kernel, vendor and `packages/apps/PhhIms`) at
commits of this repository's branches. PhhIms' git submodules (repo does not fetch submodules)
are projects of their own, nested in `packages/apps/PhhIms` and pinned to the upstream commits
its gitlinks name; a change of a gitlink needs the same change of that project's revision.

```sh
git switch device            # or g2-common, kernel, vendor, phhims
# edit, commit, git push origin device
git switch main
./f300 pin                   # pin the new branch tip
git commit -am "pin: …" && git push
./f300 build
```

`scripts/apply-patches.sh` changes the synced tree in two steps:

1. **legacy_support_patches** (Ultra-Legacy-Hippeastrum, pinned like every other project): the
   patches legacy devices need on LineageOS 23.2. The script applies the projects of its
   `apply.sh`, in that order, with `git am -3 --ignore-whitespace`, as `apply.sh` does. It does not
   run `apply.sh`: that script stops at `frameworks/base/0009-allow-microG-on-user-build.patch`,
   which does not apply to the pinned frameworks/base. `LEGACY_SKIP` in `build.env` leaves out
   frameworks/base 0009-0012 (0010-0012 add HD/VoLTE status bar icons this ROM does not use).
   The 15 projects it changes: bionic, device/lineage/sepolicy, frameworks/av, frameworks/base,
   frameworks/native, hardware/broadcom/wlan, hardware/libhardware, hardware/qcom-caf/common,
   hardware/ril, packages/modules/Connectivity, system/core, system/libhidl, system/libhwbinder,
   system/sepolicy, system/tools/mkbootimg.
2. **patches/<project path>/**: this port's changes, `git format-patch` series on top of step 1.

Changes to upstream projects: commit in `WORK_DIR/src/<project>` on top of the applied series, then
`git format-patch -N --binary --no-signature -o <clone>/patches/<project> <first commit>^..HEAD`
(remove the old files first; numbering restarts at 0001), and update the project's line in
`manifests/trees.txt` with `git -C WORK_DIR/src/<project> rev-parse HEAD^{tree}`.

## Using an existing LineageOS 23.2 checkout

```sh
repo init -u https://github.com/LineageOS/android.git -b lineage-23.2 --depth=1 --git-lfs
cp manifests/f300-local.xml .repo/local_manifests/f300.xml
repo sync -c --no-tags --no-clone-bundle
<clone>/scripts/apply-patches.sh .
source build/envsetup.sh && lunch lineage_f300-bp4a-userdebug && m bacon
```

This follows the branch heads, so patches may stop applying when LineageOS moves on;
`manifests/pinned.xml` is the reference state.

## Tests

`./f300 test` runs `python3 -m unittest discover -s scripts/tests` on any host with Python 3: no
Docker, network or phone. The tests feed synthetic data to `zip2img.py`, `twrp-image.py`,
`manifest.py`, `repin.py` and the legacy patch list of `apply-patches.sh`, and run `./f300 flash`
and `./f300 build` with stand-ins for adb, TWRP's commands and Docker, using the standard library
only.
`./f300 test -v` names each test.

## Logs across boots

To read logcat from TWRP after a failed or hung boot, let logd write it to /data/misc/logd
(debuggable builds only):

```sh
adb root
adb shell setprop persist.logd.logpersistd.size 16
adb shell setprop persist.logd.logpersistd.rotate_kbytes 1024
adb shell setprop persist.logd.logpersistd logcatd
```

## Partial builds (inside the container, in `WORK_DIR/src`)

- `m bootimage`: kernel and ramdisk. The device is not Treble, so the SELinux policy is in the boot
  ramdisk; test policy changes by flashing boot.img (the kernel refuses live policy reloads).
- `m <module>` then `adb root && adb remount` and push the file; keep the SELinux label (write into
  the existing file with `cat >` or `chcon` afterwards). Replace a running binary with `cp` to a new
  name and `mv` over it.
- `m --soong-only <modules>` checks Soong modules without the Kati pass.

## Gotchas

- The Android 16 recovery image does not fit the 16 MB recovery partition. It is built only for the
  OTA packaging; TWRP stays the recovery.
- The kernel is built with the GCC 4.9 prebuilt (`TARGET_KERNEL_CLANG_COMPILE := false`);
  the kernel's `scripts/gcc-wrapper.py` turns every kernel warning into an error.
- With a custom `OUT_DIR`, LineageOS kernel.mk passes a relative `O=` and the kernel build fails;
  keep the default `out/`.
- Never modify a source tree while a build uses it. `WORK_DIR/src` is separate from this clone.
