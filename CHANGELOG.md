# Changelog

One section per release, newest first, with what changed since the release before it. A pre-release
that another one replaced before it became the latest release has no section of its own: its changes
are in the section of the release that followed it. Numbers in parentheses are pull requests.

## 23.2-20261222 (security patch 2026-12-01)

On the LineageOS 23.2 tree of 23.2-20261217. Includes the pre-releases 23.2-20261220 and
23.2-20261221.

### Calls and VoLTE
- Incoming calls no longer end after 15 minutes. The phone did not answer the network's session
  timer, so the network released the call, and the phone stayed in a call that was gone (#64).
- A call that the network ends without telling the phone now ends on the phone too, 20 seconds after
  its audio stopped. Until now the phone stayed in a silent call until it was hung up (#65).
- After the other side moved the audio of an outgoing call to a new address, the phone could stop
  hearing it, and one undeliverable audio packet could silence the rest of a call (#65).
- When the network refuses a second call, the first one resumes by itself instead of staying on hold
  until Resume is tapped. With two calls, a late message about a call that has ended, or a
  registration refresh that was due, no longer ends or silences the other call (#59).
- A call request that gets lost on the way to the network is sent again, and a call that gets no
  answer at all ends with an error after 32 seconds instead of staying at "Dialing" (#59).
- VoLTE comes back by itself after a lost packet. The phone registers again every 50 minutes; when
  the first packet of that got lost, or the network went away at that moment, VoLTE stayed off until
  a reboot, and calls went over 3G. The packet is now sent again after half a second (#61, #62).
- A registration no longer leaves a thread behind. There is room for 64, so after about two days
  without a reboot the phone app could have stopped receiving (#61).

### Wi-Fi
- After one failed start of the hotspot or of Wi-Fi, for example when the driver could not load its
  firmware, the next start works. Until now Wi-Fi stayed off until a reboot (#63).
- An app can ask for a hotspot on 5 GHz only. The Wi-Fi driver had no command to set the hotspot's
  country, which Android requires for that (#57).

### Camera
- After a crash of the camera service the cameras are back after one restart. The service was often
  started before the camera daemon was ready and then stopped again, up to five times, and the
  cameras stayed away for up to 27 seconds (#57).

## 23.2-20261217 (security patch 2026-12-01)

On the LineageOS 23.2 tree of 23.2-20261209, plus the removal of a root certificate. Includes the
pre-release 23.2-20261210.

### Calls and VoLTE
- Outgoing calls to a mobile phone no longer drop 10 seconds after the answer. When the audio format
  changed at the answer, this phone stopped sending (#52).
- Calls no longer hang so that no call works until a reboot. This happened to a call that ended
  before it was shown as connected, and to one on hold while a second one was dialled (#52).
- Hanging up a held incoming call also ends it for the other side (#52), and no longer leaves the
  call audio open, which kept media and navigation voice quiet until a reboot (#53).
- A registration refresh that falls into a call is sent after it. After a call that was ended on this
  phone it was lost, and calls could fail for up to 40 minutes (#52).
- The microphone and the playback recover from an error during a call, a headset is no longer
  overridden by the built-in microphone, a key tone stays in the call where the key was pressed, and
  codec names are compared without regard to case (#47).
- A test emergency call is refused instead of being dialled, and a second emergency call is always
  sent. Requests that the old RIL cannot do are answered, so the caller no longer waits forever, and
  a failed data connection is handled at once (#44, #48).
- The HD icon of a call looks the same for outgoing and incoming calls (#56).

### Wi-Fi hotspot
- Other devices can find the hotspot and connect. When Android set its MAC address, the Wi-Fi driver
  loaded the station firmware again, and the hotspot sent no beacons (#54).
- 5 GHz: Settings offers 2.4 GHz and 5 GHz under Speed & compatibility. With 5 GHz the hotspot runs
  on a 5 GHz channel, or on 2.4 GHz when none is available (#55).
- The security page no longer offers WPA3-Personal and WPA2/WPA3-Personal, which the Wi-Fi chip
  cannot use for a hotspot (#56).

### Bluetooth
- The stack no longer restarts with "Timed out waiting for" HCI commands, during scans or at boot
  (about two of three boots with Bluetooth on). The HAL read the UART and called the stack on the
  same thread, and the kernel could turn the UART off while a command was written (#10).

### Camera
- Taking a photo no longer crashes the camera service when the camera closes. Opening the camera
  again in the seconds after that could fail (#44).
- Apps get an error instead of a success when a camera refuses their output sizes, and can try again.
  The camera is not left busy after a failed open, and the torch state follows the LED (#44, #48).

### Battery and charging
- The charge limit and the hold for a battery that is too hot or too cold no longer undo each other.
  A phone at its limit could charge on after the battery had cooled down, and a hot battery could be
  charged again when the limit was turned off (#43).
- The battery statistics know all 14 CPU steps instead of one, and audio and video have the values of
  the power profile, so the estimates per app change. The statistics start again after the update
  (#45, #48).

### Speed and memory
- Binder is the android-4.19-q driver with the later mainline fixes: calls are 15 to 35% faster
  (#28). A new reference gets its number in about 1 us instead of 93 us in system_server, which saves
  about 17 ms of CPU time per app start and stop (#51).
- lmkd handles memory pressure with pressure stall information (PSI) instead of the in-kernel low
  memory killer. Under memory pressure, app cold starts are 16 to 27% faster and swap reads drop to
  about a tenth (#29).
- Cached apps in the background are frozen. With the screen off, background CPU time was about 15%
  lower on average in tests (#30).
- `/proc/PID/smaps_rollup`, which Android reads to add up the memory of a process: `dumpsys meminfo
  --oom` takes 2.3 s of CPU time instead of 5.8 s (#49).
- A repeated listing of shared storage is quicker (2000 files: about 0.3 s instead of 0.35 to 0.56 s)
  (#38).
- The boost for touches and scrolling also starts after long pauses, and ends when the system asks
  for it (#48).
- zram and lz4 updated: zsmalloc compaction, and a corrupt page fails the read instead of being
  swapped in half decoded. Cpusets work, and TCP Small Queues are in (#27).
- Android closes the TCP connections of an app that loses network access, or of a network that goes
  away, instead of leaving them to time out (`SOCK_DESTROY`), and the process groups of exited apps
  are removed (`cgroup.events`) (#16).

### Security
- Kernel: about 150 fixes from the linux-3.10.y to 4.19.y stable trees, mainline, android-common,
  Qualcomm and LineageOS kernels, each checked to reach this phone (#11 to #17 and #19):
  - Bugs any app can reach: binder (CVE-2019-2215, CVE-2019-2181, CVE-2021-39686, sizes above
    4 GiB), KGSL (CVE-2016-2067: GPU mappings of read-only memory were writable; CVE-2017-11092,
    CVE-2020-3610, CVE-2021-1904, CVE-2021-1905), adsprpc (CVE-2019-2308), epoll (CVE-2021-39634),
    IPv6 socket options (CVE-2016-3841), ping sockets, futexes, POSIX CPU timers (CVE-2025-38352),
    mremap and stack expansion, the ARM signal page (CVE-2021-21781), and seccomp running before the
    ptrace stop (CVE-2019-2054).
  - Apps can no longer read the MAC addresses of the phone and of its network neighbours
    (CVE-2022-20399).
  - Network input: conntrack helpers no longer parse every connection to their ports, TCP, netfilter,
    the Wi-Fi SSID length (CVE-2019-17133) and the beacon head of a hotspot (CVE-2019-16746).
  - USB: host-side uvc and usb-audio (CVE-2024-53104, CVE-2024-53150, CVE-2024-53197) and the gadget
    functions.
- Kernel: two requeue-PI futex bugs any app could trigger (CVE-2026-43499), a page lock that a futex
  on a packet ring left held, page dirtying in KGSL user memory (CVE-2019-10529), and unaligned
  robust futex lists (#23).
- Kernel: Wi-Fi firmware events are accepted only from the firmware's event channel, five more
  Broadcom Wi-Fi parser fixes, and fixes for USB devices plugged in through OTG (#27).
- Kernel: an ext4 xattr size check, and FUSE replies spliced from a pipe are always copied (#35).
- Kernel: the vibrator, touch, SlimPort, Wi-Fi and camera CPP drivers no longer write past variables
  and buffers on the kernel stack (#38, #39).
- Kernel hardening: `copy_from_user()` and `copy_to_user()` check the kernel buffer (#42). Objects
  are handed out in random order, free list pointers are obfuscated, and a list whose neighbours do
  not match is left alone (#36, #49). The random pools are seeded from the TrustZone PRNG at boot, so
  the stack protector canary is no longer the same on every boot (#36).
- Apps can no longer open the DSP RPC device `/dev/adsprpc-smd` (#20).
- The root certificate "emSign Root CA - G1" is no longer trusted, as in LineageOS since 2026-12-13
  (#50).

### Other fixes
- /data and /cache mount without `journal_async_commit`, which may expose stale data in files after a
  crash or a forced reboot in the journal mode they use (#10).
- The video codec is not turned on again by a late interrupt after its firmware was unloaded, which
  failed about once in 250 unloads (#40).
- Vibration: clicks run at their own strength, not at the one of the vibration before (#44).
- GPS: deleting several kinds of aiding data one after the other deletes all of them (#44).
- USB: with only adb on, the phone shows up once, as `18d1:4ee7` instead of `1004:631f`. Windows may
  ask for a driver again (#44).
- Debugging: strace works (#19), tombstones of native crashes have registers and a backtrace again
  (#27), and traces for Perfetto and atrace show where a wakeup starts (#42).

### Installing and building
- The zip: the install ends with an error, instead of success, when the boot image could not be
  written or does not read back, and when GApps and other add-ons could not be put back completely.
  When they cannot be saved first (no space left in TWRP's /tmp), it stops before anything is
  changed.
- `./f300 flash` checks the copies on the phone first, writes boot only after the system partition
  reads back right, stops when a step fails and says what is written by then (#48).
- `./f300 images` refuses a zip for another device, a damaged one, and one with a broken boot image
  (#48).
- `./f300 build`: a second build in the same `WORK_DIR` stops with a message instead of killing the
  first one, and an incremental build lists its own source revisions in `build-manifest.xml` (#48).

## 23.2-20261209 (security patch 2026-12-01)

First release: LineageOS 23.2 (Android 16) with the December 2026 Android security bulletin. Includes
the pre-release 23.2-20261205. Details: [docs/](docs/) and the commit messages.

### Android 16 on kernel 3.4
- eBPF with its ARM JIT, cgroup-bpf, bpffs and the BPF socket, netfilter and tc hooks, from the
  hammerhead 23.2 kernel, with constant blinding for unprivileged programs and cgroup fixes from the
  HTC One M8 and A11 22.2 kernels.
- Kernel version spoof: `4.9.337` for every task, `5.4.300` for the BPF loaders.
- `close_range`, `epoll_pwait2`, `renameat2`, `MADV_WIPEONFORK`, a reworked descriptor table, and
  f_fs AIO and poll for adbd.
- Fixes: a use-after-free that panicked the phone at Wi-Fi connects (`skb_set_peeked`), lost shared
  storage after an early unlock (umount propagation), and memory mappings that failed once a 32-bit
  app had filled the space under `mmap_base`, which ended Naver Map within 30 s of navigation (#3).
- Uncompressed APEXes (no dm-verity on kernel 3.4), /metadata on a tmpfs, the platform cgroup layout
  with cpuset and memory as optional v1 controllers.
- AIDL vibrator, LiveDisplay and Wi-Fi HALs, audio HAL 6.0, an enforced VINTF manifest, and vendor
  variants of the libraries the blobs need.
- Platform patches: the legacy_support_patches of Ultra-Legacy-Hippeastrum, and own ones for
  libmeminfo, libhidl, lmkd, telephony, the audio service and boringssl
  ([porting.md](docs/porting.md)).
- No Vulkan driver, and the HAL says so: apps such as KakaoNavi use OpenGL ES instead of aborting.

### Calls and VoLTE
- PhhIms as the ImsService, on by default; the SIM's VoLTE switch starts and stops it. AMR and AMR-WB
  in both RFC 4867 payload formats.
- SK Telecom: IPsec registration, re-registration on new security associations, ISIM identities, the
  TTA-VoLTE User-Agent, and SMS over CS.
- Emergency calls over CS on every carrier.
- IRadio 1.4 wrapper for the RIL. Requests that the RIL does not implement are answered with
  REQUEST_NOT_SUPPORTED instead of no answer.

### GPS
- Legacy GNSS HAL. SUPL 2.0 without TLS, which the modem does not use: `wpde.nate.com:7275` (the
  stock server) for SK Telecom SIMs, `supl.google.com:7276` for every other carrier.
- GPS week rollover: since 2026-11-01 the modem dates fixes and NMEA sentences 1024 weeks back; both
  are corrected against the system clock.

### Camera
- The HALv1 camera path is restored: camera2 apps use the LEGACY shim, camera1 apps record through
  YUV frames.
- Fixed video frame rates (15, 24 and 30 fps) for camera2 apps; Aperture accepts the automatic frame
  rate.

### Charging
- Charging control on the PMIC charge pause. A charger that loses power while the charge limit holds
  charging is detected, so the phone does not stay awake on the battery, and charging resumes below
  the limit while plugged in (#8).

### Speed, memory and heat
- Power HAL: touch, scroll and app launch boosts for the msm8974 perf daemon. Naver Map starts in
  about 1.4 s instead of 2.2 s without them.
- The eMMC uses the ROW I/O scheduler: a cold app start during a 256 MB write takes 2.4 s instead of
  up to 8.8 s with noop (#3).
- Native code and the precompiled framework are built for the Krait CPU.
- Low memory killer, VM and scheduler tuning from the hammerhead 23.2 tree; kswapd wakes earlier.
- The stock F300S throttling steps one degree higher, CPU only.

### Audio, input and display
- ACDB calibration of the stock F300S20m firmware. Media volume in 30 steps, with the headphone
  safety limit scaled to match.
- Menu key: a press opens the recent apps, a long press the menu. The key above the volume rocker is
  the assist key, with settable press and long-press actions.
- Spoqa Han Sans Neo as the system UI font, the volume panel on the left, and no navigation bar page
  in the setup wizard.

### Security
- SELinux is enforcing. The device policy was narrowed to what the daemons and HALs here were found
  to read and write (#4, #6, #7); `SELINUX_IGNORE_NEVERALLOWS` stays, and the comment above it lists
  the remaining violations.
- Debuggable userdebug build with adb from the first boot; the computer's key must still be allowed.

### Installing
- A non-A/B zip for TWRP 3.7.0 with this ROM's kernel (`originals` release); TWRP's own kernel cannot
  run the Android 16 updater. TWRP stays the recovery.
- GApps stay across zip updates, also in recoveries without /product (addon.d).
