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
import os, re, sys

TOP = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
PINNED = os.path.join(TOP, "manifests", "pinned.xml")
TAG = re.compile(r"<project\b[^>]*?/?>")
ATTR = re.compile(r'\s([\w-]+)="([^"]*)"')


def main(heads_path: str) -> None:
    heads = {}
    with open(heads_path) as f:
        for line in f:
            if line.strip():
                path, commit = line.split()
                if not re.fullmatch(r"[0-9a-f]{40}", commit):
                    sys.exit(f"{heads_path}: not a commit id for {path}: {commit}")
                heads[path] = commit
    with open(PINNED) as f:
        text = f.read()
    seen, changes, missing, skipped = set(), 0, [], []

    def repin(m):
        nonlocal changes
        tag = m.group(0)
        attrs = dict(ATTR.findall(tag))
        path = attrs.get("path", attrs.get("name"))
        seen.add(path)
        if attrs.get("remote") == "f300":
            return tag
        if path not in heads:
            missing.append(path)
            return tag
        if attrs.get("revision") == heads[path]:
            return tag
        if "revision" in attrs:
            new = re.sub(r'\srevision="[^"]*"', f' revision="{heads[path]}"', tag, count=1)
        else:
            new = tag.replace(" path=", f' revision="{heads[path]}" path=', 1)
        if new == tag:
            skipped.append(path)
        else:
            changes += 1
        return new

    text = TAG.sub(repin, text)
    with open(PINNED, "w") as f:
        f.write(text)
    print(f"{changes} pins changed")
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
