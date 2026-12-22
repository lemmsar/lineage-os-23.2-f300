# Changelog

## 23.2-20261222 (security patch 2026-12-01)

The F300 changes below on the LineageOS 23.2 tree of 23.2-20261221.

- VoLTE: a call that the network ends without telling the phone now ends on the phone too, 20
  seconds after its audio stopped. Until now the phone stayed in a silent call until it was hung up
  (#65).
- VoLTE: after the other side moved the audio of an outgoing call to a new address, the phone could
  stop hearing it; and one undeliverable audio packet could silence the rest of a call (#65).

## 23.2-20261221 (security patch 2026-12-01)

The F300 changes below on the LineageOS 23.2 tree of 23.2-20261220.

- VoLTE: when the first packet of a registration or its answer gets lost, it is sent again after
  half a second. Until now VoLTE was off for about a minute, and calls went over 3G meanwhile. The
  phone registers again every 50 minutes (#62).
- VoLTE: a registration often goes out twice, as the network answers just after the half second at
  which it is sent again. The second answer could be handled as a new registration and subscribe to
  the registration state a second time (#62).
- VoLTE: incoming calls no longer end after 15 minutes. The phone did not answer the network's session
  timer, so the network released the call at 15 minutes, and the phone stayed in a call that was
  gone (#64).
- Wi-Fi: after one failed start of the hotspot or of Wi-Fi (for example when the driver could not
  load its firmware), Wi-Fi stayed off until a reboot. Now the next start works (#63).

## 23.2-20261220 (security patch 2026-12-01)

The F300 changes below on the LineageOS 23.2 tree of 23.2-20261217.

- VoLTE: when the network refuses a second call, the first call resumes by itself. Until now it
  stayed on hold until Resume was tapped.
- VoLTE: a call request that gets lost on the way to the network is sent again, and a call that gets
  no answer at all ends with an error after 32 seconds instead of staying at "Dialing".
- VoLTE: with two calls, one no longer disturbs the other: a late message about a call that has
  ended, or a registration refresh that was due, could end the other call or silence it (#59).
- VoLTE: the registration comes back by itself after a lost packet. The phone registers again every
  50 minutes; when the first packet of that got lost, or the network went away at that moment, VoLTE
  stayed off until a reboot, and calls went over 3G (#61).
- VoLTE: each of these registrations left a thread behind. There is room for 64, so after about two
  days without a reboot the phone app could have stopped receiving (#61).
- Wi-Fi hotspot: an app can ask for a hotspot on 5 GHz only. The Wi-Fi driver had no command to set
  the hotspot's country, which Android requires for that (#57).
- Camera: after a crash of the camera service the cameras are back after one restart. The service
  was often started before the camera daemon was ready and was then stopped again, up to five times,
  and the cameras stayed away for up to 27 seconds (#57).

## 23.2-20261217 (security patch 2026-12-01)

The F300 changes below on the LineageOS 23.2 tree of 23.2-20261209, and the two LineageOS changes
since then (a root certificate removal).

- Kernel: about 150 security fixes from the linux-3.10.y to 4.19.y stable trees, mainline,
  android-common, Qualcomm and LineageOS kernels, each checked to reach this phone (#11 to #17
  and #19). Among them:
  - Bugs any app can reach: binder (CVE-2019-2215, CVE-2019-2181, CVE-2021-39686, sizes above
    4 GiB), KGSL (CVE-2016-2067: GPU mappings of read-only memory were writable; CVE-2017-11092,
    CVE-2020-3610, CVE-2021-1904, CVE-2021-1905), adsprpc (CVE-2019-2308), epoll
    (CVE-2021-39634), IPv6 socket options (CVE-2016-3841), ping sockets, futexes, POSIX CPU timers
    (CVE-2025-38352), mremap and stack expansion, the ARM signal page (CVE-2021-21781), and seccomp
    running before the ptrace stop (CVE-2019-2054).
  - Apps can no longer read the MAC addresses of the phone and of the neighbours on the network
    (RTM_GETLINK, RTM_GETNEIGH, CVE-2022-20399).
  - Apps can no longer open the DSP RPC device `/dev/adsprpc-smd` (now `0660 system camera`; only
    adsprpcd uses it), so the fastrpc driver bugs left in it are out of their reach (#20).
  - Network input: conntrack helpers no longer parse every connection to their ports (netd's
    tethering rules attach FTP and PPTP explicitly), TCP, netfilter, Wi-Fi SSID length
    (CVE-2019-17133) and the beacon head of a hotspot (CVE-2019-16746).
  - USB: host-side uvc and usb-audio (CVE-2024-53104, CVE-2024-53150, CVE-2024-53197) and the USB
    gadget functions.
- Kernel: process groups of exited apps are removed. Without `cgroup.events`, Android 16 could not
  tell when a group was empty, and the `pid_` directories stayed (81 after two hours).
- Kernel: `SOCK_DESTROY` works, so Android closes the TCP connections of an app when it loses
  network access or a network goes away, instead of leaving them to time out.
- Kernel: strace works. Every traced process crashed after its first system call (r12 came back
  wrong after the syscall stop, and bionic keeps r7 in it).
- Kernel: two requeue-PI futex bugs any app could trigger (CVE-2026-43499): a thread was left
  pointing at a freed lock waiter, or uninitialised stack memory was unlinked from a lock's wait
  list. Also fixed: a page lock that a futex on a packet ring left held, page dirtying in KGSL user
  memory (CVE-2019-10529), and unaligned robust futex lists (#23).
- Kernel: binder is the android-4.19-q driver with the later mainline fixes (#28). Binder calls
  are 15 to 35% faster.
- Kernel: memory pressure is handled by lmkd with pressure stall information (PSI) instead of the
  in-kernel low memory killer, which is off. App cold starts under memory pressure are 16 to 27%
  faster and swap reads drop to about a tenth (#29).
- Kernel: Android's cached apps freezer works: cached apps in the background are frozen. With the
  screen off, background CPU time was about 15% lower on average in tests (#30).
- Kernel: `/proc/pressure` averages decay to 0 again, and `pidfd_send_signal()` refuses `SI_USER`
  siginfo for other processes, as upstream does (#32).
- Kernel: Wi-Fi firmware events are accepted only from the firmware's event channel, five more
  Broadcom Wi-Fi parser fixes, and fixes for USB devices plugged in through OTG (uvcvideo,
  usb-audio, HID, USB core) (#27).
- Kernel: tombstones of native crashes have registers and a backtrace again (TRACEHOOK) (#27).
- Kernel: zram and lz4 updated (zsmalloc compaction; a corrupt zram page now fails the read instead
  of being swapped in half decoded), cpusets work, TCP Small Queues (#27).
- Kernel: ext4 xattr size check, and FUSE replies spliced from a pipe are always copied instead
  of moving pipe pages into the page cache (#35).
- Kernel: the random pools are seeded from the TrustZone PRNG at boot, so the stack protector
  canary is no longer the same on every boot, and SLUB free list pointers are obfuscated (#36).
- Kernel: setting the vibrator strength, which Android does at every boot, no longer writes past a
  variable on the kernel stack. FUSE wakes the server as a synchronous request, which makes a
  repeated listing of shared storage quicker (2000 files: about 0.3 s instead of 0.35 to 0.56 s)
  (#38).
- Kernel: the touch, SlimPort, Wi-Fi and camera CPP drivers no longer write past buffers on the
  kernel stack when they get a longer word or count than expected; normal use did not do that (#39).
- Kernel: the video codec is not turned on again by a late interrupt after its firmware was
  unloaded, which failed about once in 250 unloads, sometimes with an L2 error warning (#40).
- Installing the zip: the install ends with an error, instead of success, when the boot image could
  not be written or does not read back, and when GApps and other add-ons could not be put back
  completely. When they cannot be saved first (no space left in TWRP's /tmp), it stops before
  anything is changed; until now the update went on and left them cut off.
- `./f300 flash`: boot is written only after the system partition reads back right. The command
  checks the copies on the phone first, stops when system is still mounted, when a step of the
  factory reset fails or when the GApps install fails, also if an earlier one had worked, and says
  what is written by then. The images are made again when the zip next to them is another one, or
  when a folder from an older version does not say which zip it came from.
- `./f300 images`: refuses a zip for another device, and no longer makes images without an error
  from a damaged zip, from one with less system data than it lists, or with a broken boot image.
- `./f300 build`: a second build in the same `WORK_DIR` stops with a message instead of killing the
  first one, and builds in other work directories are left alone. An incremental build lists its
  own source revisions in `build-manifest.xml`, not those of the first build.
- Kernel: `copy_from_user()` and `copy_to_user()` check the kernel buffer: a driver bug that copies
  more than its buffer holds now fails the copy, with a log line, instead of reading or overwriting
  kernel memory (#42).
- Kernel: traces for Perfetto and atrace show where a wakeup starts (`sched_waking`), a reader that
  rewinds the trace file no longer gets a stray line, and merged fences keep the signal times of
  their points (#42).
- Kernel: `/proc/PID/smaps_rollup`, which Android reads to add up the memory of a process. Without
  it, every memory report went through thousands of lines per process; `dumpsys meminfo --oom`, the
  same work as the report a debuggable build writes when memory is low, takes 2.3 s of CPU time
  instead of 5.8 s (#49).
- Kernel: objects in kernel memory are handed out in random order, and a list whose neighbours do
  not match is reported and left alone. Both make a memory bug harder to exploit (#49).
- Kernel: binder finds the number for a new reference without passing all references of the process.
  In system_server, which holds up to 1800, that takes about 1 us instead of 93 us, and one app
  start and stop needs about 17 ms less CPU time (#51).
- Charging: the charge limit and the hold for a battery that is too hot or too cold no longer undo
  each other. Before, a phone at its limit could charge on after the battery had cooled down, and a
  hot battery could be charged again when the limit was turned off (#43).
- Camera: apps get an error instead of a success when a camera refuses their output sizes, and can
  try again; the camera is not left busy after a failed open, and the torch state follows the LED
  (#44, #48).
- Camera: taking a photo no longer crashes the camera service when the camera closes. Opening the
  camera again in the seconds after that could fail (#44).
- Radio: a test emergency call is refused instead of being dialled. A second emergency call is
  always sent. Requests that the old RIL cannot do are answered, so the caller no longer waits
  forever, and a failed data connection is handled at once (#44, #48).
- VoLTE: outgoing calls to a mobile phone no longer drop 10 seconds after the answer. In calls
  where the audio format changes at the answer, this phone stopped sending (#52).
- VoLTE: a call that ended before it was shown as connected, or that was on hold while a second one
  was dialled, could hang in telephony, and no call worked until a reboot. Hanging up a held
  incoming call now also ends it for the other side (#52).
- VoLTE: a registration refresh that falls into a call is sent after it. After a call that was ended
  on this phone it was lost, and calls could fail for up to 40 minutes (#52).
- VoLTE: after a held incoming call was ended on this phone, the call audio stayed open and media
  and navigation voice played quietly until a reboot (#53).
- Phone: the HD icon of a call looks the same for outgoing and incoming calls.
- Wi-Fi hotspot: other devices can find it and connect. Android restarts the interface to set the
  hotspot MAC address, and the Wi-Fi driver then loaded the station firmware again, so the hotspot
  sent no beacons (#54).
- Wi-Fi hotspot: 5 GHz. Settings offers 2.4 GHz and 5 GHz under Speed & compatibility. With 5 GHz
  the hotspot runs on a 5 GHz channel, or on 2.4 GHz when none is available (#55).
- Wi-Fi hotspot: the security page no longer offers WPA3-Personal and WPA2/WPA3-Personal. The Wi-Fi
  chip cannot run a hotspot with WPA3, and the hotspot did not start with them.
- VoLTE: codec names are compared without regard to case, a key tone stays in the call where the
  key was pressed, the microphone and the playback recover from an error during a call, and a
  headset is no longer overridden by the built-in microphone (#47).
- Vibration: clicks run at their own strength, not at the one of the vibration before (#44).
- GPS: deleting several kinds of aiding data one after the other deletes all of them (#44).
- USB: with only adb on, the phone shows up once, as `18d1:4ee7` instead of `1004:631f`. Windows may
  ask for a driver again (#44).
- Battery use: the statistics know all 14 CPU steps instead of one, so the estimates per app change
  and the statistics start again after the update; audio and video have their values from the power
  profile (#45, #48).
- Certificates: the root certificate "emSign Root CA - G1" is no longer trusted, as in LineageOS
  since 2026-12-13; the certificate programs are dropping it after an incident at its issuer.
- Performance: the boost for touches and scrolling also starts after long pauses, and ends when the
  system asks for it (#48).

## 23.2-20261210 (security patch 2026-12-01)

Out of band, for Bluetooth: the F300 changes below on the LineageOS 23.2 tree of 23.2-20261209.

- Bluetooth: the stack no longer restarts with "Timed out waiting for" HCI commands, at boot or
  during scans. Two causes, both fixed:
  - The Bluetooth HAL read the UART and called the stack on the same thread. At boot the stack
    answers those calls late (seconds), the reads stopped, the tty held the controller off, and the
    BCM4334 stopped responding until it was powered off (about two of three boots with Bluetooth
    on). The HAL now calls the stack from a thread of its own.
  - The kernel (bluesleep) turns the UART off when it has heard of no write for 10 to 20 s, and it
    hears of writes only from wake asserts, which the HAL sent only after a pause in the traffic. A
    command written while the UART was off waited for the next write. The HAL now asserts wake
    again after 5 s of writes, the HS UART driver starts a write held while its clock was off when
    the clock comes back, and bluesleep asserts wake for a write after its TX timer expired.
- /data and /cache mount without `journal_async_commit`. With data=ordered, the mode they mount in,
  it may expose stale data in files after a crash or a forced reboot; ext4 refuses the combination
  since 2014, kernel 3.4 does not. The f2fs entries for both are gone: the f2fs of kernel 3.4 does
  not check the features the Android 16 `make_f2fs` sets and would misread such a partition.

## 23.2-20261209 (security patch 2026-12-01)

LineageOS 23.2 with the December 2026 Android security bulletin, and the F300 changes below.

- Power HAL: touch, scroll and app launch boosts work. On msm8974 the vendor perf client (the mpctl
  socket of mpdecision) has no `perf_hint()`, so every boost failed; they are now `perf_lock_acq()`
  resource lists: two cores at 1.1 GHz or more while interacting, four cores at the top frequency
  during a launch. Settings scrolling went from about 7% to 2% janky frames and Naver Map starts in
  about 1.4 s instead of 2.2 s.
- Kernel: the top-down mmap search no longer returns addresses below `mmap_min_addr`. Once a 32-bit
  app filled the space under `mmap_base`, it got `EACCES` (an SELinux `mmap_zero` denial) instead
  of the free space above `mmap_base`; Naver Map aborted within 30 s of starting navigation.
- The eMMC uses the ROW I/O scheduler. The `sys.io.scheduler` property set before was never
  applied, so the kernel default, noop, ran: a cold app start during a 256 MB write took up to 8.8 s
  with noop and takes 2.4 s with ROW.
- Kernel log: the charger, vibrator, XO thermistor, watchdog and HS UART status prints are at debug
  level (about 70 lines a minute while charging).
- netmgrd is stopped with SIGKILL at shutdown. It aborts on SIGTERM, so every reboot left a
  netmgrd tombstone (47 of the 50 kept), which pushed app crash reports out.
- SELinux: the denials our domains logged at every boot are gone. The device tree and the previous
  kernel log in procfs are labeled, the camera and sensors HALs read their properties, the misc
  partition belongs to root:system for misctrl and kcmdlinectrl, and the files TWRP leaves in
  /cache/recovery are relabeled so system_server can remove them. What remains comes from Google
  apps, other apps, storaged (platform policy) and an init.rc write to a queue attribute that is
  read-only on kernel 3.4.
- Camera wrapper: opening a camera no longer leaks the parameter slots, the camera id check no
  longer allows one past the last camera, and an open without a camera name fails.
- VoLTE: `sys.phhims.volte_call` returns to 0 when an IMS reconnect clears a pending hold swap; it
  stayed 1 until the next call.
- Charging control: a charger that loses power while the charge limit holds charging is detected.
  The kernel ignored the PMIC's charger-gone interrupt during the hold, so after a car's engine
  stopped with the cable attached the phone stayed "plugged in", awake on the battery at 400-600 mA
  (about 22 % an hour). Charging also resumes below the limit while plugged in: reading `at_charge`
  reported the charge state, which stays set while paused, so LineageOS skipped the resume and
  charging restarted only after unplugging.
- Device trees: g2-common has its own board and product makefiles (`BoardConfigCommon.mk`,
  `g2.mk`), which f300 includes and inherits; f300 keeps only the F300 values. Files no build used
  are gone. The build output is the same file for file; only `debug.qualcomm.sns.hal`, which
  nothing reads, is no longer set.
- SELinux: the device policy is narrower. The health HAL reads only the labeled battery and charger
  nodes instead of writing all of sysfs; the vendor build.prop values have labels of their own, so
  vendor_init and the Bluetooth HAL no longer set `default_prop`; fastbootd is no longer permissive;
  the TimeKeep app is no longer trusted for MLS; rules for types that label nothing are gone.
  Daemons and HALs no longer read `default_prop`, `system_prop`, `persist_debug_prop`, `radio_prop`
  or `audio_prop`, and audioserver, mediaserver and zygote no longer read `vendor_default_prop` or
  `bluetooth_prop`: none of the properties set in those types appears in their code, and their
  lookups of unset names are not audited. execmod covers only the two camera libraries with text
  relocations; init.g2.rc relabels the stock ROM trees with init's `restorecon` instead of running
  toybox in vendor_init; hwaddrs runs in the bluetooth and wifi groups instead of with
  `CAP_DAC_OVERRIDE` and `CAP_FOWNER`. No rule or label is defined in both device trees.
  `SELINUX_IGNORE_NEVERALLOWS` stays; the comment above it lists the remaining violations, most of
  them from sepolicy-legacy.
- Camera wrapper: the parameter fix-ups are functions over strings with a host test
  (`camera_parameter_fixups_test`); the torch, the vendor call watchdog and the plumbing are
  separate files, and the module exports only `HMI`. `get_camera_info` fails when the vendor
  module does not load, and `start_recording` returns `-EINVAL` for a NULL device.

## 23.2-20261205 (security patch 2026-11-01)

First release: LineageOS 23.2 (Android 16) with the November 2026 Android security bulletin, and the
F300 changes below. Details: [docs/](docs/) and the commit messages.

### Kernel
- eBPF and its ARM JIT, cgroup-bpf, bpffs, the BPF socket, netfilter and tc hooks, from the
  hammerhead 23.2 kernel.
- Kernel version spoof: `4.9.337` for every task, `5.4.300` for the BPF loaders.
- Descriptor table rework, `close_range`, `epoll_pwait2`, `renameat2`, `MADV_WIPEONFORK`, f_fs AIO
  and poll for adbd.
- Fix: `skb_set_peeked` use-after-free that panicked the phone at Wi-Fi connects.
- Fixes in the backports: `close_range` stops at the end of the descriptor table (it never
  returned for `~0U`), the descriptor table copy stays word aligned, seccomp frees the program of a
  filter that fails to attach, rename releases its name snapshot, `epoll_pwait2` waits without
  limit for a NULL timeout, and the f_fs AIO error paths release their locks and no longer race
  with cancellation.
- Umount propagation also takes stacked copies of a mount: after a storage reset (boot completion
  after an early unlock) zygote kept a dead FUSE mount and every app lost the shared storage.
- BPF JIT constant blinding for unprivileged programs (`bpf_jit_harden` starts at 1;
  `HAVE_EBPF_JIT` is defined, so the sysctl exists).
- cgroup-bpf and compat cgroup2 fixes from the HTC One M8 and A11 22.2 kernels.

### Android 16 bring-up
- Non-A/B OTA packaging; TWRP stays the recovery (no applypatch, so nothing writes the LineageOS
  recovery).
- TWRP 3.7.0 with this ROM's kernel (`scripts/twrp-image.py`, `originals` release) installs the
  zip: TWRP's own kernel cannot run the Android 16 updater.
- addon.d also runs in recoveries without /product (TWRP 3.7.0), so GApps stay across zip
  updates.
- Uncompressed APEXes (no dm-verity on kernel 3.4).
- /metadata on a tmpfs for the aconfig flag storage.
- Vendor linker namespace: vendor variants of libstdc++, libsqlite, libnetutils and libpower;
  shims as DT_NEEDED entries of the blobs.
- AIDL vibrator, LiveDisplay and Wi-Fi (lazy) HALs; libbt-vendor, QTI power and health HAL
  through soong config; audio HAL 6.0; configstore disabled.
- VINTF manifest enforced, with a device framework matrix for the HIDL HALs the platform dropped.
- Platform cgroup layout; cpuset and memory as optional v1 controllers.
- `ro.bpf.kver_override` for netd and the BPF loaders.
- Debuggable userdebug with adb from the first boot (keys still required).
- Native code and the dexpreopted framework built for the Krait CPU (`TARGET_CPU_VARIANT := krait`,
  as hammerhead).
- SELinux enforcing: labels and rules for the new services.
- No Vulkan driver, and the stub Vulkan HAL now says so (Vulkan 1.0, `vkCreateInstance` fails):
  apps such as KakaoNavi use OpenGL ES instead of aborting.
- Charging control through the lineage_health soong config.

### Platform
- legacy_support_patches (Ultra-Legacy-Hippeastrum).
- libmeminfo: no abort without the GPU memory map.
- libhidl: no sleep before lookups of undeclared HALs.
- lmkd: ignore `LMK_START_MONITORING` with the in-kernel LMK.
- Telephony: publish the data subscription on single-SIM legacy HALs.
- Audio service: optionally off vndbinder, so the Bluetooth audio provider is found.
- boringssl-compat: only `EVP_Seal*`/`EVP_Open*`.
- Build fixes: Broadcom NFC, health HAL, qcwcn namespaces, sepolicy tests.

### Camera
- HALv1 `CameraClient` restored in cameraserver; `supportsCameraApi` restored.
- camera2 apps use the LEGACY shim; camera1 apps record through YUV frames (no mediaserver crash).
- Fixed video frame rates (15, 24, 30 fps) offered to camera2 apps; Aperture accepts the automatic
  frame rate.

### Telephony and VoLTE
- IRadio 1.4 wrapper for the RIL; PLMN and signal fields of the RIL v10 cell identities; requests
  the RIL does not implement are answered with REQUEST_NOT_SUPPORTED instead of no answer.
- PhhIms as the MMTEL ImsService, on by default; the SIM's VoLTE switch starts and stops it.
- SK Telecom: IPsec registration at the IPsec P-CSCF, re-registration on new security
  associations, answers on the protected client flow, one hour registrations, ISIM identities,
  TTA-VoLTE User-Agent, SMS over CS.
- AMR and AMR-WB in both RFC 4867 payload formats.
- de-REGISTER when VoLTE is turned off; ringing, waiting and active calls ended in telephony when
  IMS drops.
- `vss_volte_state` reports the VoLTE call state to the modem.
- Emergency calls over CS on every carrier.

### GPS
- Legacy GNSS HAL carried in g2-common.
- SUPL 2.0 (MS-based) without TLS, which the modem does not use: `wpde.nate.com:7275` (the stock
  server) for SK Telecom SIMs, `supl.google.com:7276` for every other carrier, from the carrier
  config. The framework GNSS parameters come from the device overlay and gps.conf holds only HAL
  keys; there is no gps_debug.conf, which would override the carrier config.
- GPS week rollover: since 2026-11-01 the modem dates fixes and NMEA sentences 1024 weeks back;
  position timestamps and NMEA dates are corrected against the system clock. No time past the
  modem's GPS week window is injected: mixed with data dated in the window, the true time has
  stopped GPS fixes.

### Audio
- ACDB calibration of the stock F300S20m firmware.
- Media volume in 30 steps; the headphone safety limit scaled to match.

### Input
- Menu key: press opens the recent apps, long press the menu.
- The key above the volume rocker is the assist key, with settable press and long-press actions.
- Setup wizard: no navigation bar page on devices without a navigation bar.

### UI
- Spoqa Han Sans Neo as the system UI font.
- Volume panel on the left.

### Thermal
- The stock F300S throttling steps one degree higher, CPU only, in the device tree.

### Memory
- Legacy lowmemorykiller tuning, VM cache pressure and scheduler granularity, graphics memory,
  one user, 16-bit task snapshots (from the hammerhead 23.2 tree).
- kswapd woken earlier through `extra_free_kbytes`.
- The in-kernel low memory killer logs each kill to the kernel log.
