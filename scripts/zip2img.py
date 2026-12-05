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

Output: boot.img, system.raw.img.gz (system.raw.img with --raw) and SHA256SUMS, which lists the
padded raw image, boot.img and, without --raw, the gzip file.
"""
from __future__ import annotations

import gzip, hashlib, os, re, shutil, subprocess, sys, zipfile
from collections.abc import Iterator

BLOCK_BYTES = 4096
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


def decompress_brotli(z: zipfile.ZipFile, name: str) -> Iterator[bytes]:
    """Yields the decompressed system.new.dat in chunks."""
    src = z.open(name)
    try:
        import brotli
        d = brotli.Decompressor()
        while True:
            chunk = src.read(1 << 20)
            if not chunk:
                break
            out = d.process(chunk)
            if out:
                yield out
        return
    except ImportError:
        pass
    tool = shutil.which("brotli")
    if not tool:
        sys.exit("needs the python brotli module or the brotli tool (apt install brotli, brew install brotli)")
    p = subprocess.Popen([tool, "-d", "-c"], stdin=subprocess.PIPE, stdout=subprocess.PIPE)
    import threading

    def feed():
        shutil.copyfileobj(src, p.stdin, 1 << 20)
        p.stdin.close()

    t = threading.Thread(target=feed)
    t.start()
    while True:
        chunk = p.stdout.read(1 << 20)
        if not chunk:
            break
        yield chunk
    t.join()
    if p.wait():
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


def main() -> None:
    args = [a for a in sys.argv[1:] if not a.startswith("--")]
    if len(args) != 2:
        sys.exit(__doc__)
    keep_raw = "--raw" in sys.argv
    zpath, out = args
    os.makedirs(out, exist_ok=True)
    blocks = read_system_blocks()
    z = zipfile.ZipFile(zpath)
    lines = z.read("system.transfer.list").decode().splitlines()
    version = int(lines[0])
    cmds = lines[4:] if version >= 2 else lines[2:]
    raw = os.path.join(out, "system.raw.img")
    data = Reader(decompress_brotli(z, "system.new.dat.br"))
    written = 0
    with open(raw, "wb") as img:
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
            elif op in ("erase", "zero"):
                pass  # the padded image is zero wherever nothing is written
            else:
                sys.exit(f"unsupported transfer list command '{op}' (only full OTA packages are supported)")
        if data.read(1):
            sys.exit("system.new.dat is longer than the transfer list says")
        img.truncate(blocks * BLOCK_BYTES)
    print(f"system.raw.img: {written} blocks written, padded to {blocks} blocks ({blocks * BLOCK_BYTES} bytes)")
    sums = {"system.raw.img": hash_file(raw)}
    with z.open("boot.img") as src, open(os.path.join(out, "boot.img"), "wb") as dst:
        shutil.copyfileobj(src, dst)
    sums["boot.img"] = hash_file(os.path.join(out, "boot.img"))
    if not keep_raw:
        gz = raw + ".gz"
        with open(raw, "rb") as src, gzip.open(gz, "wb", compresslevel=1) as dst:
            shutil.copyfileobj(src, dst, 1 << 22)
        os.unlink(raw)
        sums["system.raw.img.gz"] = hash_file(gz)
    text = "".join(f"{v}  {k}\n" for k, v in sums.items())
    with open(os.path.join(out, "SHA256SUMS"), "w") as f:
        f.write(text)
    print(text, end="")


if __name__ == "__main__":
    main()
