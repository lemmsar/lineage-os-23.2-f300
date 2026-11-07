# Releasing

## Policy

- **Monthly.** LineageOS 23.2 merges each month's Android security bulletin in the first week or
  two of the month (`release: Bump Security String to YYYY-MM-01` in vendor/lineage). A release
  follows within two weeks of that merge.
- LineageOS builds the mainline modules (the APEXes: media codecs, Conscrypt and its CA
  certificates, networking, time zone data) from source and signs them itself, so Google Play
  system updates, Google-signed `com.google.android.*` modules, never replace them. A release is
  the only way they get fixes. (This phone could not activate an updated APEX from /data anyway:
  kernel 3.4 has no dm-verity.)
- **Out of band**, as soon as it is ready:
  - a vulnerability under active exploitation in the bulletin;
  - a CA certificate change (a distrusted or a new root);
  - a time zone rule change that affects users;
  - a device fix that restores a broken function (such as the GPS week rollover).
- A new LineageOS version or Android QPR is a port of its own, not a monthly release.
- Only the latest release is supported.

## Versions and assets

- Tag on `main`: `23.2-YYYYMMDD`, the release date. The tagged commit pins the whole source tree.
- Release title: `LineageOS 23.2 YYYY-MM-DD (security patch YYYY-MM-01)`.
- Assets: the zip and its `SHA256SUMS`. The TWRP images stay in the `originals` release.
- `CHANGELOG.md` gets a section per release, newest first.
- Release notes: the security patch level, the LineageOS range merged, the device changes, the
  known issues that changed and the test results.

## Steps

1. Wait for the month's security bump in LineageOS 23.2, and check that the Ultra-Legacy-Hippeastrum
   `legacy_support_patches` still apply to it.
2. Sync a tree to the LineageOS heads with `manifests/f300-local.xml` and run
   `scripts/apply-patches.sh` ([build.md](build.md#using-an-existing-lineageos-232-checkout)).
   Rebase the patches that no longer apply, then regenerate `patches/` and `manifests/trees.txt`
   ([build.md](build.md#manifest-and-patches)).
3. Pin: set the revisions of the LineageOS projects in `manifests/pinned.xml` to the synced commits
   (before the patches); `./f300 pin` for the branches of this repository.
4. Build from a fresh clone of the release commit: `./f300 build`.
5. Run the test checklist.
6. Tag the commit, publish the release as a pre-release and update `CHANGELOG.md`. Mark it the
   latest release after three days on a phone without a regression.

## Test checklist

Install the zip from TWRP as an update over the previous release, keeping data and GApps. Then:

- the boot completes, SELinux is enforcing, Settings > About shows the new security patch level;
- GApps are still installed (addon.d);
- voice calls in and out, VoLTE registration on SK Telecom, SMS both ways;
- LTE data and Wi-Fi;
- a GPS fix with SUPL assistance, with today's date in the NMEA sentences;
- camera photo and video, the flashlight;
- one night idle: no reboot (uptime), and VoLTE still registered in the morning.

A failed item blocks the release unless the previous release fails it too.

## Rollback

Back up data in TWRP before updating. To go back, install the previous release's zip from TWRP. A
downgrade over the same data usually works but is not guaranteed; restore the backup if apps
misbehave.
