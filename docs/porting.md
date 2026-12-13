# Porting

How this port is assembled on top of LineageOS 23.2: the sources it adds, the upstream projects it
patches and the device tree, each with the reason. The commit messages on the component branches
and in `patches/` carry the details.

## Base

| Part | Source |
|---|---|
| Platform | LineageOS lineage-23.2 (Android 16 QPR2, `bp4a`), `--depth=1`, pinned in `manifests/pinned.xml` |
| Legacy patches | Ultra-Legacy-Hippeastrum `legacy_support_patches` lineage-23.2 (frameworks/base 0009-0012 left out) |
| Local manifest | LineageOS-UL `android_hardware_qcom_{audio,display,media}` lineage-21.0-caf-msm8974 (they match the LG CAF kernel headers and the gralloc and libqdMetaData layouts the LG camera and Adreno blobs were built against), UL `android_device_qcom_sepolicy` lineage-23.2-legacy, LineageOS `boringssl-compat` (lineage-18.1), `hardware/broadcom/nfc` and `dtbtool` (lineage-18.1, their last branch), `timekeep` (lineage-23.2), the msm8974 pickup link in `hardware/qcom-caf/common`; [`manifests/f300-local.xml`](../manifests/f300-local.xml) gives the reason for each |
| Device, kernel | gyu9907's lineage-19.1 F300 device and kernel trees with this port's changes, on the component branches ([below](#device), [kernel.md](kernel.md)) |
| IMS | PhhIms: acroreiser/ims `hammerhead` 4c8006cca3b4 (a fork of phhusson/ims), its submodules rnnoise, WebRTC AEC3 and abseil-cpp at the commits of its gitlinks ([volte.md](volte.md)) |
| References | Ultra-Legacy-Hippeastrum hammerhead (Nexus 5: MSM8974, LG kernel 3.4, Broadcom) device and kernel lineage-23.2; Oichkatzelesfrettschen lineage-22.2 (HALv1 camera, HTC One M8 kernel fixes) |

## Platform

`patches/`, on top of the legacy patches.

| Project | Problem on this device | Change |
|---|---|---|
| frameworks/av | Android 16 has no HALv1 camera support | HALv1 `CameraClient`, recording proxy, `supportsCameraApi` ([camera.md](camera.md)) |
| frameworks/base | camera2 apps need a camera2 device | LEGACY camera2 shim; fixed video frame rates on request ([camera.md](camera.md)) |
| frameworks/base (input) | `KeyGestureController` returns early for the menu key before the window manager policy, so the LineageOS menu key actions (press, long press) never run | Let the menu key reach the policy like the other keys |
| frameworks/native | The Adreno 330 has no Vulkan driver, but the stub Vulkan HAL reports a current Vulkan version and creates instances without a physical device: apps that pick Vulkan when it is reported (KakaoNavi's map SDK) abort | With `ro.vulkan.stub_incompatible_driver=true` (set by the device) the stub reports Vulkan 1.0 and `vkCreateInstance` fails with `VK_ERROR_INCOMPATIBLE_DRIVER`, so those apps use OpenGL ES |
| lineage-sdk | Devices could not choose the default menu key actions | `def_key_menu_action` / `def_key_menu_long_press_action` resources, used when the settings database is created |
| packages/apps/SetupWizard | The setup wizard offers the navigation (gestures/buttons) page on a phone with hardware keys and no navigation bar | Skip the page when `config_showNavigationBar` is false |
| vendor/lineage, packages/overlays/Lineage | Every device got LineageOS's `fonts_customization.xml` (Google Sans Flex) | `TARGET_PROVIDES_FONTS_CUSTOMIZATION` lets a device install its own |
| vendor/lineage (backuptool) | TWRP 3.7.0 has no /product, so addon.d found no ROM version and skipped every script: GApps were lost on each zip install | A missing /product counts as the symlink: the version comes from /system/product |
| packages/apps/Aperture | With no fixed frame rate offered, video mode throws "Video frame rate not supported" | Accept the automatic frame rate |
| system/memory/libmeminfo | The GPU memory BPF map does not exist on kernel 3.4; `BpfMapRO` aborts system_server on every `dumpsys meminfo` and memory report | Check the map first; GPU usage reports as unavailable |
| system/libhidl | Without an enforced VINTF manifest entry every `getService` sleeps 1 s, which adds up past the RIL clients' startup timeouts | A single lookup without a sleep |
| system/memory/lmkd | With the in-kernel LMK, `LMK_START_MONITORING` sets up PSI monitors and lmkd exits | Ignore it with the in-kernel LMK (kept for a kernel built with it; lmkd runs in PSI mode here) |
| hardware/interfaces | The audio service on vndbinder registers the Bluetooth audio provider there, where the Bluetooth stack does not look | `ro.vendor.audio.service.vndbinder=false` keeps it on binder |
| hardware/interfaces (Bluetooth) | The HAL called the Bluetooth stack from its UART reader, so a stack slow to answer (at boot) stopped the reads and the BCM4334, held off by the tty, stopped responding; it asserted wake only after a pause in the traffic, and bluesleep, which hears of writes only from wake asserts, turned the UART off between scan reports | Calls into the stack on a thread of its own; wake asserted again after 5 s of writes |
| frameworks/opt/telephony | Single-SIM legacy HAL: the data subscription stays -1 (SystemUI shows mobile data as off) | Complete the switch and publish the subscription |
| external/sony/boringssl-compat | Android 16 BoringSSL keeps `BIO`, `EVP_PKEY` and `EVP_CIPHER` opaque | Only the four functions the camera JPEG codec misses: `EVP_SealInit/Final`, `EVP_OpenInit/Final` |
| hardware/broadcom/nfc | libc++ dropped `std::char_traits<unsigned char>` | Startup configuration in a `std::vector` |
| hardware/lineage/interfaces | `FastCharge.cpp` prints an `int64_t` with `%ld` (32-bit build error) | `PRId64` |
| hardware/qcom-caf/common | Both the qcwcn and the Broadcom Wi-Fi namespaces export `wpa_supplicant.conf` | qcwcn only for non-bcmdhd boards |
| system/sepolicy | The policy tests reject the pre-Treble `device/qcom/sepolicy-legacy` labels | Skipped with `SELINUX_IGNORE_NEVERALLOWS`; the comment above it in `BoardConfigCommon.mk` lists the remaining violations, most of them from sepolicy-legacy |
| vendor/qcom/opensource/power | The msm8974 perf client (the mpctl socket of mpdecision) has `perf_lock_acq()` but no `perf_hint()`, which the common interaction and launch boosts call, so every boost failed | msm8974 boosts as `perf_lock_acq()` resource lists: two cores at 1.1 GHz or more while interacting, four cores at the top frequency during a launch |

## Device

`device/lge/f300` (branch `device`), `device/lge/g2-common` (branch `g2-common`), `vendor/lge/f300`
(branch `vendor`), `packages/apps/PhhIms` (branch `phhims`).

g2-common holds what G2 devices share: `BoardConfigCommon.mk`, the product makefile `g2.mk` and
`system_prop.mk`. `device/lge/f300` includes and inherits them and keeps the F300 values: partition
sizes, defconfig, blobs, overlays, and the F300-only HALs and configuration files.

| Area | Change and reason |
|---|---|
| Build | Krait CPU variant (`-mcpu=krait`, as hammerhead); non-A/B (`AB_OTA_UPDATER := false`, as hammerhead); `PRODUCT_NOT_DEBUGGABLE_IN_USERDEBUG` cleared so userdebug is debuggable and adb runs from the first boot; recovery pixel format unquoted; build description through `BuildDesc`; packages without source in 23.2 dropped; `RemovePackages` as an ETC override module |
| APEX | `PRODUCT_COMPRESSED_APEX := false`: compressed APEXes are decompressed to /data and mounted with dm-verity, which kernel 3.4 does not have; without the tethering APEX (NetBpfLoad) init reboots |
| /metadata | No metadata partition: a tmpfs is mounted on /metadata at early-init, so aconfigd can build the flag storage (without it flag-guarded permissions are missing and system_server dies at boot) |
| Storage | /data and /cache ext4 only, without `journal_async_commit` (unsafe with data=ordered; kernel 3.4 does not refuse it) and without the f2fs fallback entries (the kernel 3.4 f2fs knows only the encrypt feature and does not check the others the Android 16 `make_f2fs` sets) |
| BPF | `ro.bpf.kver_override=5.4.300` for netd; the kernel reports 4.9.337 to every task and 5.4.300 to the BPF loaders ([kernel.md](kernel.md)) |
| Linker namespaces | Android 16 always isolates vendor processes: vendor variants of libstdc++, libsqlite, libnetutils and libpower; the camera wrapper and the LG HAL linked against `libshim_camera_parameters` (AOSP CameraParameters) instead of platform libraries; same-process HAL labels for the libraries the Adreno driver loads |
| Shims | `LD_SHIM_LIBS` is gone: the shims are DT_NEEDED entries of the blobs (patchelf, recorded in the vendor commits and `extract-files.py`); `libshim_atomic` defines the `android_atomic_*` functions again; the AudioSystem shim for the RIL is `libshim_audiosystem` |
| HALs | AIDL vibrator, AIDL LiveDisplay (sysfs color calibration), AIDL Wi-Fi (lazy), libbt-vendor through soong config, legacy GNSS HAL and Broadcom NFC HIDL implementation moved into g2-common (LineageOS dropped them), IRadio 1.4 wrapper for the 2013 RIL (from hammerhead), QTI power HAL with tap-to-wake and the interaction boost through soong config (the msm8974 boosts are a [platform patch](#platform)), health HAL charging control through soong config ([charging-control.md](charging-control.md)), configstore disabled, audio HAL 6.0 |
| VINTF | Enforced on Android 16: target FCM level 5, a device framework matrix for ILight, IMemtrack and IOemHook |
| cgroups | Vendor `cgroups.json`: cpuset and memory (v1, /dev/memcg) optional; the platform layout otherwise |
| SELinux | Enforcing. Labels and rules for the new services, the ODM policy files, the sphal libraries, properties vendor_init may not set, the TimeKeep app and thermal-engine on vndbinder |
| Keys | Menu key: a press opens the recent apps, a long press is the menu (LineageOS settings defaults); the key above the volume rocker (LG's QuickMemo key, scan code 250 on gpio-keys) is the assist key (`config_deviceHardwareKeys` 79): its press and long-press actions are set under System > Buttons, and it does not wake the phone; the volume panel on the left by default (LineageSettings `def_volume_panel_on_left`), next to the volume keys |
| Thermal | `device/lge/f300/configs/thermal-engine-8974.conf`: the board temperature steps of the stock F300S firmware one degree higher (48, 50, 52, 54 °C on `xo_therm_pu2`), CPU frequency only, the screen brightness is never lowered; the stock charge currents (1300 mA down to 200 mA from 43 to 53 °C); a hot battery limits the CPU. thermal-engine needs a blank line before each section |
| Audio | ACDB calibration files (`/system/etc/acdbdata`) of the stock F300S20m firmware; media volume in 30 steps (`ro.config.media_vol_steps`: the music stream is attenuated in software, so finer steps are real) |
| Fonts | System UI font Spoqa Han Sans Neo (full "Original" fonts, SIL OFL 1.1, Light/Regular/Medium/Bold) instead of Google Sans Flex: `/product/fonts` and the device's `fonts_customization.xml` |
| Telephony | IRadio 1.4 wrapper: PLMN and signal fields of the RIL v10 cell identities (the LTE cell had no MCC/MNC); rild restarts with the wrapper |
| GPS | Legacy GNSS HAL in g2-common; the framework GNSS parameters in the overlay's `config_gnssParameters`; the SUPL server from the CarrierConfig overlay (SK Telecom `wpde.nate.com:7275`, every other carrier `supl.google.com:7276`); GPS week rollover correction; no time injected past the modem's GPS week window ([gps.md](gps.md)) |
| VoLTE | PhhIms as the MMTEL ImsService (`android.hardware.telephony.ims`, privileged permissions), VoLTE available without video or Wi-Fi calling, the VoIP audio mode for IMS calls, a CarrierConfig overlay (an entry for every carrier and the SK Telecom values), `vss_volte_state` for the modem's VoLTE call state ([volte.md](volte.md)) |
| Boot | prng_seeder gets /dev/hw_random back, BoringSSL self-test rc files imported directly, no /tombstones symlink |

### Memory

Ported from the hammerhead 23.2 tree, for 2 GB of RAM:

| hammerhead | F300 |
|---|---|
| legacy lowmemorykiller configuration | none: the kernel has no in-kernel LMK, lmkd runs in PSI mode with its defaults ([decision 0002](decisions/0002-lmkd-psi-mode.md)) |
| VM tuning | `vfs_cache_pressure` 50, `sched_min_granularity_ns` 3 ms; `extra_free_kbytes` 57344 instead of `watermark_scale_factor` (not in kernel 3.4) |
| graphics memory | `ro.surface_flinger.clear_slots_with_set_layer_buffer=true` |
| multiuser | off (one user) |
| task snapshots | 16 bit |

Not taken (visible changes): SystemUIGo, no bubbles, no window corner animations, no Night
Display, Recents limits, Pinner Service list.

## Kernel

Branch `kernel`: [kernel.md](kernel.md).
