#!/usr/bin/env python3
"""Makes the TWRP image that installs this ROM's zips: TWRP 3.7.0 for the F300 with the kernel of
this ROM.

  scripts/twrp-image.py <boot.img> <twrp-3.7.0-f300-recovery.img[.gz]> <output>

TWRP 3.7.0 runs on its own LG 3.4 kernel, which has no MADV_WIPEONFORK, so the Android 16 updater
aborts before it writes anything (see docs/flashing.md). This ROM's kernel has the backport. The
output keeps TWRP's ramdisk and command line and takes the kernel, the QCDT device tree and the
load addresses of the boot.img. It ends with the bump magic the LG bootloader accepts and is padded
with zeros to the 16 MiB recovery partition, so its sha256 can be compared with the partition.
"""
from __future__ import annotations

import gzip, hashlib, os, struct, sys, zlib

PARTITION_BYTES = 16 * 1024 * 1024
BUMP_MAGIC = bytes.fromhex("41a9e467744d1d1ba429f2ecea655279")
# v0 boot image header with the QCDT size field: magic; kernel, ramdisk and second stage size and
# address, tags address, page size, device tree size, unused; name, cmdline, id, extra cmdline.
HEADER = "<8s10I16s512s32s1024s"
GZIP_ERRORS = (OSError, EOFError, zlib.error)


def read(path: str) -> bytes:
    with open(path, "rb") as f:
        data = f.read()
    if data[:2] != b"\x1f\x8b":
        return data
    try:
        return gzip.decompress(data)
    except GZIP_ERRORS as e:
        sys.exit(f"{path}: broken gzip file ({e})")


def unpack(data: bytes, path: str) -> dict[str, bytes | int]:
    """Header fields and sections of a v0 boot image with a QCDT device tree."""
    if data[:8] != b"ANDROID!":
        sys.exit(f"{path}: not an Android boot image")
    if len(data) < struct.calcsize(HEADER):
        sys.exit(f"{path}: truncated (shorter than a boot image header)")
    (kernel_size, kernel_addr, ramdisk_size, ramdisk_addr, second_size, _second_addr, tags_addr,
     page_size, dt_size) = struct.unpack("<9I", data[8:44])
    if page_size not in (2048, 4096):
        sys.exit(f"{path}: unexpected page size {page_size}")
    aligned = lambda n: (n + page_size - 1) // page_size * page_size
    kernel_at = page_size
    ramdisk_at = kernel_at + aligned(kernel_size)
    dt_at = ramdisk_at + aligned(ramdisk_size) + aligned(second_size)
    if second_size:
        sys.exit(f"{path}: has a second stage, which this script does not carry")
    if dt_at + dt_size > len(data):
        sys.exit(f"{path}: truncated (its sections end past the file)")
    dt = data[dt_at:dt_at + dt_size]
    if dt[:4] != b"QCDT":
        sys.exit(f"{path}: no QCDT device tree (not a boot image of this ROM?)")
    return dict(kernel=data[kernel_at:kernel_at + kernel_size], kernel_addr=kernel_addr,
                ramdisk=data[ramdisk_at:ramdisk_at + ramdisk_size], ramdisk_addr=ramdisk_addr,
                tags_addr=tags_addr, page_size=page_size, dt=dt,
                cmdline=data[64:576].split(b"\0")[0])


def is_twrp(ramdisk: bytes) -> bool:
    try:
        return b"twres/" in gzip.decompress(ramdisk)
    except GZIP_ERRORS:
        return False


def pad(data: bytes, page_size: int) -> bytes:
    return data + b"\0" * (-len(data) % page_size)


def main(boot_path: str, twrp_path: str, out_path: str) -> None:
    boot = unpack(read(boot_path), boot_path)
    twrp = unpack(read(twrp_path), twrp_path)
    if is_twrp(boot["ramdisk"]):
        sys.exit(f"{boot_path}: a TWRP image, not a boot.img of this ROM")
    if not is_twrp(twrp["ramdisk"]):
        sys.exit(f"{twrp_path}: no TWRP ramdisk (arguments swapped?)")
    kernel, ramdisk, dt = boot["kernel"], twrp["ramdisk"], boot["dt"]
    page_size = boot["page_size"]
    # The header id as mkbootimg computes it: SHA-1 over each section and its length, including
    # the empty second stage.
    sha = hashlib.sha1()
    for part in (kernel, ramdisk, b"", dt):
        sha.update(part)
        sha.update(struct.pack("<I", len(part)))
    header = struct.pack(HEADER, b"ANDROID!",
                         len(kernel), boot["kernel_addr"], len(ramdisk), boot["ramdisk_addr"],
                         0, 0, boot["tags_addr"], page_size, len(dt), 0,
                         b"", twrp["cmdline"], sha.digest(), b"")
    image = (pad(header, page_size) + pad(kernel, page_size) + pad(ramdisk, page_size)
             + pad(dt, page_size) + BUMP_MAGIC)
    if len(image) > PARTITION_BYTES:
        sys.exit(f"image is {len(image)} bytes, larger than the 16 MiB recovery partition")
    image += b"\0" * (PARTITION_BYTES - len(image))
    with open(out_path + ".tmp", "wb") as f:
        f.write(image)
    os.replace(out_path + ".tmp", out_path)
    print(f"{hashlib.sha256(image).hexdigest()}  {out_path}")


if __name__ == "__main__":
    if len(sys.argv) != 4:
        sys.exit("usage: scripts/twrp-image.py <boot.img> <twrp-3.7.0-f300-recovery.img[.gz]> <output>")
    main(*sys.argv[1:])
