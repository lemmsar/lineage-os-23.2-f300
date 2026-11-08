"""The legacy_support_patches project list of scripts/apply-patches.sh."""
import os, subprocess, tempfile, unittest

SCRIPTS = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
# The layout of Ultra-Legacy-Hippeastrum's apply.sh: a function, then one call per project.
APPLY_SH = """#!/bin/bash
apply_patches_for() {
\tWHERE=$1
    echo "Patches for $WHERE"
}

apply_patches_for bionic
apply_patches_for frameworks/base \t
apply_patches_for system/tools/mkbootimg

echo "done"
"""


class LegacyProjects(unittest.TestCase):
    def run_script(self, apply_sh):
        with tempfile.TemporaryDirectory() as src:
            os.mkdir(os.path.join(src, "legacy_support_patches"))
            with open(os.path.join(src, "legacy_support_patches", "apply.sh"), "w") as f:
                f.write(apply_sh)
            return subprocess.run(["bash", os.path.join(SCRIPTS, "apply-patches.sh"), src],
                                  capture_output=True, text=True)

    def test_projects_in_order(self):
        # The projects have no patches here, so the run stops later at this repository's patches/.
        p = self.run_script(APPLY_SH)
        legacy = [line for line in p.stdout.splitlines() if line.endswith("(legacy_support_patches)")]
        self.assertEqual(legacy, ["== bionic (legacy_support_patches)",
                                  "== frameworks/base (legacy_support_patches)",
                                  "== system/tools/mkbootimg (legacy_support_patches)"])

    def test_no_projects_found(self):
        p = self.run_script(APPLY_SH.replace("apply_patches_for ", "apply_patches "))
        self.assertNotEqual(p.returncode, 0)
        self.assertEqual(p.stdout, "")
        self.assertIn("no 'apply_patches_for <project>' lines", p.stderr)


if __name__ == "__main__":
    unittest.main()
