"""scripts/manifest.py on synthetic manifests."""
import importlib.util, os, subprocess, sys, tempfile, unittest

SCRIPTS = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))


def load(name, file):
    spec = importlib.util.spec_from_file_location(name, os.path.join(SCRIPTS, file))
    module = importlib.util.module_from_spec(spec)
    # dataclasses look the module up in sys.modules while the class is created.
    sys.modules[name] = module
    spec.loader.exec_module(module)
    return module


manifest = load("manifest", "manifest.py")
PINS = dict(art="a" * 40, build="b" * 40, tools="c" * 40, device="d" * 40, phhims="e" * 40)
# One project per line as repo writes them, plus a hand-written one: split over two lines, a tab,
# single quotes and spaces around "=".
MANIFEST = """<?xml version="1.0" encoding="UTF-8"?>
<manifest>
  <remote name="f300" fetch="file:///mnt"/>
  <default remote="github" revision="refs/heads/lineage-23.2" sync-j="4"/>
  <project name="LineageOS/android_art" path="art" revision="{art}" upstream="refs/heads/lineage-23.2" groups="pdk"/>
  <project name="LineageOS/android_build" path="build/make" revision="{build}" upstream="refs/heads/lineage-23.2">
    <linkfile src="core" dest="build/core"/>
  </project>
  <project name="platform/prebuilts/tools" revision="{tools}" clone-depth="1"/>
  <extend-project name="LineageOS/android_art" groups="extra"/>
  <project path="external/rnnoise"\tname='amikhasenko/rnnoise' remote = "github"
           revision="refs/heads/android-build" />
  <project name="lineage-os-23.2-f300" path="device/lge/f300" remote="f300" revision="{device}" upstream="device" dest-branch="device"/>
  <project name="lineage-os-23.2-f300" path="packages/apps/PhhIms" remote="f300" revision="{phhims}" upstream="phhims" dest-branch="phhims"/>
</manifest>
"""
TEXT = MANIFEST.format(**PINS)
DEVICE_TAG = ('<project name="lineage-os-23.2-f300" path="device/lge/f300" remote="f300" '
              f'revision="{PINS["device"]}" upstream="device" dest-branch="device"/>')


def wrap(tags):
    """A manifest with the tags from line 3 on."""
    return f'<?xml version="1.0" encoding="UTF-8"?>\n<manifest>\n{tags}\n</manifest>\n'


class Parse(unittest.TestCase):
    def test_projects(self):
        found = [(p.line, p.name, p.path, p.remote, p.upstream, p.revision)
                 for p in manifest.parse_projects(TEXT)]
        self.assertEqual(found, [
            (5, "LineageOS/android_art", "art", None, "refs/heads/lineage-23.2", PINS["art"]),
            (6, "LineageOS/android_build", "build/make", None, "refs/heads/lineage-23.2",
             PINS["build"]),
            (9, "platform/prebuilts/tools", "platform/prebuilts/tools", None, None, PINS["tools"]),
            (11, "amikhasenko/rnnoise", "external/rnnoise", "github", None,
             "refs/heads/android-build"),
            (13, "lineage-os-23.2-f300", "device/lge/f300", "f300", "device", PINS["device"]),
            (14, "lineage-os-23.2-f300", "packages/apps/PhhIms", "f300", "phhims",
             PINS["phhims"]),
        ])

    def test_tag_as_written(self):
        projects = manifest.parse_projects(TEXT)
        self.assertEqual(projects[3].tag, '<project path="external/rnnoise"\tname=\'amikhasenko/'
                         'rnnoise\' remote = "github"\n           revision="refs/heads/android-build" />')
        self.assertEqual(projects[4].tag, DEVICE_TAG)
        self.assertEqual(projects[0].attrs["groups"], "pdk")

    def test_commented_out(self):
        text = wrap('  <!-- <project name="old/one" path="one"/> -->\n'
                    '  <!-- old/two and old/three:\n'
                    '  <project name="old/two" path="two"/>\n'
                    '  <project name="old/three" path="three" -->\n'
                    '  <project name="new/four" path="four"/><!--<project name="old/five"/>-->')
        found = [(p.line, p.name) for p in manifest.parse_projects(text)]
        self.assertEqual(found, [(7, "new/four")])

    def test_malformed(self):
        cases = [
            ('<project name="a" path="a"\n  <project name="b" path="b"/>',
             'unterminated <project> tag: <project name="a" path="a"'),
            ('<project name="a" path="a"', 'unterminated <project> tag: <project name="a" path="a"'),
            ('<project name=a path="a"/>', 'attributes do not parse: <project name=a path="a"/>'),
            ('<project name="a" sync-c/>', 'attributes do not parse: <project name="a" sync-c/>'),
            ('<project name="a path="a"/>', 'attributes do not parse: <project name="a path="a"/>'),
            ('<project name="a" path="a" path="b"/>',
             'attribute path given twice: <project name="a" path="a" path="b"/>'),
            ('<project path="a" revision="main"/>',
             'no name attribute: <project path="a" revision="main"/>'),
            ('<!-- <project name="a" path="a"/>\n</manifest>', "unterminated comment"),
        ]
        for tags, reason in cases:
            with self.subTest(tags=tags):
                with self.assertRaises(manifest.ManifestError) as cm:
                    manifest.parse_projects(wrap(tags))
                self.assertEqual(str(cm.exception), f"line 3: {reason}")


class SetRevisions(unittest.TestCase):
    def set_paths(self, text, revisions):
        """set_revisions with the projects given by path."""
        projects = {p.path: p for p in manifest.parse_projects(text)}
        return manifest.set_revisions(text, [(projects[k], v) for k, v in revisions.items()])

    def test_only_revisions_change(self):
        new = "1" * 40
        expected = (TEXT.replace(PINS["art"], new)
                    .replace('revision="refs/heads/android-build"', f'revision="{new}"')
                    .replace(PINS["phhims"], "2" * 40))
        revisions = {"art": new, "external/rnnoise": new, "packages/apps/PhhIms": "2" * 40}
        self.assertEqual(self.set_paths(TEXT, revisions), expected)
        crlf = TEXT.replace("\n", "\r\n")
        self.assertEqual(self.set_paths(crlf, revisions), expected.replace("\n", "\r\n"))

    def test_same_revisions(self):
        projects = manifest.parse_projects(TEXT)
        self.assertEqual(manifest.set_revisions(TEXT, [(p, p.revision) for p in projects]), TEXT)
        self.assertEqual(manifest.set_revisions(TEXT, []), TEXT)

    def test_added_in_front_of_path(self):
        text = wrap('  <project name="platform/prebuilts/misc" path="prebuilts/misc"/>\n'
                    '  <project name="platform/prebuilts/go"\n           path="prebuilts/go"/>')
        expected = wrap(f'  <project name="platform/prebuilts/misc" revision="{"1" * 40}" '
                        'path="prebuilts/misc"/>\n'
                        f'  <project name="platform/prebuilts/go"\n           revision="{"2" * 40}" '
                        'path="prebuilts/go"/>')
        result = self.set_paths(text, {"prebuilts/misc": "1" * 40, "prebuilts/go": "2" * 40})
        self.assertEqual(result, expected)

    def test_no_revision_or_path(self):
        text = wrap('  <project name="platform/prebuilts/misc" groups="pdk"/>')
        project, = manifest.parse_projects(text)
        self.assertFalse(project.can_set_revision)
        with self.assertRaises(manifest.ManifestError) as cm:
            manifest.set_revisions(text, [(project, "1" * 40)])
        self.assertEqual(str(cm.exception), "line 3: no revision or path attribute: "
                         '<project name="platform/prebuilts/misc" groups="pdk"/>')

    def test_twice(self):
        project = manifest.parse_projects(TEXT)[0]
        with self.assertRaises(ValueError):
            manifest.set_revisions(TEXT, [(project, "1" * 40), (project, "2" * 40)])

    def test_file_bytes_kept(self):
        with tempfile.TemporaryDirectory() as tmp:
            path = os.path.join(tmp, "pinned.xml")
            data = TEXT.replace("\n", "\r\n").encode()
            with open(path, "wb") as f:
                f.write(data)
            manifest.write(path, manifest.read(path))
            with open(path, "rb") as f:
                self.assertEqual(f.read(), data)


class Cli(unittest.TestCase):
    """The pins and set-pins commands that ./f300 check and ./f300 pin run."""

    def setUp(self):
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        self.path = os.path.join(tmp.name, "pinned.xml")

    def run_cli(self, *args, text=TEXT):
        with open(self.path, "w") as f:
            f.write(text)
        p = subprocess.run([sys.executable, os.path.join(SCRIPTS, "manifest.py"), *args],
                           capture_output=True, text=True)
        with open(self.path) as f:
            return p, f.read()

    def test_pins(self):
        p, text = self.run_cli("pins", self.path)
        self.assertEqual((p.returncode, p.stderr), (0, ""))
        self.assertEqual(p.stdout, f"device {PINS['device']}\nphhims {PINS['phhims']}\n")
        self.assertEqual(text, TEXT)

    def test_unparseable_pins(self):
        cases = [DEVICE_TAG.replace(PINS["device"], "refs/heads/device"),
                 DEVICE_TAG.replace(PINS["device"], PINS["device"][:39]),
                 DEVICE_TAG.replace(' upstream="device"', ""),
                 DEVICE_TAG.replace(f' revision="{PINS["device"]}"', "")]
        for tag in cases:
            with self.subTest(tag=tag):
                p, _ = self.run_cli("pins", self.path, text=TEXT.replace(DEVICE_TAG, tag))
                self.assertEqual(p.returncode, 1)
                self.assertEqual(p.stdout, f"phhims {PINS['phhims']}\n")
                self.assertEqual(p.stderr, f"cannot parse pin: {tag}\n")

    def test_no_pins(self):
        text = "".join(line for line in TEXT.splitlines(True) if 'remote="f300" ' not in line)
        p, _ = self.run_cli("pins", self.path, text=text)
        self.assertEqual((p.returncode, p.stdout), (1, ""))
        self.assertEqual(p.stderr, f'{self.path}: no project with remote="f300"\n')

    def test_malformed(self):
        for command in (["pins", self.path], ["set-pins", self.path, "device", "1" * 40]):
            with self.subTest(command=command[0]):
                p, text = self.run_cli(*command, text=wrap('<project path="a"/>'))
                self.assertEqual((p.returncode, p.stdout), (1, ""))
                self.assertEqual(p.stderr,
                                 f'{self.path}: line 3: no name attribute: <project path="a"/>\n')

    def test_set_pins(self):
        p, text = self.run_cli("set-pins", self.path, "device", "1" * 40, "phhims", "2" * 40)
        self.assertEqual((p.returncode, p.stdout, p.stderr), (0, "", ""))
        self.assertEqual(text, MANIFEST.format(**dict(PINS, device="1" * 40, phhims="2" * 40)))

    def test_set_pins_rejected(self):
        cases = [(["device", "main"], "not a commit id for device: main"),
                 (["device", "1" * 40, "kernel", "2" * 40],
                  f'{self.path}: no project with remote="f300" and upstream kernel')]
        for args, message in cases:
            with self.subTest(args=args):
                p, text = self.run_cli("set-pins", self.path, *args)
                self.assertEqual((p.returncode, p.stderr), (1, message + "\n"))
                self.assertEqual(text, TEXT)

    def test_usage(self):
        for args in ([], ["pins"], ["set-pins", self.path], ["set-pins", self.path, "device"],
                     ["pin", self.path]):
            with self.subTest(args=args):
                p, _ = self.run_cli(*args)
                self.assertNotEqual(p.returncode, 0)
                self.assertIn("usage: scripts/manifest.py pins <manifest>", p.stderr)


if __name__ == "__main__":
    unittest.main()
