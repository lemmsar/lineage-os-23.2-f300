#!/usr/bin/env python3
"""Turns a lineage-23.2-…-UNOFFICIAL-f300.zip into the flash images ./f300 flash writes with dd.

  scripts/zip2img.py <zip> <output directory> [--raw]

TWRP 3.7.0 on its own kernel cannot run the Android 16 updater (see docs/flashing.md); ./f300 flash
writes these images instead, from stock TWRP 3.7.0 or from the image of scripts/twrp-image.py.
This script does what the updater's block_image_update does:

  1. system.new.dat.br -> system.new.dat (brotli; the python brotli module or the brotli tool);
  2. the "new" ranges of system.transfer.list, in order, become the raw ext4 image;
  3. the image is padded with zeros to SYSTEM_BLOCKS x 4096 bytes (build.env: the whole system
     partition), so its sha256 can be compared with the partition after dd.

Output: boot.img, system.raw.img.gz (system.raw.img with --raw), SHA256SUMS, which lists the
padded raw image, boot.img and, without --raw, the gzip file, and zip.sha256, the checksum of the
zip they were made from (./f300 flash makes the images again when the zip is another one).

A zip for another device, a boot.img that is not whole or a transfer list that does not write what
its header says is refused.
"""
from __future__ import annotations

import contextlib, gzip, hashlib, os, re, runpy, shutil, subprocess, sys, threading, zipfile
from collections.abc import Iterator
from types import ModuleType

BLOCK_BYTES = 4096
BOOT_PARTITION_BYTES = 16 * 1024 * 1024
DEVICE = "f300"
METADATA = "META-INF/com/android/metadata"
TOP = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))


def read_system_blocks() -> int:
    with open(os.path.join(TOP, "build.env")) as f:
        m = re.search(r"^SYSTEM_BLOCKS=(\d+)", f.read(), re.M)
    return int(m.group(1))


def parse_ranges(text: str) -> list[tuple[int, int]]:
    if not re.fullmatch(r"\d+(,\d+)*", text):
        sys.exit(f"bad range set: {text} (not comma-separated block numbers)")
    v = [int(x) for x in text.split(",")]
    if v[0] != len(v) - 1 or v[0] % 2:
        sys.exit(f"bad range set: {text} (the count does not match the numbers)")
    pairs = list(zip(v[1::2], v[2::2]))
    if any(b <= a for a, b in pairs):
        sys.exit(f"bad range set: {text} (a range ends at or before its start)")
    return pairs


def find_brotli() -> tuple[ModuleType | None, str | None]:
    """The brotli module or else the path of the brotli tool."""
    try:
        import brotli
        return brotli, None
    except ImportError:
        pass
    tool = shutil.which("brotli")
    if not tool:
        sys.exit("needs the python brotli module or the brotli tool (apt install brotli, brew install brotli)")
    return None, tool


def decompress_brotli(z: zipfile.ZipFile, name: str) -> Iterator[bytes]:
    """Yields the decompressed system.new.dat in chunks."""
    brotli, tool = find_brotli()
    src = z.open(name)
    if brotli:
        d = brotli.Decompressor()
        while True:
            chunk = src.read(1 << 20)
            if not chunk:
                break
            out = d.process(chunk)
            if out:
                yield out
        if not d.is_finished():
            sys.exit(f"{name}: the brotli stream ends too early")
        return
    p = subprocess.Popen([tool, "-d", "-c"], stdin=subprocess.PIPE, stdout=subprocess.PIPE)
    errors = []

    def feed() -> None:
        try:
            shutil.copyfileobj(src, p.stdin, 1 << 20)
        except BrokenPipeError:
            pass  # brotli stopped reading; its exit status tells why
        except Exception as e:  # a damaged zip
            errors.append(e)
        # Without this, brotli would wait for more input forever.
        with contextlib.suppress(BrokenPipeError):
            p.stdin.close()

    t = threading.Thread(target=feed)
    t.start()
    done = False
    try:
        while chunk := p.stdout.read(1 << 20):
            yield chunk
        done = True
    finally:
        if not done:  # the caller gave up
            p.kill()
        t.join()
        status = p.wait()
        p.stdout.close()
    if errors:
        sys.exit(f"{name}: {errors[0]}")
    if status:
        sys.exit("brotli failed")


class Reader:
    """File-like read(n) over a generator of chunks; returns fewer bytes only at the end."""

    def __init__(self, gen: Iterator[bytes]) -> None:
        self.gen, self.buf = gen, bytearray()

    def read(self, n: int) -> bytes:
        while len(self.buf) < n:
            try:
                self.buf += next(self.gen)
            except StopIteration:
                break
        out = bytes(self.buf[:n])
        del self.buf[:n]  # O(1) for a bytearray
        return out


def hash_file(path: str) -> str:
    h = hashlib.sha256()
    with open(path, "rb") as f:
        for chunk in iter(lambda: f.read(1 << 22), b""):
            h.update(chunk)
    return h.hexdigest()


def check_device(z: zipfile.ZipFile, zpath: str) -> None:
    try:
        metadata = z.read(METADATA).decode()
    except KeyError:
        sys.exit(f"{zpath}: no {METADATA} (not an OTA package?)")
    m = re.search(r"^pre-device=(.*)$", metadata, re.M)
    if not m or DEVICE not in re.split(r"[,|]", m.group(1).strip()):
        sys.exit(f"{zpath}: not for the {DEVICE} (pre-device={m.group(1) if m else ''})")


def check_boot(boot: bytes) -> None:
    unpack = runpy.run_path(os.path.join(TOP, "scripts", "twrp-image.py"))["unpack"]
    sections = unpack(boot, "boot.img")
    if not (sections["kernel"] and sections["ramdisk"]):
        sys.exit("boot.img: no kernel or no ramdisk")
    if len(boot) > BOOT_PARTITION_BYTES:
        sys.exit("boot.img: larger than the 16 MiB boot partition")


def main() -> None:
    args = [a for a in sys.argv[1:] if not a.startswith("--")]
    if len(args) != 2:
        sys.exit(__doc__)
    keep_raw = "--raw" in sys.argv
    zpath, out = args
    blocks = read_system_blocks()
    zip_sum = hash_file(zpath)
    z = zipfile.ZipFile(zpath)
    check_device(z, zpath)
    boot = z.read("boot.img")
    check_boot(boot)
    find_brotli()
    os.makedirs(out, exist_ok=True)
    # From here on the folder holds no finished images until the checksums are written again.
    for name in ("SHA256SUMS", "zip.sha256"):
        with contextlib.suppress(FileNotFoundError):
            os.unlink(os.path.join(out, name))
    lines = z.read("system.transfer.list").decode().splitlines()
    version = int(lines[0])
    total = int(lines[1])  # blocks the new and zero commands write
    cmds = lines[4:] if version >= 2 else lines[2:]
    raw = os.path.join(out, "system.raw.img")
    written = zeroed = 0
    with contextlib.closing(decompress_brotli(z, "system.new.dat.br")) as chunks, \
            open(raw, "wb") as img:
        data = Reader(chunks)
        for line in cmds:
            op, _, arg = line.partition(" ")
            if op == "new":
                for a, b in parse_ranges(arg):
                    if b > blocks:
                        sys.exit(f"block {b} is beyond the partition ({blocks} blocks)")
                    img.seek(a * BLOCK_BYTES)
                    for blk in range(a, b, 256):  # 1 MiB at a time
                        n = min(256, b - blk) * BLOCK_BYTES
                        chunk = data.read(n)
                        if len(chunk) != n:
                            sys.exit("system.new.dat is shorter than the transfer list says")
                        img.write(chunk)
                        written += n // BLOCK_BYTES
            elif op == "zero":  # the padded image is zero wherever nothing is written
                zeroed += sum(b - a for a, b in parse_ranges(arg))
            elif op != "erase":
                sys.exit(f"unsupported transfer list command '{op}' (only full OTA packages are supported)")
        if data.read(1):
            sys.exit("system.new.dat is longer than the transfer list says")
        if not written or written + zeroed != total:
            sys.exit(f"the transfer list writes {written} and zeroes {zeroed} blocks, "
                     f"its header says {total}")
        img.truncate(blocks * BLOCK_BYTES)
    print(f"system.raw.img: {written} blocks written, padded to {blocks} blocks ({blocks * BLOCK_BYTES} bytes)")
    sums = {"system.raw.img": hash_file(raw)}
    with open(os.path.join(out, "boot.img"), "wb") as f:
        f.write(boot)
    sums["boot.img"] = hashlib.sha256(boot).hexdigest()
    if not keep_raw:
        gz = raw + ".gz"
        with open(raw, "rb") as src, gzip.open(gz, "wb", compresslevel=1) as dst:
            shutil.copyfileobj(src, dst, 1 << 22)
        os.unlink(raw)
        sums["system.raw.img.gz"] = hash_file(gz)
    text = "".join(f"{v}  {k}\n" for k, v in sums.items())
    with open(os.path.join(out, "SHA256SUMS"), "w") as f:
        f.write(text)
    with open(os.path.join(out, "zip.sha256"), "w") as f:
        f.write(f"{zip_sum}  {os.path.basename(zpath)}\n")
    print(text, end="")


if __name__ == "__main__":
    main()
