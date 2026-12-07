"""scripts/repin.py on a synthetic pinned.xml and heads file."""
import os, shutil, subprocess, sys, tempfile, unittest

SCRIPTS = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
PINNED = """<?xml version="1.0" encoding="UTF-8"?>
<manifest>
  <remote name="f300" fetch="file:///mnt"/>
  <default remote="github" revision="refs/heads/lineage-23.2" sync-j="4" sync-c="true"/>
  <project name="LineageOS/android_art" path="art" revision="{art}" upstream="refs/heads/lineage-23.2" groups="pdk"/>
  <project name="LineageOS/android_build" path="build/make" revision="{build}" upstream="refs/heads/lineage-23.2">
    <linkfile src="core" dest="build/core"/>
  </project>
  <project name="platform/prebuilts/tools" revision="{tools}" clone-depth="1"/>
  <project name="lineage-os-23.2-f300" path="device/lge/f300" remote="f300" revision="{device}" upstream="device" dest-branch="device"/>
</manifest>
"""
PINS = dict(art="a" * 40, build="b" * 40, tools="c" * 40, device="d" * 40)
PATHS = dict(art="art", build="build/make", tools="platform/prebuilts/tools",
             device="device/lge/f300")


def heads(**commits):
    return "".join(f"{PATHS.get(k, k)} {v}\n" for k, v in commits.items())


class Repin(unittest.TestCase):
    """Runs a copy of the script and of the module it imports; the script rewrites
    manifests/pinned.xml next to its scripts/."""

    def setUp(self):
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        self.dir = tmp.name
        os.mkdir(os.path.join(self.dir, "scripts"))
        os.mkdir(os.path.join(self.dir, "manifests"))
        for name in ("repin.py", "manifest.py"):
            shutil.copy(os.path.join(SCRIPTS, name), os.path.join(self.dir, "scripts", name))
        self.script = os.path.join(self.dir, "scripts", "repin.py")
        self.pinned = os.path.join(self.dir, "manifests", "pinned.xml")

    def repin(self, heads_text, pinned=PINNED.format(**PINS)):
        with open(self.pinned, "w") as f:
            f.write(pinned)
        heads_path = os.path.join(self.dir, "heads.txt")
        with open(heads_path, "w") as f:
            f.write(heads_text)
        p = subprocess.run([sys.executable, self.script, heads_path], capture_output=True,
                           text=True)
        with open(self.pinned) as f:
            return p, f.read()

    def test_unchanged(self):
        p, text = self.repin(heads(**PINS))
        self.assertEqual(p.returncode, 0, p.stderr)
        self.assertEqual(p.stdout, "0 pins changed\n")
        self.assertEqual(text, PINNED.format(**PINS))

    def test_changed(self):
        new = dict(art="1" * 40, build="2" * 40, tools="3" * 40)
        p, text = self.repin(heads(**dict(PINS, **new)))
        self.assertEqual(p.returncode, 0, p.stderr)
        self.assertEqual(p.stdout, "3 pins changed\n")
        self.assertEqual(text, PINNED.format(**dict(PINS, **new)))

    def test_missing_from_heads(self):
        p, text = self.repin(heads(art="1" * 40, tools=PINS["tools"], device=PINS["device"]))
        self.assertEqual(p.returncode, 0, p.stderr)
        self.assertEqual(p.stdout, "1 pins changed\nnot in the heads file, pin kept: build/make\n")
        self.assertEqual(text, PINNED.format(**dict(PINS, art="1" * 40)))

    def test_only_in_heads(self):
        p, text = self.repin(heads(**PINS) + "external/new " + "e" * 40 + "\n")
        self.assertEqual(p.returncode, 0, p.stderr)
        self.assertEqual(p.stdout,
                         "0 pins changed\nnot in manifests/pinned.xml, add it by hand: external/new\n")
        self.assertEqual(text, PINNED.format(**PINS))

    def test_commented_out(self):
        tag = '<project name="LineageOS/android_art" path="art" revision="{art}"'
        pinned = PINNED.replace(tag, "<!-- " + tag).replace('groups="pdk"/>', 'groups="pdk"/> -->')
        p, text = self.repin(heads(**dict(PINS, art="1" * 40)), pinned.format(**PINS))
        self.assertEqual(p.returncode, 0, p.stderr)
        self.assertEqual(p.stdout, "0 pins changed\nnot in manifests/pinned.xml, add it by hand: art\n")
        self.assertEqual(text, pinned.format(**PINS))

    def test_f300_untouched(self):
        p, text = self.repin(heads(**dict(PINS, device="9" * 40)))
        self.assertEqual(p.stdout, "0 pins changed\n")
        self.assertEqual(text, PINNED.format(**PINS))
        p, text = self.repin(heads(art=PINS["art"], build=PINS["build"], tools=PINS["tools"]))
        self.assertEqual(p.stdout, "0 pins changed\n")
        self.assertEqual(text, PINNED.format(**PINS))

    def test_default_revision(self):
        tag = '<project name="LineageOS/android_art" path="art" revision="{art}"'
        pinned = PINNED.replace(tag, '<project name="LineageOS/android_art" path="art"')
        p, text = self.repin(heads(**PINS), pinned.format(**PINS))
        self.assertEqual(p.stdout, "1 pins changed\n")
        self.assertEqual(text, PINNED.format(**PINS).replace(
            'name="LineageOS/android_art" path="art" revision="{0}"'.format(PINS["art"]),
            'name="LineageOS/android_art" revision="{0}" path="art"'.format(PINS["art"])))

    def test_no_revision_or_path(self):
        pinned = PINNED.replace("</manifest>",
                                '  <project name="platform/prebuilts/misc"/>\n</manifest>')
        misc = "platform/prebuilts/misc " + "f" * 40
        p, text = self.repin(heads(**dict(PINS, art="1" * 40)) + misc + "\n", pinned.format(**PINS))
        self.assertEqual(p.returncode, 0, p.stderr)
        self.assertEqual(p.stdout, "1 pins changed\n"
                         f"skipped, no revision or path attribute to pin: {misc}\n")
        self.assertEqual(text, pinned.format(**dict(PINS, art="1" * 40)))

    def test_malformed_manifest(self):
        pinned = PINNED.replace('clone-depth="1"', "clone-depth=1").format(**PINS)
        p, text = self.repin(heads(**dict(PINS, art="1" * 40)), pinned)
        self.assertNotEqual(p.returncode, 0)
        self.assertEqual(p.stdout, "")
        self.assertEqual(p.stderr, "manifests/pinned.xml: line 9: attributes do not parse: "
                         f'<project name="platform/prebuilts/tools" revision="{PINS["tools"]}" '
                         "clone-depth=1/>\n")
        self.assertEqual(text, pinned)

    def test_bad_commit(self):
        p, text = self.repin(heads(**dict(PINS, art="main")))
        self.assertNotEqual(p.returncode, 0)
        self.assertIn("not a commit id for art: main", p.stderr)
        self.assertEqual(text, PINNED.format(**PINS))

    def test_usage(self):
        p = subprocess.run([sys.executable, self.script], capture_output=True, text=True)
        self.assertNotEqual(p.returncode, 0)
        self.assertIn("usage: scripts/repin.py <heads file>", p.stderr)


if __name__ == "__main__":
    unittest.main()
