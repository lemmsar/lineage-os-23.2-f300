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
import gzip, hashlib, struct, sys

PARTITION = 16 * 1024 * 1024
BUMP_MAGIC = bytes.fromhex("41a9e467744d1d1ba429f2ecea655279")


def read(path):
    data = open(path, "rb").read()
    return gzip.decompress(data) if data[:2] == b"\x1f\x8b" else data


def unpack(data, path):
    """Header fields and sections of a v0 boot image with a QCDT device tree."""
    if data[:8] != b"ANDROID!":
        sys.exit(f"{path}: not an Android boot image")
    ks, ka, rs, ra, ss, sa, ta, ps, dts = struct.unpack("<9I", data[8:44])
    pages = lambda n: (n + ps - 1) // ps * ps
    k = ps
    r = k + pages(ks)
    d = r + pages(rs) + pages(ss)
    return dict(kernel=data[k:k + ks], kernel_addr=ka, ramdisk=data[r:r + rs], ramdisk_addr=ra,
                tags_addr=ta, page_size=ps, dt=data[d:d + dts],
                cmdline=data[64:576].split(b"\0")[0])


def pad(data, page_size):
    return data + b"\0" * (-len(data) % page_size)


def main(boot_path, twrp_path, out_path):
    boot = unpack(read(boot_path), boot_path)
    twrp = unpack(read(twrp_path), twrp_path)
    kernel, ramdisk, dt, ps = boot["kernel"], twrp["ramdisk"], boot["dt"], boot["page_size"]
    sha = hashlib.sha1()
    for part in (kernel, ramdisk, b"", dt):
        sha.update(part)
        sha.update(struct.pack("<I", len(part)))
    header = struct.pack("<8s10I16s512s32s1024s", b"ANDROID!",
                         len(kernel), boot["kernel_addr"], len(ramdisk), boot["ramdisk_addr"],
                         0, 0, boot["tags_addr"], ps, len(dt), 0,
                         b"", twrp["cmdline"], sha.digest(), b"")
    image = pad(header, ps) + pad(kernel, ps) + pad(ramdisk, ps) + pad(dt, ps) + BUMP_MAGIC
    if len(image) > PARTITION:
        sys.exit(f"image is {len(image)} bytes, larger than the 16 MiB recovery partition")
    open(out_path, "wb").write(image + b"\0" * (PARTITION - len(image)))
    print(f"{hashlib.sha256(open(out_path, 'rb').read()).hexdigest()}  {out_path}")


if __name__ == "__main__":
    if len(sys.argv) != 4:
        sys.exit("usage: scripts/twrp-image.py <boot.img> <twrp-3.7.0-f300-recovery.img[.gz]> <output>")
    main(*sys.argv[1:])
