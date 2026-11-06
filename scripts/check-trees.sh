#!/bin/bash
# Compares every patched project of a tree with manifests/trees.txt (the trees the published
# build was made from). Run after scripts/apply-patches.sh.
# Usage: scripts/check-trees.sh <source root>
set -euo pipefail
top=$(cd "$(dirname "$0")/.." && pwd)
src=$(cd "$1" && pwd)
bad=0
while read -r path want; do
  case "$path" in ""|"#"*) continue ;; esac
  got=$(git -C "$src/$path" rev-parse HEAD^{tree})
  if [ "$got" != "$want" ]; then
    echo "tree differs: $path ($got, expected $want)"; bad=1
  fi
done < "$top/manifests/trees.txt"
[ "$bad" = 0 ] && echo "all patched projects match manifests/trees.txt"
exit "$bad"
