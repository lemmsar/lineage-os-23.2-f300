#!/usr/bin/env python3
"""Reads the <project> entries of a repo manifest and rewrites their revisions in place.

  scripts/manifest.py pins <manifest>
  scripts/manifest.py set-pins <manifest> <branch> <commit> [<branch> <commit> ...]

pins prints a "<branch> <commit>" line, in file order, for each project of this repository's
branches (remote "f300"): its upstream and revision attributes. It reports a project without an
upstream, or with a revision that is not a commit id, as "cannot parse pin: <tag>" on stderr and
then exits with 1, as it does when no project has remote "f300". set-pins sets the revision of the
projects of each branch to the commit. ./f300 check and ./f300 pin use the two commands;
scripts/repin.py imports the module.

manifests/pinned.xml is reviewed in diffs, so a rewrite changes only revision values (or adds a
missing revision attribute) and leaves every other byte as it was. An XML parser would write the
file back with its own attribute order and whitespace, so the tags are read with regular
expressions instead, strictly: a <project> tag that does not parse stops the caller rather than
being left out.
"""
from __future__ import annotations

import re, sys
from collections.abc import Iterable
from dataclasses import dataclass

F300_REMOTE = "f300"
COMMIT = re.compile(r"[0-9a-f]{40}")
# A comment, or a <project> start tag up to its ">". Comments are matched so that the projects
# commented out in them are passed over, as repo passes them over. A tag stops at "<", so an
# unterminated tag does not run into the next one.
TAG_OR_COMMENT = re.compile(r"<!--.*?(?:-->|\Z)|<project(?=[\s/>]|\Z)[^<>]*>?", re.S)
ATTR = re.compile(r"""\s+([\w.:-]+)\s*=\s*(?:"([^"]*)"|'([^']*)')""")
TAG_END = re.compile(r"\s*/?>")


class ManifestError(Exception):
    """A <project> tag that does not parse, or a project whose revision cannot be set."""

    def __init__(self, line: int, reason: str) -> None:
        super().__init__(f"line {line}: {reason}")


@dataclass(frozen=True)
class Project:
    """A <project> start tag of a manifest."""

    tag: str  # as written
    line: int  # where the tag starts, from 1
    attrs: dict[str, str]
    # Per attribute, offsets in the manifest text: the start of its name, and the start and end of
    # its value without the quotes.
    offsets: dict[str, tuple[int, int, int]]

    @property
    def name(self) -> str:
        return self.attrs["name"]

    @property
    def path(self) -> str:
        """The checkout path; repo uses the name when the path attribute is missing."""
        return self.attrs.get("path", self.name)

    @property
    def remote(self) -> str | None:
        return self.attrs.get("remote")

    @property
    def upstream(self) -> str | None:
        return self.attrs.get("upstream")

    @property
    def revision(self) -> str | None:
        return self.attrs.get("revision")

    @property
    def can_set_revision(self) -> bool:
        """set_revisions needs a revision attribute to replace or a path attribute to add one at."""
        return "revision" in self.attrs or "path" in self.attrs


def read(path: str) -> str:
    # newline="" keeps CRLF line ends, which a rewrite must leave as they are.
    with open(path, encoding="utf-8", newline="") as f:
        return f.read()


def write(path: str, text: str) -> None:
    with open(path, "w", encoding="utf-8", newline="") as f:
        f.write(text)


def parse_projects(text: str) -> list[Project]:
    """The <project> start tags of a manifest outside comments, in file order.

    Raises ManifestError for an unterminated comment, or a tag that is unterminated, has an
    attribute that is not name="value" (or name='value'), repeats an attribute or has no name
    attribute.
    """
    projects = []
    line, counted_to = 1, 0
    for m in TAG_OR_COMMENT.finditer(text):
        line += text.count("\n", counted_to, m.start())
        counted_to = m.start()
        tag = m.group()
        if tag.startswith("<!--"):
            if not tag.endswith("-->"):
                raise ManifestError(line, "unterminated comment")
            continue
        if not tag.endswith(">"):
            raise ManifestError(line, f"unterminated <project> tag: {tag.rstrip()}")
        attrs, offsets = {}, {}
        pos = m.start() + len("<project")
        while a := ATTR.match(text, pos, m.end()):
            key = a.group(1)
            value_group = 2 if a.group(2) is not None else 3
            if key in attrs:
                raise ManifestError(line, f"attribute {key} given twice: {tag}")
            attrs[key] = a.group(value_group)
            offsets[key] = (a.start(1), a.start(value_group), a.end(value_group))
            pos = a.end()
        if not TAG_END.fullmatch(text, pos, m.end()):
            raise ManifestError(line, f"attributes do not parse: {tag}")
        if "name" not in attrs:
            raise ManifestError(line, f"no name attribute: {tag}")
        projects.append(Project(tag, line, attrs, offsets))
    return projects


def set_revisions(text: str, revisions: Iterable[tuple[Project, str]]) -> str:
    """The text with the revision attribute of each project set, every other byte as it was.

    The projects come from parse_projects(text). A project without a revision attribute gets one in
    front of its path attribute (name="…" revision="…" path="…"); one without either raises
    ManifestError (see Project.can_set_revision).
    """
    edits, edited = [], set()
    for project, revision in revisions:
        name_at = project.offsets["name"][0]
        if name_at in edited:
            raise ValueError(f"line {project.line}: two revisions for one project")
        edited.add(name_at)
        if "revision" in project.offsets:
            _, start, end = project.offsets["revision"]
            edits.append((start, end, revision))
        elif "path" in project.offsets:
            start = project.offsets["path"][0]
            edits.append((start, start, f'revision="{revision}" '))
        else:
            raise ManifestError(project.line, f"no revision or path attribute: {project.tag}")
    parts, pos = [], 0
    for start, end, new in sorted(edits):
        parts += (text[pos:start], new)
        pos = end
    parts.append(text[pos:])
    return "".join(parts)


def read_pin(project: Project) -> tuple[str, str] | None:
    """The branch and commit a project of remote f300 is pinned to: its upstream and revision.

    None when the upstream is missing or the revision is not a commit id.
    """
    if project.upstream and project.revision and COMMIT.fullmatch(project.revision):
        return project.upstream, project.revision
    return None


def print_pins(path: str) -> int:
    projects = [p for p in parse_projects(read(path)) if p.remote == F300_REMOTE]
    if not projects:
        print(f'{path}: no project with remote="{F300_REMOTE}"', file=sys.stderr)
        return 1
    status = 0
    for project in projects:
        pin = read_pin(project)
        if pin:
            print(*pin)
        else:
            print(f"cannot parse pin: {project.tag}", file=sys.stderr)
            status = 1
    return status


def set_pins(path: str, commits: dict[str, str]) -> int:
    for branch, commit in commits.items():
        if not COMMIT.fullmatch(commit):
            print(f"not a commit id for {branch}: {commit}", file=sys.stderr)
            return 1
    text = read(path)
    revisions = [(p, commits[p.upstream]) for p in parse_projects(text)
                 if p.remote == F300_REMOTE and p.upstream in commits]
    unknown = sorted(set(commits) - {p.upstream for p, _ in revisions})
    if unknown:
        print(f'{path}: no project with remote="{F300_REMOTE}" and upstream {", ".join(unknown)}',
              file=sys.stderr)
        return 1
    write(path, set_revisions(text, revisions))
    return 0


def main(args: list[str]) -> int:
    try:
        if len(args) == 2 and args[0] == "pins":
            return print_pins(args[1])
        if len(args) >= 4 and len(args) % 2 == 0 and args[0] == "set-pins":
            return set_pins(args[1], dict(zip(args[2::2], args[3::2])))
    except ManifestError as e:
        sys.exit(f"{args[1]}: {e}")
    sys.exit("usage: scripts/manifest.py pins <manifest>\n"
             "       scripts/manifest.py set-pins <manifest> <branch> <commit> [<branch> <commit> ...]")


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
