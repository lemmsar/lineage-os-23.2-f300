#!/bin/bash
# Runs inside the build container (started by ./f300 build): syncs the source, applies
# legacy_support_patches and patches/, builds the zip, and makes the flash images.
# Environment: MANIFEST_BRANCH=<branch of this clone>, SYNC=1|0, JOBS=<parallel jobs>,
# SYNC_JOBS=<repo sync jobs>, CCACHE_SIZE=<ccache limit>.
set -eo pipefail
# The clone that ./f300 build mounts read-only at /mnt/$NAME. The path is spelled out because NAME
# is set by build.env inside the clone.
clone=/mnt/lineage-os-23.2-f300
. "$clone/build.env"
export USE_CCACHE=1 CCACHE_EXEC=/usr/bin/ccache CCACHE_DIR=/ccache
ccache -M "${CCACHE_SIZE:-60G}" >/dev/null
cd /src

if [ "$SYNC" = 1 ]; then
  echo "[$(date)] sync ($MANIFEST_BRANCH)"
  # This clone is the manifest repository; manifests/pinned.xml fixes every project's revision.
  rm -rf .repo/local_manifests
  repo init -u "file://$clone" -b "$MANIFEST_BRANCH" -m manifests/pinned.xml $REPO_INIT_ARGS
  # -d puts every project back on its manifest revision, dropping patches applied by a previous run.
  for attempt in 1 2 3; do
    repo sync -c -d --force-sync --no-tags --no-clone-bundle -j"${SYNC_JOBS:-8}" && break
    [ "$attempt" = 3 ] && exit 1
    sleep 30
  done
  echo "[$(date)] apply patches"
  "$clone/scripts/apply-patches.sh" /src
  "$clone/scripts/check-trees.sh" /src || echo "warning: the tree differs from the published build (see above)"
fi

echo "[$(date)] build"
source build/envsetup.sh
lunch "$LUNCH"
# Earlier builds' lineage-<date>-…zip names are hard links to the same OTA package, so they all
# carry this build's mtime: remove them, leaving this build's name the only one.
rm -f "$OUT"/lineage-*-UNOFFICIAL-f300.zip "$OUT"/lineage-*-UNOFFICIAL-f300.zip.sha256sum
# The rule of this file has no inputs, so an incremental build would keep the project revisions of
# the first one.
rm -f "$OUT/system/product/etc/build-manifest.xml"
m -j"$JOBS" bacon
zip=$(ls "$OUT"/lineage-*-UNOFFICIAL-f300.zip)
[ "$(echo "$zip" | wc -l)" = 1 ] || { echo "expected one zip in $OUT"; exit 1; }
name=$(basename "$zip")
cp "$zip" "/dist/$name"
(cd /dist && sha256sum "$name" > "$name.sha256")
echo "[$(date)] flash images"
python3 "$clone/scripts/zip2img.py" "/dist/$name" "/dist/${name%.zip}"
echo "[$(date)] BUILD OK: dist/$name, dist/${name%.zip}/"
