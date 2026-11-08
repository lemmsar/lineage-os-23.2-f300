#!/bin/bash
# Applies to a synced tree, in this order:
#   1. Ultra-Legacy-Hippeastrum legacy_support_patches: the projects of its apply.sh in that order,
#      the 0*.patch files of each, except LEGACY_SKIP (build.env); `git am -3 --ignore-whitespace`
#      as apply.sh does. apply.sh itself is not run: it stops at frameworks/base 0009, which does
#      not apply to the pinned frameworks/base;
#   2. patches/<project path>/*.patch of this repository.
# Usage: scripts/apply-patches.sh <source root>
set -euo pipefail
top=$(cd "$(dirname "$0")/.." && pwd)
src=$(cd "$1" && pwd)
. "$top/build.env"
lsp="$src/legacy_support_patches"
[ -f "$lsp/apply.sh" ] || { echo "no legacy_support_patches/apply.sh in $src" >&2; exit 1; }

projects=$(sed -n 's/^apply_patches_for[[:space:]]\{1,\}\([^[:space:]]\{1,\}\)[[:space:]]*$/\1/p' "$lsp/apply.sh")
[ -n "$projects" ] || {
  echo "no 'apply_patches_for <project>' lines in $lsp/apply.sh: its format changed;" \
    "update how scripts/apply-patches.sh reads the project list" >&2
  exit 1
}
for project in $projects; do
  echo "== $project (legacy_support_patches)"
  for f in "$lsp/$project"/0*.patch; do
    [ -e "$f" ] || continue
    case " $LEGACY_SKIP " in
      *" $project/$(basename "$f") "*) echo "   left out: $(basename "$f")"; continue ;;
    esac
    git -C "$src/$project" am -q -3 --ignore-whitespace "$f"
  done
done

dir="$top/patches"
find "$dir" -name '*.patch' -exec dirname {} \; | sort -u | while read -r d; do
  project=${d#"$dir"/}
  echo "== $project"
  git -C "$src/$project" am -q --3way "$d"/*.patch
done
