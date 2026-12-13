"""scripts/zip2img.py on a synthetic OTA zip."""
import contextlib, gzip, hashlib, importlib.util, io, os, struct, subprocess, sys, tempfile, unittest, zipfile
from unittest import mock

SCRIPTS = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))


def load(name, file):
    spec = importlib.util.spec_from_file_location(name, os.path.join(SCRIPTS, file))
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    return module


zip2img = load("zip2img", "zip2img.py")
BLOCK_BYTES = 4096
PARTITION_BLOCKS = 300  # over 256, so one range can span two of main()'s 1 MiB writes
METADATA = "ota-type=BLOCK\npre-device=galbi,f300,vu3\n"
# Header (version, blocks written or zeroed, stash entries, max stash), then the commands.
TRANSFER_V4 = "4\n8\n0\n0\nerase 2,0,300\nnew 4,0,2,5,7\nzero 2,7,10\nnew 2,10,11\n"


def boot_image(kernel=b"kernel", ramdisk=b"ramdisk", dt=b"QCDT" + bytes(100)):
    pad = lambda b: b + bytes(-len(b) % 2048)
    header = struct.pack("<8s9I", b"ANDROID!", len(kernel), 0, len(ramdisk), 0, 0, 0, 0, 2048, len(dt))
    return pad(header) + pad(kernel) + pad(ramdisk) + pad(dt) + b"bump"


BOOT = boot_image()


def blocks(first, count):
    """system.new.dat content: each block filled with its own number."""
    return b"".join(i.to_bytes(2, "little") * (BLOCK_BYTES // 2)
                    for i in range(first, first + count))


def sparse_image():
    """The image TRANSFER_V4 makes from blocks(0, 5)."""
    img = bytearray(PARTITION_BLOCKS * BLOCK_BYTES)
    for pos, n in ((0, 0), (1, 1), (5, 2), (6, 3), (10, 4)):
        img[pos * BLOCK_BYTES:(pos + 1) * BLOCK_BYTES] = blocks(n, 1)
    return bytes(img)


def uncompressed(z, name):
    """Stands in for decompress_brotli: the test zip stores system.new.dat as is; uneven chunks."""
    data = z.read(name)
    for i in range(0, len(data), 5000):
        yield data[i:i + 5000]


def sha(data):
    return hashlib.sha256(data).hexdigest()


class Ranges(unittest.TestCase):
    def test_valid(self):
        self.assertEqual(zip2img.parse_ranges("2,0,10"), [(0, 10)])
        self.assertEqual(zip2img.parse_ranges("4,0,2,5,7"), [(0, 2), (5, 7)])
        self.assertEqual(zip2img.parse_ranges("0"), [])

    def assertRejected(self, texts, reason):
        for text in texts:
            with self.subTest(text=text):
                with self.assertRaises(SystemExit) as cm:
                    zip2img.parse_ranges(text)
                self.assertEqual(cm.exception.code, f"bad range set: {text} ({reason})")

    def test_wrong_count(self):
        self.assertRejected(("4,0,1", "2,0,1,2", "3,0,1,2", "1,5"),
                            "the count does not match the numbers")

    def test_backwards_or_empty(self):
        self.assertRejected(("2,5,3", "2,5,5", "4,0,2,7,7"), "a range ends at or before its start")

    def test_not_numbers(self):
        self.assertRejected(("", "2,0,x", "2,0,-1", "2, 0,1", "2,0,1,", "2,0,1\n"),
                            "not comma-separated block numbers")


class Image(unittest.TestCase):
    def setUp(self):
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        self.dir = tmp.name
        self.out = os.path.join(self.dir, "out")
        self.find_brotli = lambda: (None, "brotli")

    def convert(self, transfer_list, new_dat, *flags, boot=BOOT, metadata=METADATA):
        zpath = os.path.join(self.dir, "rom.zip")
        with zipfile.ZipFile(zpath, "w") as z:
            if metadata is not None:
                z.writestr("META-INF/com/android/metadata", metadata)
            z.writestr("system.transfer.list", transfer_list)
            z.writestr("system.new.dat.br", new_dat)
            z.writestr("boot.img", boot)
        with mock.patch.object(zip2img, "decompress_brotli", uncompressed), \
                mock.patch.object(zip2img, "find_brotli", self.find_brotli), \
                mock.patch.object(zip2img, "read_system_blocks", lambda: PARTITION_BLOCKS), \
                mock.patch.object(sys, "argv", ["zip2img.py", zpath, self.out] + list(flags)), \
                contextlib.redirect_stdout(io.StringIO()):
            zip2img.main()

    def read(self, name):
        with open(os.path.join(self.out, name), "rb") as f:
            return f.read()

    def sums(self):
        with open(os.path.join(self.out, "SHA256SUMS")) as f:
            return [tuple(reversed(line.split())) for line in f]

    def assertExits(self, message, transfer_list=TRANSFER_V4, new_dat=blocks(0, 5), **parts):
        with self.assertRaises(SystemExit) as cm:
            self.convert(transfer_list, new_dat, "--raw", **parts)
        self.assertIn(message, cm.exception.code)
        self.assertFalse(os.path.exists(os.path.join(self.out, "SHA256SUMS")))
        self.assertFalse(os.path.exists(os.path.join(self.out, "zip.sha256")))

    def test_version_4(self):
        self.convert(TRANSFER_V4, blocks(0, 5), "--raw")
        self.assertEqual(self.read("system.raw.img"), sparse_image())
        self.assertEqual(self.read("boot.img"), BOOT)
        self.assertEqual(self.sums(), [("system.raw.img", sha(sparse_image())),
                                       ("boot.img", sha(BOOT))])
        self.assertFalse(os.path.exists(os.path.join(self.out, "system.raw.img.gz")))

    def test_records_the_zip(self):
        self.convert(TRANSFER_V4, blocks(0, 5))
        with open(os.path.join(self.dir, "rom.zip"), "rb") as f:
            self.assertEqual(self.read("zip.sha256").decode(), f"{sha(f.read())}  rom.zip\n")

    def test_failure_leaves_no_finished_folder(self):
        self.convert(TRANSFER_V4, blocks(0, 5))
        self.assertExits("shorter than the transfer list", new_dat=blocks(0, 4))

    def test_no_brotli_keeps_the_folder(self):
        self.convert(TRANSFER_V4, blocks(0, 5), "--raw")
        before = self.sums()
        self.find_brotli = mock.Mock(side_effect=SystemExit("needs the python brotli module"))
        with self.assertRaises(SystemExit):
            self.convert(TRANSFER_V4, blocks(0, 5), "--raw")
        self.assertEqual(self.sums(), before)

    def test_version_1(self):
        self.convert("1\n5\nnew 4,0,2,5,7\nnew 2,10,11\n", blocks(0, 5), "--raw")
        self.assertEqual(self.read("system.raw.img"), sparse_image())

    def test_gzip(self):
        self.convert(TRANSFER_V4, blocks(0, 5))
        gz = self.read("system.raw.img.gz")
        self.assertEqual(gzip.decompress(gz), sparse_image())
        self.assertFalse(os.path.exists(os.path.join(self.out, "system.raw.img")))
        self.assertEqual(self.sums(), [("system.raw.img", sha(sparse_image())),
                                       ("boot.img", sha(BOOT)), ("system.raw.img.gz", sha(gz))])

    def test_range_over_one_write(self):
        self.convert("4\n270\n0\n0\nnew 2,20,290\n", blocks(0, 270), "--raw")
        self.assertEqual(self.read("system.raw.img"),
                         bytes(20 * BLOCK_BYTES) + blocks(0, 270) + bytes(10 * BLOCK_BYTES))

    def test_data_too_short(self):
        self.assertExits("shorter than the transfer list", TRANSFER_V4, blocks(0, 4))

    def test_data_too_long(self):
        self.assertExits("longer than the transfer list", TRANSFER_V4, blocks(0, 6))

    def test_beyond_partition(self):
        self.assertExits("beyond the partition", "4\n2\n0\n0\nnew 2,299,301\n", blocks(0, 2))

    def test_bad_range_in_transfer_list(self):
        self.assertExits("bad range set: 2,7,5", "4\n2\n0\n0\nnew 2,7,5\n", blocks(0, 2))

    def test_incremental_command(self):
        self.assertExits("unsupported transfer list command 'move'",
                         "4\n1\n0\n0\nmove 2,0,1 1 2,1,2\n", b"")

    def test_block_count(self):
        self.assertExits("writes 5 and zeroes 3 blocks, its header says 9",
                         TRANSFER_V4.replace("4\n8\n", "4\n9\n"))

    def test_nothing_written(self):
        self.assertExits("writes 0 and zeroes 0 blocks, its header says 1", "4\n1\n0\n0\n", b"")
        self.assertExits("writes 0 and zeroes 0 blocks, its header says 0", "4\n0\n0\n0\n", b"")

    def test_other_device(self):
        self.assertExits("not for the f300 (pre-device=d802)", metadata="pre-device=d802\n")
        self.assertExits("not for the f300", metadata="pre-device=f3000\n")
        self.assertExits("not an OTA package", metadata=None)

    def test_bad_boot_image(self):
        for message, boot in (("not an Android boot image", b""),
                              ("not an Android boot image", bytes(8192)),
                              ("truncated", BOOT[:40]), ("truncated", BOOT[:4096]),
                              ("no kernel or no ramdisk", boot_image(kernel=b"")),
                              ("no kernel or no ramdisk", boot_image(ramdisk=b"")),
                              ("no QCDT device tree", boot_image(dt=b"")),
                              ("larger than the 16 MiB", boot_image(kernel=bytes(16 << 20)))):
            with self.subTest(message=message, size=len(boot)):
                self.assertExits(message, boot=boot)


class Brotli(unittest.TestCase):
    """decompress_brotli with stand-ins for the brotli tool and the Python module."""
    DATA = blocks(0, 600)  # more than the pipes and zip2img.py's read size hold

    def setUp(self):
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        self.dir = tmp.name
        self.zip = os.path.join(self.dir, "rom.zip")
        with zipfile.ZipFile(self.zip, "w") as z:
            z.writestr("new.dat.br", self.DATA)

    def damage(self):
        with open(self.zip, "r+b") as f:
            f.seek(len(self.DATA) // 2)
            f.write(b"damaged")

    def run_tool(self, code, use="print(sum(map(len, chunks)))"):
        """Runs decompress_brotli in a process of its own, since a regression would hang it."""
        with open(os.path.join(self.dir, "brotli"), "w") as f:
            f.write(f"#!{sys.executable}\nimport shutil, sys\n{code}\n")
        os.chmod(f.name, 0o755)
        with open(os.path.join(self.dir, "brotli.py"), "w") as f:
            f.write("raise ImportError\n")  # hides an installed module
        driver = (f"import contextlib, runpy, sys, zipfile\n"
                  f"f = runpy.run_path({os.path.join(SCRIPTS, 'zip2img.py')!r})['decompress_brotli']\n"
                  f"with contextlib.closing(f(zipfile.ZipFile({self.zip!r}), 'new.dat.br')) as chunks:\n"
                  f"    {use}\n")
        env = dict(os.environ, PATH=self.dir + os.pathsep + os.environ["PATH"], PYTHONPATH=self.dir)
        return subprocess.run([sys.executable, "-c", driver], env=env, capture_output=True,
                              text=True, timeout=30)

    COPY = "shutil.copyfileobj(sys.stdin.buffer, sys.stdout.buffer)"

    def test_tool(self):
        p = self.run_tool(self.COPY)
        self.assertEqual((p.returncode, p.stdout), (0, f"{len(self.DATA)}\n"), p.stderr)

    def test_tool_damaged_zip(self):
        self.damage()
        p = self.run_tool(self.COPY)
        self.assertEqual(p.returncode, 1)
        self.assertIn("new.dat.br: Bad CRC-32", p.stderr)

    def test_tool_fails(self):
        for code in ("sys.exit(1)", self.COPY + "; sys.stdout.flush(); sys.exit(1)"):
            with self.subTest(code=code):
                p = self.run_tool(code)
                self.assertEqual((p.returncode, p.stderr), (1, "brotli failed\n"))

    def test_caller_stops_early(self):
        p = self.run_tool(self.COPY, "next(chunks); sys.exit('enough')")
        self.assertEqual((p.returncode, p.stderr), (1, "enough\n"))

    def test_module(self):
        for finished in (True, False):
            with self.subTest(finished=finished):
                decoder = mock.Mock(process=lambda chunk: chunk, is_finished=lambda: finished)
                with mock.patch.dict(sys.modules, brotli=mock.Mock(Decompressor=lambda: decoder)):
                    chunks = zip2img.decompress_brotli(zipfile.ZipFile(self.zip), "new.dat.br")
                    if finished:
                        self.assertEqual(b"".join(chunks), self.DATA)
                    else:
                        with self.assertRaises(SystemExit) as cm:
                            b"".join(chunks)
                        self.assertIn("ends too early", cm.exception.code)


if __name__ == "__main__":
    unittest.main()
