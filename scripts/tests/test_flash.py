"""./f300 flash and build against stand-ins for adb, TWRP and docker: no phone, no containers.

The stand-in phone is a directory. The scripts for the TWRP shell run in sh with their absolute paths
moved there; PHONE_PATH names a directory of tools to run them with (such as TWRP's own BusyBox).
"""
import gzip, hashlib, os, shutil, struct, subprocess, sys, tempfile, unittest, zipfile

TOP = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
SYSTEM_BYTES = 4 * 4096
OLD = b"old" * 3000
BY_NAME = "dev/block/platform/msm_sdcc.1/by-name"

ADB = r'''
import os, re, shutil, subprocess, sys
phone, args = os.environ["PHONE"], sys.argv[1:]
paths = re.compile(r"(?<![\w/.}])/(?=(data|cache|system|system_root|tmp|proc|dev/block)\b)")
if args[0] == "get-state":
    print("recovery")
    sys.exit()
with open(phone + "/calls", "a") as f:
    print(*args, file=f)
if args[0] == "push":
    shutil.copy(args[1], phone + args[2])
    if os.environ.get("DAMAGE") == os.path.basename(args[2]):
        with open(phone + args[2], "r+b") as f:
            f.truncate(os.path.getsize(args[1]) // 2)
elif args[0] == "shell":
    # Old adb versions take no longer service names than this.
    assert len("shell:" + args[1]) <= 1024, "script too long for adb shell"
    path = phone + "/bin:" + os.environ.get("PHONE_PATH", os.environ["PATH"])
    sh = shutil.which("sh", path=path)
    out = subprocess.run([sh, "-c", paths.sub(lambda m: phone + "/", args[1])], stdout=subprocess.PIPE,
                         env=dict(os.environ, PATH=path), stdin=subprocess.DEVNULL).stdout
    sys.stdout.buffer.write(out.replace(b"\n", b"\r\n"))
    sys.exit(0)  # the adbd of TWRP returns no exit status
'''
# system is 179:34 and boot 179:7; stat -L -t prints them in hex.
STAT = r'''
import os, sys
name = os.path.basename(sys.argv[-1])
assert sys.argv[1:3] == ["-L", "-t"]
if name not in os.environ.get("NO_STAT", ""):
    print(sys.argv[-1], "0 0 61b0 0 0 5 100 1 b3", {"system": "22", "boot": "7"}[name], "0 0 0 4096")
'''
UMOUNT = r'''
import os, sys
if os.environ.get("BUSY"):
    sys.exit("umount: can't umount: Device or resource busy")
info = os.environ["PHONE"] + "/proc/self/mountinfo"
with open(info) as f:
    lines = f.readlines()
with open(info, "w") as f:
    f.writelines(line for line in lines if line.split()[4] != sys.argv[1])
'''
TWRP = r'''
import os, shutil, sys
phone, args = os.environ["PHONE"], sys.argv[1:]
def log(text):
    with open(phone + "/tmp/recovery.log", "a") as f:
        print(text, file=f)
if args[0] == "wipe" and args[1] != os.environ.get("WIPE_FAILS"):
    for root, keep in {"data": (("data", "media"), ("cache", "")), "cache": (("cache", ""),),
                       "dalvik": (("data/dalvik-cache", ""),)}[args[1]]:
        for name in os.listdir(f"{phone}/{root}") if os.path.isdir(f"{phone}/{root}") else []:
            if name != keep:
                path = f"{phone}/{root}/{name}"
                shutil.rmtree(path) if os.path.isdir(path) else os.unlink(path)
elif args[0] == "install" and "INSTALL" in os.environ:
    log("I:Updater process ended with " + os.environ["INSTALL"])
'''
ZCAT = r'''
import gzip, sys
data = gzip.open(sys.argv[1]).read()
sys.stdout.buffer.write(data[:len(data) // 2])  # a damaged file: TWRP's zcat stops early and returns 0
'''
DOCKER = r'''
import os, sys
with open(os.environ["PHONE"] + "/calls", "a") as f:
    print(*sys.argv[1:], file=f)
if sys.argv[1:3] == ["container", "inspect"]:
    sys.exit(0 if sys.argv[3] == os.environ.get("RUNNING") else 1)
'''


def boot_image(mark, cut=0):
    pad = lambda b: b + bytes(-len(b) % 2048)
    parts = mark * 3000, b"ramdisk", b"QCDT" + bytes(100)
    header = struct.pack("<8s9I", b"ANDROID!", len(parts[0]), 0, len(parts[1]), 0, 0, 0, 0, 2048,
                         len(parts[2]))
    image = b"".join(map(pad, (header,) + parts)) + b"bump"
    return image[:len(image) - cut]


def sha(data):
    return hashlib.sha256(data).hexdigest()


class Sandbox(unittest.TestCase):
    def setUp(self):
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        self.dir = os.path.realpath(tmp.name)
        self.phone = os.path.join(self.dir, "phone")
        for d in ("scripts", "bin", "lib", "phone/bin", "phone/tmp", "phone/cache", "phone/proc/self",
                  "phone/data/media/0", "phone/" + BY_NAME):
            os.makedirs(os.path.join(self.dir, d))
        for name in ("f300", "scripts/zip2img.py", "scripts/twrp-image.py"):
            shutil.copy(os.path.join(TOP, name), os.path.join(self.dir, name))
        self.write("build.env", b"NAME=rom\nSYSTEM_BLOCKS=4\nCOMPONENTS=\n")
        # The test zips hold system.new.dat as it is.
        self.tool("bin/brotli", "import shutil, sys\nshutil.copyfileobj(sys.stdin.buffer, sys.stdout.buffer)")
        self.write("lib/brotli.py", b"raise ImportError\n")
        self.tool("bin/adb", ADB)
        for name in ("bin/sleep", "phone/bin/sync", "phone/bin/setprop"):
            self.tool(name, "")
        self.tool("phone/bin/stat", STAT)
        self.tool("phone/bin/umount", UMOUNT)
        self.tool("phone/bin/mount", "import sys\nsys.exit(1)")
        self.tool("phone/bin/twrp", TWRP)
        self.write(f"phone/{BY_NAME}/system", bytes(SYSTEM_BYTES))
        self.write(f"phone/{BY_NAME}/boot", OLD)
        self.write("phone/proc/mounts", "".join(
            f"/dev/block/x {self.phone}/{d} ext4 rw 0 0\n" for d in ("data", "cache")).encode())
        self.write("phone/proc/self/mountinfo", b"20 1 179:35 / /data rw - ext4 /dev/block/x rw\n")
        self.write("phone/tmp/recovery.log", b"I:Updater process ended with RC=0\n")
        self.write("phone/calls", b"")

    def write(self, name, data):
        path = os.path.join(self.dir, name)
        with open(path, "wb") as f:
            f.write(data)
        return path

    def read(self, name):
        with open(os.path.join(self.dir, name), "rb") as f:
            return f.read()

    def tool(self, name, code):
        os.chmod(self.write(name, f"#!{sys.executable} -IS\n{code}\n".encode()), 0o755)

    def calls(self, first):
        return [line for line in self.read("phone/calls").decode().splitlines() if line.startswith(first)]

    def run_f300(self, *args, answer="yes\n", **env):
        env = dict(os.environ, PATH=os.path.join(self.dir, "bin") + os.pathsep + os.environ["PATH"],
                   PYTHONPATH=os.path.join(self.dir, "lib"), PHONE=self.phone, HOME=self.dir, **env)
        return subprocess.run(["bash", "./f300", *args], cwd=self.dir, env=env, input=answer,
                              capture_output=True, text=True, timeout=120)


@unittest.skipUnless(shutil.which("sha256sum"), "the stand-in phone needs sha256sum")
class Flash(Sandbox):
    def make_zip(self, mark, name="rom.zip"):
        with zipfile.ZipFile(os.path.join(self.dir, name), "w") as z:
            z.writestr("META-INF/com/android/metadata", "pre-device=galbi,f300,vu3\n")
            z.writestr("system.transfer.list", "4\n2\n0\n0\nerase 2,0,4\nnew 4,0,1,2,3\n")
            z.writestr("system.new.dat.br", mark * 8192)
            z.writestr("boot.img", boot_image(mark))

    def flash(self, *args, **env):
        return self.run_f300("flash", *(args or ("rom.zip",)), **env)

    def assertInstalled(self, mark, p):
        self.assertEqual(p.returncode, 0, p.stdout + p.stderr)
        self.assertEqual(self.read(BY_NAME_BOOT), boot_image(mark))
        self.assertEqual(self.read(BY_NAME_SYSTEM),
                         mark * 4096 + bytes(4096) + mark * 4096 + bytes(4096))
        self.assertEqual(len(self.calls("reboot")), 1)
        self.assertFalse(os.path.exists(self.phone + "/data/media/0/f300-flash"))

    def assertStopped(self, p, message, boot=OLD, system=bytes(SYSTEM_BYTES)):
        self.assertEqual(p.returncode, 1, p.stdout + p.stderr)
        self.assertIn(message, p.stderr)
        self.assertEqual(self.calls("reboot"), [])
        self.assertEqual(self.read(BY_NAME_BOOT), boot)
        if system is not None:
            self.assertEqual(self.read(BY_NAME_SYSTEM), system)

    # Which images

    def test_zip(self):
        self.make_zip(b"A")
        self.assertInstalled(b"A", self.flash())

    def test_converts_a_zip_once(self):
        self.make_zip(b"A")
        self.assertIn("making the flash images", self.flash().stdout)
        self.assertNotIn("making the flash images", self.flash().stdout)

    def test_replaced_zip(self):
        for source in ("rom.zip", "rom", "rom/"):
            with self.subTest(source=source):
                self.make_zip(b"A")
                self.assertEqual(self.run_f300("images", "rom.zip").returncode, 0)
                self.make_zip(b"B")
                self.write("phone/calls", b"")
                self.assertInstalled(b"B", self.flash(source))

    def test_folder_without_the_record_of_its_zip(self):
        self.make_zip(b"A")
        self.assertEqual(self.run_f300("images", "rom.zip").returncode, 0)
        os.unlink(os.path.join(self.dir, "rom/zip.sha256"))
        p = self.flash()
        self.assertIn("making the flash images", p.stdout)
        self.assertInstalled(b"A", p)

    def test_folder_without_zip(self):
        self.make_zip(b"A")
        self.assertEqual(self.run_f300("images", "rom.zip").returncode, 0)
        os.unlink(os.path.join(self.dir, "rom/zip.sha256"))
        os.unlink(os.path.join(self.dir, "rom.zip"))
        self.assertInstalled(b"A", self.flash("rom"))

    def test_bad_boot_image(self):
        self.make_zip(b"A")
        self.assertEqual(self.run_f300("images", "rom.zip", "images").returncode, 0)
        good = boot_image(b"A")
        no_kernel = good[:8] + bytes(4) + good[12:]
        no_dt = good.replace(b"QCDT", b"DTBH")
        for data, message in ((b"", "not a boot image"), (bytes(len(good)), "not a boot image"),
                              (good[:30], "broken header"), (good[:4096], "truncated"),
                              (no_kernel, "lacks a kernel"), (no_dt, "no QCDT device tree"),
                              (good + bytes(16 << 20), "larger than")):
            with self.subTest(message=message, size=len(data)):
                self.write("images/boot.img", data)
                sums = self.read("images/SHA256SUMS").decode().splitlines()
                self.write("images/SHA256SUMS", "".join(
                    f"{sha(data)}  boot.img\n" if line.endswith("  boot.img") else line + "\n"
                    for line in sums).encode())
                self.assertStopped(self.flash("images"), message)
                self.assertEqual(self.calls(""), [])

    # What is written, and when not

    def test_damaged_copy(self):
        self.make_zip(b"A")
        gapps = self.write("gapps.zip", b"gapps")
        for name in ("system.raw.img.gz", "boot.img", "gapps.zip"):
            with self.subTest(name=name):
                self.assertStopped(self.flash("rom.zip", "--gapps", gapps, DAMAGE=name),
                                   "nothing was written")

    def test_mounted(self):
        data = self.read("phone/proc/self/mountinfo")
        mount = lambda dev, at: f"21 1 {dev} / {at} rw - ext4 /dev/block/y rw\n".encode()
        system, root = self.phone + "/system", self.phone + "/system_root"
        self.make_zip(b"A")
        for lines, env in ((mount("179:34", system), dict(BUSY="1")),
                           (mount("179:34", root), dict(BUSY="1")),
                           (mount("179:34", system) + mount("179:34", "/held"), {}),
                           (mount("179:7", "/held"), {}), (b"", dict(NO_STAT="system")),
                           (b"", dict(NO_STAT="boot"))):
            with self.subTest(lines=lines, env=env):
                self.write("phone/proc/self/mountinfo", data + lines)
                self.assertStopped(self.flash(**env), "nothing was written")
        os.unlink(self.phone + "/proc/self/mountinfo")
        self.assertStopped(self.flash(), "nothing was written")

    def test_unmounts_system(self):
        self.make_zip(b"A")
        for at in ("system", "system_root"):
            with self.subTest(at=at):
                self.write("phone/calls", b"")
                self.write("phone/proc/self/mountinfo",
                           f"21 1 179:34 / {self.phone}/{at} rw - ext4 /dev/block/y rw\n".encode())
                self.assertInstalled(b"A", self.flash())

    def test_system_cut_short(self):
        self.make_zip(b"A")
        self.tool("phone/bin/zcat", ZCAT)
        self.assertStopped(self.flash(), "boot was not touched", system=None)

    def test_boot_not_written(self):
        self.make_zip(b"A")
        os.chmod(os.path.join(self.dir, BY_NAME_BOOT), 0o444)
        if os.access(os.path.join(self.dir, BY_NAME_BOOT), os.W_OK):
            self.skipTest("running as root")
        self.assertStopped(self.flash(), "writing boot failed", system=None)

    # Factory reset and GApps

    def fill_data(self):
        for d in ("data/app/x", "data/data/y", "data/user_de/0", "data/system", "data/dalvik-cache",
                  "cache/z"):
            os.makedirs(os.path.join(self.phone, d), exist_ok=True)
        self.write("phone/data/system/packages.xml", b"")
        self.write("phone/data/media/0/photo.jpg", b"")

    def test_wipe(self):
        self.make_zip(b"A")
        self.fill_data()
        self.assertInstalled(b"A", self.flash("rom.zip", "--wipe"))
        self.assertEqual(os.listdir(self.phone + "/data"), ["media"])
        self.assertEqual(os.listdir(self.phone + "/data/media/0"), ["photo.jpg"])
        self.assertEqual(os.listdir(self.phone + "/cache"), [])

    def test_wipe_fails(self):
        self.make_zip(b"A")
        gapps = self.write("gapps.zip", b"gapps")
        for step, finished in (("data", "nothing"), ("cache", "data")):
            with self.subTest(step=step):
                self.fill_data()
                p = self.flash("rom.zip", "--wipe", "--gapps", gapps, WIPE_FAILS=step, INSTALL="RC=0")
                self.assertStopped(p, f"stopped at 'twrp wipe {step}' (finished: {finished})",
                                   boot=boot_image(b"A"), system=None)
                self.assertEqual(self.calls("shell setprop"), [])

    def test_wipe_cannot_mount(self):
        self.make_zip(b"A")
        self.write("phone/proc/mounts", b"")
        self.assertStopped(self.flash("rom.zip", "--wipe"), "stopped at 'twrp wipe data'",
                           boot=boot_image(b"A"), system=None)

    def test_wipe_cancelled(self):
        self.make_zip(b"A")
        self.assertStopped(self.flash("rom.zip", "--wipe", answer="no\n"), "cancelled")
        self.assertEqual(self.calls(""), [])

    def test_gapps(self):
        self.make_zip(b"A")
        gapps = self.write("gapps.zip", b"gapps")
        ok, failed = "I:Updater process ended with RC=0\n", "Updater process ended with ERROR: 1\n"
        for before, result, good in ((ok, None, False), (ok, "ERROR: 1", False), (ok, "RC=0", True),
                                     (failed, "RC=0", True), ("", None, False), ("", "RC=0", True)):
            with self.subTest(before=before, result=result):
                self.write("phone/calls", b"")
                self.write("phone/tmp/recovery.log", before.encode())
                p = self.flash("rom.zip", "--gapps", gapps, **({"INSTALL": result} if result else {}))
                if good:
                    self.assertInstalled(b"A", p)
                else:
                    self.assertStopped(p, "GApps install failed", boot=boot_image(b"A"), system=None)


BY_NAME_BOOT, BY_NAME_SYSTEM = (f"phone/{BY_NAME}/{name}" for name in ("boot", "system"))


@unittest.skipUnless(sys.platform == "linux", "./f300 build needs Linux")
class Build(Sandbox):
    def setUp(self):
        super().setUp()
        self.tool("bin/docker", DOCKER)
        os.mkdir(os.path.join(self.dir, "manifests"))
        # ./f300 build checks the pins first; here there are none.
        self.write("scripts/manifest.py", b"")
        for args in (["init", "-q", "-b", "main"], ["-c", "user.name=t", "-c", "user.email=t@example.com",
                                                    "commit", "-q", "--allow-empty", "-m", "x"]):
            subprocess.run(["git", "-C", self.dir, *args], check=True)

    def build(self, work, **env):
        p = self.run_f300("build", WORK_DIR=os.path.join(self.dir, work), **env)
        names = [line.split("--name ")[1].split()[0] for line in self.calls("run ")]
        return p, names

    def test_container_per_work_dir(self):
        for work in ("one", "two", "one/../one"):
            self.assertEqual(self.build(work)[0].returncode, 0)
        names = self.build("two")[1]
        self.assertEqual(len(names), 4)
        self.assertEqual((names[0], names[1]), (names[2], names[3]))
        self.assertNotEqual(names[0], names[1])
        self.assertEqual([c for c in self.calls("rm") if "-f" in c.split()], [])

    def test_running_build_is_left_alone(self):
        name = self.build("one")[1][0]
        p, names = self.build("one", RUNNING=name)
        self.assertEqual(p.returncode, 1)
        self.assertIn(f"still running; wait for it or stop it: docker rm -f {name}", p.stderr)
        self.assertEqual(names, [name])
        self.assertEqual(len(self.build("two", RUNNING=name)[1]), 2)


if __name__ == "__main__":
    unittest.main()
