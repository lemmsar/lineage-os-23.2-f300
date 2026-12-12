# Kernel

The F300 build starts from the pinned `kernel` branch of this repository, based on gyu9907's
lineage-19.1 LG 3.4 kernel. It applies the numbered series in
`patches/kernel/lge/msm8974/` and builds `lineageos_f300_defconfig`. The resulting Git tree
is recorded under `kernel/lge/msm8974` in `manifests/trees.txt`.

Android 16 needs eBPF (netd, the tethering and connectivity BPF programs, traffic accounting),
cgroup-bpf, and a kernel version it accepts. Kernel 3.4 has none of that. The port follows
Ultra-Legacy-Hippeastrum's hammerhead (Nexus 5, also MSM8974 with an LG 3.4 kernel) lineage-23.2
kernel.

## What was ported

- The hammerhead lineage-23.2 series (`0229eed81a9` to its lineage-23.2 head): eBPF and its JIT,
  cgroup-bpf, the BPF socket, netfilter and tc hooks, bpffs, the f_fs AIO and poll backports adbd
  relies on, `renameat2`, `close_range`, `epoll_pwait2`, `MADV_WIPEONFORK`, the kernel version
  spoof, SELinux updates. Each commit is cherry-picked with `-x` and keeps its author; conflict
  resolutions are in the commit messages. Hammerhead-only drivers and optional tuning (such as
  kswapd scaling) are not taken.
- Hammerhead commits from before the series that F300 lacked: `READ_ONCE`/`WRITE_ONCE`, the 3.7
  descriptor-table rework `close_range` needs, `list_first_entry_or_null`.
- Fixes from Oichkatzelesfrettschen's HTC One M8 and A11 lineage-22.2 kernels: cgroup-bpf effective
  arrays, cgroup lifetime references (instead of hammerhead's skipped `cgroup_rmdir`), the compat
  cgroup2 root as hierarchy 0, `HAVE_EFFICIENT_UNALIGNED_ACCESS` (the verifier rejected the clatd
  program without it), the `xt_CT` alias flag the Android 16 iptables use, and others.

## Own changes

- `VM_WIPEONFORK` uses bit `0x20000000`: the series used `0x02000000`, which is `VM_INSERTPAGE` on
  3.4, so every `vm_insert_page()` mapping (camera, ion, kgsl) would have been wiped in forked
  children.
- The ARM eBPF JIT without `CONFIG_MODULES` (JIT images in the module area).
- cgroup references dropped on every attach and query path; renameat2 flags passed to all
  `vfs_rename()` callers; `ep_poll2()` sleeps like `ep_poll()`; warnings of the backported code
  fixed (one was a real bug in `bpf_prog_array_is_empty()`), since the kernel's
  `scripts/gcc-wrapper.py` fails the build on any warning.
- Fixes in the backports: `close_range` stops at the end of the descriptor table, the copied
  descriptor table stays word aligned, seccomp frees the program of a filter that fails to attach,
  rename releases its name snapshot, `epoll_pwait2` waits without limit for a NULL timeout, the
  f_fs AIO error paths release their locks, and f_fs AIO cancel is serialised with the completion
  worker (a use-after-free at USB disconnect).
- Umount propagation also takes stacked copies of a mount (side mounts, which upstream avoids
  since 4.11): otherwise, after a storage reset (boot completion after an early unlock), zygote
  keeps a dead FUSE mount and every app loses the shared storage.
- `net: Fix skb_set_peeked use-after-free bug` (upstream a0a2a6602496, missing from this tree):
  wpa_supplicant reads nl80211 events with `MSG_PEEK`; `skb_set_peeked()` replaced the shared skb
  by a clone and freed it while `__skb_recv_datagram()` kept using it. The double free corrupted
  the 192-byte slab and panicked the phone at Wi-Fi connects.
- bpf: no leak in getsockopt when `optlen` is 0 (upstream backport); the sock, sock_addr and
  getsockopt runners skip sockets without a cgroup.
- Android 16 build: UAPI export lists for `linux/nfc` and `media/`, `xz_wrap` without the BCJ filter
  when the prebuilt xz lacks it.
- The FAT `time_offset` mount option (from mainline): vold mounts FAT cards with it, and without it
  microSD cards do not mount.
- `/proc/config.gz` (`IKCONFIG_PROC`): system_server aborts when it cannot read the kernel
  configuration.
- qpnp-charger: the charge pause behind charging control
  ([charging-control.md](charging-control.md)).
- The top-down `mmap` search stops at `mmap_min_addr` and falls back to the bottom-up search. ARM
  3.4 searched down to address `len`: with the 16 bits of mmap randomization Android sets,
  `mmap_base` lies up to 256 MB under the stack, and once a 32-bit app (ART alone reserves 1 GB)
  filled the space under it, the search returned an address below `mmap_min_addr`. SELinux refuses
  that address (`mmap_zero`, `EACCES`) although the space above `mmap_base` is free.
- bluesleep: a write announced after the TX timer expired, before the controller is asleep, asserts
  BT_WAKE again and restarts the timer. Before, it did nothing: the sleep work turned the UART off
  under the write, and the deassert work could lower BT_WAKE after it. The deassert work now does
  nothing once a write has set BT_EXT_WAKE again.
- msm_serial_hs_lge: a write that arrives while the UART clock is off or being turned off is
  started when the clock comes back on (or the turn-off is cancelled). Before, it waited in the
  buffer for the next write, and the Bluetooth stack timed out waiting for the reply.

## Configuration

Enabled: `CGROUP_BPF`, `BPF_SYSCALL`, `BPF_JIT`, `NET_CLS_BPF`, `NET_ACT_BPF`,
`NETFILTER_XT_MATCH_BPF`, `NETFILTER_XT_TARGET_CONNSECMARK`, `IP_NF_SECURITY`, `IP_NF_TARGET_TTL`,
16 loop devices, and the version spoof:

| Who | Sees |
|---|---|
| every task (`uname`) | `4.9.337-3.4.113-…` |
| the BPF loaders | `5.4.300`, aarch64 |
| `/proc/version` | the real 3.4 version |

`CONFIG_ANDROID_TREBLE_BYPASS_KERNEL_VERSION_CHECKS` is off (as on hammerhead): with it, netd sees
the real version and aborts ("kernel version < 4.9.0 is unsupported"). The device also sets
`ro.bpf.kver_override=5.4.300`.

NetBpfLoad turns the JIT on. The kernel starts with `net.core.bpf_jit_harden=1`, so the JIT blinds
the constants of unprivileged programs (app socket filters, seccomp). The default has to be in the
kernel: only the BPF loader may write `net.core.bpf_jit_*` (neverallow in system/sepolicy), and it
sets only `bpf_jit_enable` and `bpf_jit_kallsyms`. The sysctl and the blinding need
`HAVE_EBPF_JIT`, which `net/Kconfig` defines and arch/arm selects.

Kept off on purpose: `MODULES` (and with it `KPROBES`: no kprobe or tracepoint BPF programs; only
optional platform programs such as `time_in_state` and `gpu_mem` need them), `CPUSETS` (mpdecision
hotplug pinning), `NETFILTER_XT_MATCH_OWNER` (`xt_qtaguid` provides the owner match).

## File cache, time queries and zRAM

File reclaim records recent evictions of regular-file pages. The shadow cache uses up to one
page per 512 RAM pages, allocated on demand and reclaimable under pressure. The counters
`workingset_refault` and `workingset_activate` in /proc/vmstat report cache returns and
promotions. Android lmkd reads the refault and reclaim counters alongside memory PSI.

The ARMv7 vDSO exposes `__vdso_clock_gettime` and `__vdso_gettimeofday`. On F300 it reads
the same CP15 physical counter as the timekeeper. Other clocks fall back to a system call.

zRAM's `same_pages` sysfs attribute counts pages filled with a single repeated word, including
zero. The older `zero_pages` attribute counts just zero-filled pages.

## Android memory management

The F300 defconfig enables PSI and turns off the vendor low-memory killer. Android lmkd
registers triggers on `/proc/pressure/memory`. The kernel provides pidfd open, poll and
signal delivery, plus `process_mrelease()` for private mappings of dying processes. The
ARM backport pins the address space while unmapping, serializes concurrent reapers and
defers the last reference release. It returns `EAGAIN` on mmap lock contention or when
a device has registered MMU notifiers.

The PSI backports from [#32](https://github.com/lemmsar/lineage-os-23.2-f300/pull/32)
sample 64-bit totals under their locks on ARM32 and preserve the previous window's
contribution for trigger windows up to ten seconds. Trigger writes accept the raw
string, a terminating NUL or a newline.

CachedAppOptimizer can request `MADV_COLD` or `MADV_PAGEOUT` through `process_madvise()`.
Remote advice checks filesystem credentials through ptrace and the LSM, requires
`CAP_SYS_NICE`, and restricts reclaim of file pages by write permission or ownership.
`MADV_COLD` moves eligible active pages with one mapping to the inactive LRU.
This operation leaves the data resident and skips multiply mapped pages.
The separate `MADV_PAGEOUT` path attempts to reclaim pages immediately.
The JNI profile cache accepts the combined file and anonymous flags. See the
[upstream memory advice implementation](https://github.com/torvalds/linux/blob/v6.12/mm/madvise.c).

Memfd supports shrink, grow, write, future-write and seal-the-seals operations. Future-write
preserves existing writable mappings and restricts new shared mappings and writes.
The ashmem compatibility ioctls support size, name, protection and pin queries on memfds.
Enabling libcutils' `sys.use_memfd` migration requires testing the stock HALs on the phone.
The opt-in `tools/testing/selftests/vm/f300-memory` target exercises the kernel APIs as
root in an isolated ARMv7 test guest with procfs, `CONFIG_PROC_PAGE_MONITOR`, PSI
and swap. It checks the active flag on an anonymous page before and after
`MADV_COLD`, before running `MADV_PAGEOUT`.

## Trace readback

Seeking in the text `trace` file discards the formatted line pending at the old
position. This keeps an initial read followed by a rewind from duplicating the
first event. Sequential reads still retain partial output.

## ext4, FUSE and SLUB

ext4 validates xattr entry and value bounds and uses the updated directory hash conversion.
FUSE supplies synchronous wakeup hints and copies splice replies into destination pages.
SLUB encodes free pointers with a per-cache random value and the byte-swapped storage
address. Initial hardware entropy and the latency of these paths remain device measurements.
[ext4 bounds](https://github.com/gregkh/linux/commit/9873ed598a2dae5682ce0b8685a1307416d3fc28) ·
[ext4 hashing](https://github.com/torvalds/linux/commit/3ca1d19c1971ac4f25478eafb741e726bf2d5954) ·
[FUSE wakeup](https://github.com/torvalds/linux/commit/4332cf75e4dafbe0981356d1b898d23104acd5db) ·
[FUSE splice](https://github.com/torvalds/linux/commit/80beb226de50b859913a55be0d6bff9046662294) ·
[SLUB address mixing](https://github.com/torvalds/linux/commit/1ad53d9fa3f6168ebcf48a50e08b170432da2257).

## APEX verification

The built-in dm-verity target supports `ignore_zero_blocks` and `restart_on_corruption`.
APEXes in the system image remain uncompressed. Activation and rollback of a signed APEX
from /data still need device testing.

## Limits

- The compat cgroup2 root has no controllers and no `cgroup.events`; empty `uid_*/pid_*` groups
  stay.
- No `statx` (HWUI logs it for font verity checks; harmless) and no fscrypt.
