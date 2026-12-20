# Camera

The LG camera HAL (`camera.vendor.msm8974.so`, behind the g2-common camera wrapper) is a HALv1
module. Android 16 cameraserver only drives HALv3 devices, and camera2 apps need a camera2 device.

## Path

```
camera2 app ── CameraManager ──(ro.camera.legacy_camera2_shim)── CameraDeviceUserShim
                                                                    └─ LegacyCameraDevice (camera1 API)
camera1 app ─────────────────────────────────────────────────────────── Camera ─┐
                                                                                 ▼
cameraserver: CameraClient (HALv1) ── CameraHardwareInterface ── camera.provider@2.4 (device@1.0)
```

- **frameworks/av**: device@1.0 cameras get a HALv1 `CameraClient` again, with the recording proxy
  and the CameraSource metadata buffers that HALv1 recording uses. The client is built when the
  board sets the soong config `camera.legacy_hal1` (`device/lge/g2-common/BoardConfigCommon.mk`).
  `ICameraService.supportsCameraApi` is back: Android 16 removed it, and the camera2 shim asks it.
- **frameworks/base**: with `ro.camera.legacy_camera2_shim=true` (`device/lge/f300/system.prop`)
  CameraManager reports HALv1-only cameras as LEGACY camera2 devices and opens them through
  `CameraDeviceUserShim`, which maps camera2 requests and results onto the camera1 API.
- Camera1 recording (MediaRecorder with a camera1 app): `ro.camera.record_force_yuv=true` makes
  CameraSource pass YUV frames to the encoder; the encoder cannot read the HAL's camera-source
  metadata buffers, and mediaserver crashes on them.
- **g2-common**: the wrapper is a vendor module in /vendor/lib/hw. Android 16 isolates vendor
  processes from platform libraries, so the wrapper and the LG HAL link `libshim_camera_parameters`
  (AOSP `CameraParameters` with the LG keys) instead of libcamera_client, libgui and libandroid.
- The camera daemon and JPEG codec blobs get their shims as DT_NEEDED entries:
  `libshim_atomic`, and `libboringssl-compat` for the `EVP_Seal*`/`EVP_Open*` functions BoringSSL
  does not have.
- The wrapper keeps libcrypto loaded. The HAL loads the JPEG encoder for each photo and unloads it,
  and libcrypto (a need of the encoder) with it; BoringSSL's thread destructor was then gone when
  the thread that made the photo ended, and the provider crashed at every close after a photo.

The restored code is a port of Oichkatzelesfrettschen's lineage-22.2 (Android 15) work to Android
16 (the client API from LineageOS-Sony-MSM8994's lineage-23.2), plus this port's fixes (face
metadata, a dead provider, camera close and connect errors, configure and JPEG failures); the
commit messages in `patches/` name each source commit.

## Video frame rates

Video apps such as Aperture (CameraX) offer only fixed frame rate ranges ([24,24], [30,30]). The HAL
lists only variable ranges ([1,30], [10,30]) but runs fixed ranges inside them at exactly that rate.
With `ro.camera.legacy.fixed_fps_ranges=true` (device system.prop) the shim adds [15,15], [24,24]
and [30,30] when the HAL lists the rate and a range covers it, and passes such a request to the HAL
as a fixed `preview-fps-range`. Preview and still templates keep the HAL's [10,30].

**Rear 4:3 and SD video at 20 fps in dim light** is not a software fault. The IMX135 sensor modes
(LG `libmmcamera_imx135`): every video size but 1920x1080 uses the 2104x1560 binned 4:3 mode,
rated for 30 fps, whose auto exposure stretches the frame time to 50 ms (20 fps) in low light.
1920x1080 uses a 16:9 mode that keeps 30 fps but crops the 4:3 field
of view. The front camera keeps 30 fps at every size.

## Behavior

- Photo and video with both cameras (Aperture, 24 and 30 fps) and the Quick Settings flashlight
  work.
- The shutter sound follows the ringer mode on Korean SIMs (overlay).
- LEGACY devices expose the camera1 feature set: apps that need camera2 FULL features (manual
  controls, RAW) do not offer them.
- While a camera is open the HAL owns the flash LED: the torch goes off and the tile is unavailable
  until the camera closes.

## Hangs and recovery

The wrapper aborts the provider when a vendor call does not return (20 s for
`take_picture`, 10 s otherwise), init restarts the provider and the camera daemon, and
cameraserver reports `DEAD_OBJECT` to the app instead of aborting. Untested.

LG's recovery code in the kernel (`msm_post_event`) kills a process whose request to the camera
daemon got no answer in 5 s. init starts the provider and the daemon together, and the daemon sets
up its modules, about 0.3 s, before it listens. The first open of a camera therefore waits in the
kernel until the daemon listens (`msm_wait_for_server`, at most 5 s). Without that wait, init
started both up to six times after a restart of the provider, and the cameras were back after up to
27 s instead of about 1 s.

```sh
adb shell dumpsys media.camera | grep -E "CONNECT|DISCONNECT|DIED|EVICT|preview-fps|video-size"
adb logcat -b all | grep -E "did not return|Camera HAL call failed|connecting to camera"
```
