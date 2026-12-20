# Kernel

Branch `kernel` (`kernel/lge/msm8974`, defconfig `lineageos_f300_defconfig`): gyu9907's
lineage-19.1 kernel (LG 3.4) with this port's changes on top.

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
- Memory and process management for Android 16's lmkd and ActivityManager (#28 to #30, #32):
  the android-4.19-q binder driver with the later mainline fixes and the freeze ioctls, and a hint
  for the lowest free descriptor (#51) in place of mainline's bitmap; pressure stall information
  (PSI) with triggers; `pidfd_open` and `pidfd_send_signal` with poll; the
  `/proc/vmstat` and `/proc/zoneinfo` fields lmkd parses under their 4.8 names; `cgroup.freeze` in
  the compat cgroup2 hierarchy for the cached apps freezer. lmkd runs in PSI mode
  ([decision 0002](decisions/0002-lmkd-psi-mode.md)); app compaction is not ported
  ([decision 0003](decisions/0003-no-app-compaction.md)); the freezer stays on
  ([decision 0004](decisions/0004-cached-apps-freezer.md)).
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
- The random pools are seeded from the TrustZone PRNG in the machine's `init_early` hook, before
  the stack protector canary and the first SLUB caches pick their secrets. Before, nothing mixed
  randomness in that early, and the canary was the same on every boot.
- lmkd support on 3.4: the vmstat reclaim counters and the zoneinfo node block; PSI's averaging
  work is queued only once `system_wq` exists (3.4 creates it after the first forks); trigger
  windows are computed without 32-bit overflow.
- Writes past buffers on the kernel stack in LG and vendor drivers: the vibrator strength (a 4-byte
  write into 2 bytes at every boot), the touch and SlimPort debug files, three bcmdhd parsers,
  the camera CPP FIFO.
- msm_vidc: the interrupt work leaves when the codec was released and powered off; it used to turn
  the core on again without firmware.
- `/proc/PID/smaps_rollup`, written for 3.4 after mainline 4.14: Android reads the proportional set
  size of a process there, and from `smaps` (15 or 16 lines for each of up to 4600 mappings) without
  it. `Pss` is a little higher than the sum of `smaps`, which rounds every mapping down. Reading
  `smaps` also changes the process: it looks up the names of the anonymous mappings in its memory
  and brings those pages in. `smaps_rollup` does not.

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

Also enabled: `PSI`, `CGROUP_FREEZER`, `CPUSETS` (mounted with `cpuset_v2_mode`; a cpuset gets its
cpus back when mpdecision brings a core online again), `SLAB_FREELIST_HARDENED`,
`SLAB_FREELIST_RANDOM`, `LIST_HARDENED`, `ARM_HARDENED_USERCOPY`.

`ARM_HARDENED_USERCOPY` (own code, after the upstream `HARDENED_USERCOPY`) checks the kernel buffer
of `copy_from_user()` and `copy_to_user()`: stack, kernel text, SLUB object, compound page, highmem
mapping and vmalloc area. A bad copy copies nothing and the log names the caller. It costs
2.9% on warm app starts under memory pressure; cold starts do not differ (16 boots).

`LIST_HARDENED` is a small form of the upstream option: `list_add()` and `list_del()` compare the
two neighbours inline, warn when they do not match and leave the list as it is. `list_replace()`,
`list_splice()` and unlinking a timer are not checked. Together with `SLAB_FREELIST_RANDOM` it makes
no measurable difference to app starts under memory pressure (12 boots).

Kept off on purpose: `MODULES` (and with it `KPROBES`: no kprobe or tracepoint BPF programs; only
optional platform programs such as `time_in_state` and `gpu_mem` need them),
`ANDROID_LOW_MEMORY_KILLER` (lmkd kills instead), `NETFILTER_XT_MATCH_OWNER` (`xt_qtaguid` provides
the owner match).

The stack protector stays at `-fstack-protector`. `-fstack-protector-strong` made app cold starts
under memory pressure 3.4% slower (16 boots). It is still useful for a test build: it found the
vibrator driver's write.

## Limits

- No dm-verity target: updated APEXes on /data cannot be mounted ([porting.md](porting.md), APEX).
- The compat cgroup2 hierarchy has no controllers. Each group below the root has `cgroup.events` and
  `cgroup.freeze`; the root has neither (as in cgroup2). Android removes the `pid_*` group of a
  process when it exits and keeps the `uid_*` group above it.
- No `process_mrelease` (lmkd: "Process reaping is not supported"). A killed app is gone after 35 ms
  (median), so there is little to gain.
- No workingset refault counters, so lmkd's thrashing detection never triggers. A backport made cold
  app starts under memory pressure 11% faster, but tripled swapping and the kills and made warm
  starts 3.4% slower (16 boots), so it was dropped.
- No ARM vDSO: one read of the counter takes 313 ns on this SoC, so `clock_gettime()` would only go
  from 496 to 323 ns.
- No fault-around (mapping the cached neighbours of a faulting page): 4 pages remove a quarter of
  the page faults, but mapping a page costs 1.2 us and a fault 3 us, and neither the app starts nor
  the CPU time changed measurably (20 rounds). Flushing the instruction cache once per page instead
  of at every mapping made no measurable difference either.
- A futex wake always takes its bucket lock: only 5 to 12% of the wakes find an empty bucket, and
  skipping the lock for them would save 20 ms in 334 s of app starts.
- No `statx` (HWUI logs it for font verity checks; harmless) and no fscrypt.
