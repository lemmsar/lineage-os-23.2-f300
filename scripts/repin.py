#!/usr/bin/env python3
"""Pins manifests/pinned.xml to the commits of a synced tree.

  scripts/repin.py <heads file>

The heads file has a "<project path> <commit>" line per project of a tree synced with
manifests/f300-local.xml, recorded before scripts/apply-patches.sh runs (docs/releasing.md):

  repo forall -c 'echo $REPO_PATH $(git rev-parse HEAD)' > heads.txt

Every project of manifests/pinned.xml except this repository's branches (remote "f300", pinned
by ./f300 pin) gets the commit of its path. Projects missing from the heads file keep their pin,
and projects with neither a revision nor a path attribute are skipped; they and the projects only
the heads file has are listed, to pin, add or remove by hand.
"""
import os, sys

import manifest

TOP = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
PINNED = os.path.join(TOP, "manifests", "pinned.xml")


def main(heads_path: str) -> None:
    heads = {}
    with open(heads_path) as f:
        for line in f:
            if line.strip():
                path, commit = line.split()
                if not manifest.COMMIT.fullmatch(commit):
                    sys.exit(f"{heads_path}: not a commit id for {path}: {commit}")
                heads[path] = commit
    text = manifest.read(PINNED)
    try:
        projects = manifest.parse_projects(text)
    except manifest.ManifestError as e:
        sys.exit(f"manifests/pinned.xml: {e}")
    seen, revisions, missing, skipped = set(), [], [], []
    for project in projects:
        path = project.path
        seen.add(path)
        if project.remote == manifest.F300_REMOTE:
            continue
        if path not in heads:
            missing.append(path)
        elif project.revision != heads[path]:
            if project.can_set_revision:
                revisions.append((project, heads[path]))
            else:
                skipped.append(path)
    manifest.write(PINNED, manifest.set_revisions(text, revisions))
    print(f"{len(revisions)} pins changed")
    for path in skipped:
        print(f"skipped, no revision or path attribute to pin: {path} {heads[path]}")
    for path in missing:
        print(f"not in the heads file, pin kept: {path}")
    for path in sorted(set(heads) - seen):
        print(f"not in manifests/pinned.xml, add it by hand: {path}")


if __name__ == "__main__":
    if len(sys.argv) != 2:
        sys.exit("usage: scripts/repin.py <heads file>")
    main(sys.argv[1])
