# Releasing

## Policy

- **Monthly.** LineageOS 23.2 merges each month's Android security bulletin in the first week or
  two of the month (`release: Bump Security String to YYYY-MM-01` in vendor/lineage). A release
  follows within two weeks of that merge.
- LineageOS builds the mainline modules (the APEXes: media codecs, Conscrypt and its CA
  certificates, networking, time zone data) from source and signs them itself, so Google Play
  system updates, Google-signed `com.google.android.*` modules, never replace them. A release is
  the only way they get fixes. (This phone could not activate an updated APEX from /data anyway:
  its kernel has no dm-verity, `CONFIG_DM_VERITY` is off.)
- **Out of band**, as soon as it is ready:
  - a vulnerability under active exploitation in the bulletin;
  - a CA certificate change (a distrusted or a new root);
  - a time zone rule change that affects users;
  - a device fix that restores a broken function (such as the GPS week rollover).
- A new LineageOS version or Android QPR is a port of its own, not a monthly release.
- Only the latest release is supported.

## Versions and assets

- Tag on `main`: `23.2-YYYYMMDD`, the date in the zip's name (the UTC build date). The tagged commit
  pins the whole source tree and carries the release's `CHANGELOG.md` section.
- Release title: `LineageOS 23.2 YYYY-MM-DD (security patch YYYY-MM-01)`.
- Assets: the zip and its `.sha256`, as `./f300 build` writes them to `$WORK_DIR/dist`. The TWRP
  recovery images stay in the `originals` release.
- `CHANGELOG.md` has a section per release, newest first, headed
  `## 23.2-YYYYMMDD (security patch YYYY-MM-01)`, with the changes since the release before it by
  area. Changes merged between releases go under `## Unreleased`, which becomes the next release's
  section.
- A pre-release that never became the latest release has no section of its own. When another one
  replaces it, its section takes the new tag and the new changes: entries about the same thing become
  one, and a fault that only the replaced pre-release had is left out. The first lines of the section
  name the pre-releases it includes.
- Release notes: the security patch level, the LineageOS range merged, the device changes, the
  known issues that changed and the test results.

## Steps

1. Wait for the month's security bump in LineageOS 23.2. Push the pending commits of the
   component branches and pin them on `main` (`./f300 pin`).
2. In a separate tree, sync the upstream heads and record them before any patch is applied:

   ```sh
   repo init -u https://github.com/LineageOS/android.git -b lineage-23.2 --depth=1 --git-lfs
   cp <clone>/manifests/f300-local.xml .repo/local_manifests/f300.xml
   repo sync -c --no-tags --no-clone-bundle
   repo forall -c 'echo $REPO_PATH $(git rev-parse HEAD)' > heads.txt
   ```

3. Pin: `<clone>/scripts/repin.py heads.txt` sets every project of `manifests/pinned.xml` except
   this repository's branches to its synced commit, and lists the projects LineageOS added or
   removed; add or remove those entries by hand.
4. Apply the patches: `<clone>/scripts/apply-patches.sh .`. Where a patch no longer applies, fix it
   in that project and regenerate the series ([build.md](build.md#manifest-and-patches)), then
   `repo sync -d` and apply again until every series goes in. Record the patched trees:

   ```sh
   while read p _; do echo "$p $(git -C $p rev-parse HEAD^{tree})"; done \
     < <clone>/manifests/trees.txt > trees.new && mv trees.new <clone>/manifests/trees.txt
   ```

   A project that gains or loses its last patch is added to or removed from the list by hand.
5. Turn `## Unreleased` in `CHANGELOG.md` into the release's section, together with the section of a
   pre-release that this one replaces, commit on a branch of `main` and push it.
6. Build from a fresh clone with that branch checked out (`./f300 build` needs a branch, and it
   builds the branch's own pins).
7. Run the test checklist.
8. Merge, tag the commit, publish the release as a pre-release with the zip and its `.sha256`, and
   mark it the latest release after three days on a phone without a regression.

## Test checklist

Install the zip from TWRP as an update over the previous release, keeping data and GApps. Whenever
the install path changed, also test a first install over another ROM (factory reset, the zip,
GApps) and an install with `./f300 flash`. Then:

- the boot completes, SELinux is enforcing, Settings > About shows the new security patch level;
- GApps are still installed (addon.d);
- no system app runs from an update in `/data/app` left over from a test (`pm path me.phh.ims`
  prints a path in `/system`): the version code of the apps here never changes, so such a copy
  hides the one in the zip;
- voice calls in and out over VoLTE on SK Telecom, and SMS both ways. Call a mobile phone for more
  than 30 seconds and listen on both sides: a service number like 114 does not change the audio
  format at the answer, so it does not test that;
- LTE data and Wi-Fi; Bluetooth turns on;
- a GPS fix with SUPL assistance, with today's date in the NMEA sentences;
- camera photo and video, the flashlight;
- the sensors (auto-rotate), microSD, charging control;
- one night idle: no reboot (uptime), and VoLTE still registered in the morning.

A failed item blocks the release unless the previous release fails it too.

## Rollback

Back up data in TWRP before updating. To go back, install the previous release's zip from TWRP. A
downgrade over the same data usually works but is not guaranteed; restore the backup if apps
misbehave.
