"""scripts/twrp-image.py on synthetic boot images."""
import contextlib, gzip, hashlib, importlib.util, io, os, struct, tempfile, unittest

SCRIPTS = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))


def load(name, file):
    spec = importlib.util.spec_from_file_location(name, os.path.join(SCRIPTS, file))
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    return module


twrp_image = load("twrp_image", "twrp-image.py")
HEADER = "<8s10I16s512s32s1024s"
PARTITION_BYTES = 16 * 1024 * 1024
BUMP_MAGIC = bytes.fromhex("41a9e467744d1d1ba429f2ecea655279")
BOOT_RAMDISK = gzip.compress(b"init\0sepolicy\0")
TWRP_RAMDISK = gzip.compress(b"init\0twres/images/\0sbin/recovery\0")
DT = b"QCDT" + bytes(range(256)) * 12
BOOT = dict(kernel=b"\x01" * 5000, ramdisk=BOOT_RAMDISK, page_size=2048,
            cmdline=b"console=ttyHSL0,115200,n8 androidboot.hardware=g2",
            addrs=(0x00008000, 0x02000000, 0x01e00000))
TWRP = dict(kernel=b"\x02" * 7000, ramdisk=TWRP_RAMDISK, page_size=4096,
            cmdline=b"console=ttyHSL0,115200,n8 androidboot.hardware=g2 twrp",
            addrs=(0x10008000, 0x11000000, 0x10000100))


def image(kernel, ramdisk, page_size, cmdline, addrs, dt=DT, second=b"", magic=b"ANDROID!"):
    """A v0 boot image: header, kernel, ramdisk, second stage and device tree on page boundaries."""
    def pad(b):
        return b + bytes(-len(b) % page_size)
    header = struct.pack(HEADER, magic, len(kernel), addrs[0], len(ramdisk), addrs[1], len(second),
                         0x00f00000, addrs[2], page_size, len(dt), 0, b"", cmdline, b"", b"")
    return pad(header) + pad(kernel) + pad(ramdisk) + pad(second) + dt


def boot(**changes):
    return image(**dict(BOOT, **changes))


def twrp(**changes):
    return image(**dict(TWRP, **changes))


class Unpack(unittest.TestCase):
    def assertRejected(self, data, message):
        with self.assertRaises(SystemExit) as cm:
            twrp_image.unpack(data, "test.img")
        self.assertTrue(cm.exception.code.startswith("test.img: "))
        self.assertIn(message, cm.exception.code)

    def test_fields(self):
        for ps in (2048, 4096):
            with self.subTest(page_size=ps):
                self.assertEqual(twrp_image.unpack(boot(page_size=ps), "boot.img"), dict(
                    kernel=BOOT["kernel"], kernel_addr=0x00008000, ramdisk=BOOT_RAMDISK,
                    ramdisk_addr=0x02000000, tags_addr=0x01e00000, page_size=ps, dt=DT,
                    cmdline=BOOT["cmdline"]))

    def test_missing_magic(self):
        self.assertRejected(b"", "not an Android boot image")
        self.assertRejected(boot(magic=b"ANDROID?"), "not an Android boot image")

    def test_bad_page_size(self):
        self.assertRejected(boot(page_size=1024), "unexpected page size 1024")

    def test_truncated(self):
        self.assertRejected(boot()[:-1], "truncated (its sections end past the file)")

    def test_shorter_than_header(self):
        for size in (8, 43, 44, 1631):
            with self.subTest(size=size):
                self.assertRejected(boot()[:size], "truncated (shorter than a boot image header)")

    def test_no_qcdt(self):
        self.assertRejected(boot(dt=b"DTBH" + bytes(100)), "no QCDT device tree")

    def test_second_stage(self):
        self.assertRejected(boot(second=b"\x03" * 100), "second stage")


class Build(unittest.TestCase):
    def setUp(self):
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        self.dir = tmp.name
        self.boot = self.write("boot.img", boot())
        self.twrp = self.write("twrp.img.gz", gzip.compress(twrp()))
        self.out = os.path.join(self.dir, "out.img")

    def write(self, name, data):
        path = os.path.join(self.dir, name)
        with open(path, "wb") as f:
            f.write(data)
        return path

    def build(self, boot_path, twrp_path):
        with contextlib.redirect_stdout(io.StringIO()) as stdout:
            twrp_image.main(boot_path, twrp_path, self.out)
        return stdout.getvalue()

    def assertRejected(self, boot_path, twrp_path, message):
        with self.assertRaises(SystemExit) as cm:
            self.build(boot_path, twrp_path)
        self.assertIn(message, cm.exception.code)
        self.assertFalse(os.path.exists(self.out))

    def test_twrp_as_boot(self):
        self.assertRejected(self.twrp, self.twrp, "a TWRP image, not a boot.img")

    def test_swapped_arguments(self):
        self.assertRejected(self.twrp, self.boot, "a TWRP image, not a boot.img")

    def test_boot_as_twrp(self):
        self.assertRejected(self.boot, self.boot, "no TWRP ramdisk (arguments swapped?)")

    def test_twrp_ramdisk_not_gzip(self):
        lz4 = self.write("lz4.img", twrp(ramdisk=b"\x02\x21\x4c\x18" + bytes(100)))
        self.assertRejected(self.boot, lz4, "no TWRP ramdisk")
        cut = self.write("cut-ramdisk.img", twrp(ramdisk=TWRP_RAMDISK[:-10]))
        self.assertRejected(self.boot, cut, "no TWRP ramdisk")

    def test_broken_gzip(self):
        gz = gzip.compress(twrp())
        for name, data in (("magic.img.gz", gz[:2]), ("cut.img.gz", gz[:len(gz) // 2]),
                           ("garbage.img.gz", gz[:10] + b"\xff" * 100)):
            with self.subTest(name=name):
                self.assertRejected(self.boot, self.write(name, data),
                                    f"{name}: broken gzip file")

    def test_bad_inputs(self):
        self.assertRejected(self.write("bad.img", boot(magic=b"BOOTIMG!")), self.twrp,
                            "bad.img: not an Android boot image")
        self.assertRejected(self.boot, self.write("cut.img.gz", gzip.compress(twrp()[:-1])),
                            "cut.img.gz: truncated")

    def test_too_large(self):
        big = self.write("big.img", boot(kernel=bytes(PARTITION_BYTES)))
        self.assertRejected(big, self.twrp, "larger than the 16 MiB recovery partition")

    def test_image(self):
        printed = self.build(self.boot, self.twrp)
        with open(self.out, "rb") as f:
            out = f.read()
        self.assertEqual(len(out), PARTITION_BYTES)
        self.assertEqual(printed, f"{hashlib.sha256(out).hexdigest()}  {self.out}\n")
        self.assertFalse(os.path.exists(self.out + ".tmp"))

        kernel, ramdisk, ps = BOOT["kernel"], TWRP_RAMDISK, BOOT["page_size"]
        size = struct.calcsize(HEADER)
        fields = struct.unpack(HEADER, out[:size])
        self.assertEqual(fields[:11], (b"ANDROID!", len(kernel), 0x00008000, len(ramdisk),
                                       0x02000000, 0, 0, 0x01e00000, ps, len(DT), 0))
        name, cmdline, image_id, extra = fields[11:]
        self.assertEqual(name, bytes(16))
        self.assertEqual(cmdline.rstrip(b"\0"), TWRP["cmdline"])
        self.assertEqual(extra, bytes(1024))
        n = lambda b: struct.pack("<I", len(b))
        sha1 = hashlib.sha1(kernel + n(kernel) + ramdisk + n(ramdisk) + n(b"") + DT + n(DT))
        self.assertEqual(image_id, sha1.digest() + bytes(12))

        self.assertEqual(out[size:ps], bytes(ps - size))
        pos = ps
        for section in (kernel, ramdisk, DT):
            end = pos + len(section)
            self.assertEqual(out[pos:end], section)
            pos = (end + ps - 1) // ps * ps
            self.assertEqual(out[end:pos], bytes(pos - end))
        self.assertEqual(out[pos:pos + 16], BUMP_MAGIC)
        self.assertEqual(out[pos + 16:], bytes(PARTITION_BYTES - pos - 16))

        again = twrp_image.unpack(out, self.out)
        self.assertEqual((again["kernel"], again["ramdisk"], again["dt"]), (kernel, ramdisk, DT))


if __name__ == "__main__":
    unittest.main()
