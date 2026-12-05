"""scripts/zip2img.py on a synthetic OTA zip."""
import contextlib, gzip, hashlib, importlib.util, io, os, sys, tempfile, unittest, zipfile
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
BOOT = b"ANDROID!" + bytes(range(256)) * 4
# Header (version, blocks written, stash entries, max stash), then the commands.
TRANSFER_V4 = "4\n5\n0\n0\nerase 2,0,300\nnew 4,0,2,5,7\nzero 2,7,10\nnew 2,10,11\n"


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

    def convert(self, transfer_list, new_dat, *flags):
        zpath = os.path.join(self.dir, "rom.zip")
        with zipfile.ZipFile(zpath, "w") as z:
            z.writestr("system.transfer.list", transfer_list)
            z.writestr("system.new.dat.br", new_dat)
            z.writestr("boot.img", BOOT)
        with mock.patch.object(zip2img, "decompress_brotli", uncompressed), \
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

    def assertExits(self, message, transfer_list, new_dat):
        with self.assertRaises(SystemExit) as cm:
            self.convert(transfer_list, new_dat, "--raw")
        self.assertIn(message, cm.exception.code)

    def test_version_4(self):
        self.convert(TRANSFER_V4, blocks(0, 5), "--raw")
        self.assertEqual(self.read("system.raw.img"), sparse_image())
        self.assertEqual(self.read("boot.img"), BOOT)
        self.assertEqual(self.sums(), [("system.raw.img", sha(sparse_image())),
                                       ("boot.img", sha(BOOT))])
        self.assertFalse(os.path.exists(os.path.join(self.out, "system.raw.img.gz")))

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


if __name__ == "__main__":
    unittest.main()
