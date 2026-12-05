# GPS

The GNSS HAL is the LG/Qualcomm legacy stack: `android.hardware.gnss@1.0-service.legacy`, with
`libloc_eng`, `libloc_core` and `libgps.utils` built from `g2-common/gps` and LG's
`libloc_api_v02.so` talking QMI to the modem. Android 16 downloads the XTRA (PSDS) file itself and
hands it to the HAL.

## HAL source

LineageOS 23.2 removed the legacy GNSS HAL (`gnss/1.0-legacy`) from hardware/lineage/interfaces.
`g2-common/gnss` carries it, with its history imported from LineageOS
android_hardware_lineage_interfaces lineage-21.0; the module and service names
(`vendor.gnss_service`) are those of the LineageOS HAL. g2-common labels the binary
`hal_gnss_default_exec` (device/lineage/sepolicy no longer has that label).

## Configuration

The HAL reads `/system/etc/gps.conf`, `sap.conf`, `izat.conf` and `flp.conf`. They are labelled
`vendor_configs_file` (`g2-common/sepolicy/file_contexts`): the HAL cannot read `system_file`.
gps.conf holds only keys the HAL reads.

The framework takes its GNSS parameters from `config_gnssParameters` in the device overlay
(`f300/overlay/frameworks/base/core/res/res/values/config.xml`), which it applies after the carrier
config:

```
LONGTERM_PSDS_SERVER_1=http://xtrapath1.izatcloud.net/xtra2.bin
LONGTERM_PSDS_SERVER_2=http://xtra1.gpsonextra.net/xtra2.bin
LONGTERM_PSDS_SERVER_3=http://xtrapath1.izatcloud.net/xtra2.bin
SUPL_VER=0x20000
SUPL_ES=0
LPP_PROFILE=0
A_GLONASS_POS_PROTOCOL_SELECT=15
USE_EMERGENCY_PDN_FOR_EMERGENCY_SUPL=0
```

The CarrierConfig overlay sets `gps.lpp_profile` to 0 for every carrier: without a SIM the
framework uses the LPP profile it kept from the carrier config, after the overlay.

Do not add a `gps_debug.conf` (or bind-mount gps.conf over it): the framework applies it after the
carrier config, so a SUPL server there would replace every carrier's.

The PSDS servers are xtrapath1.izatcloud.net and its mirror xtra1.gpsonextra.net (identical
files): the modem rejects the XTRA2 files of other servers. It now rejects these too
([XTRA injection](#xtra-injection)).

## SUPL

gps.conf:

```
CAPABILITIES=0x37
SUPL_VER=0x20000
```

- **MSB/MSA** (`CAPABILITIES=0x37`): without them the framework never asks for an assisted fix
  and no SUPL session starts.
- **SUPL 2.0.**
- **No TLS.** The modem opens SUPL sessions without TLS (the stock gps.conf has
  `LGE_TLS_MODE=0`). `supl.google.com` serves SUPL without TLS on port 7276; on its default port
  7275 (TLS only) the modem gets no assistance (its satellite list holds only the satellites it
  tracks).
- **The server comes from the carrier config** (`gps.supl_host`, `gps.supl_port`), which the
  device's CarrierConfig overlay (`f300/rro_overlays/CarrierConfigOverlay`) sets. Neither gps.conf
  nor `config_gnssParameters` sets one: both would override every carrier's.

  | SIM | Server |
  |---|---|
  | SK Telecom | `wpde.nate.com:7275`, the server of the stock firmware |
  | every other carrier | `supl.google.com:7276` (the AOSP default host; the port from the overlay's entry for every carrier) |

  Neither the stock F300S firmware nor AOSP has a KT or LG U+ server (the stock firmware uses
  `supl.google.com:7276` for KT); Google's configuration for the Nexus 6P uses Google's server for
  both.
- SK Telecom SIMs use SKT's server: in weak-signal cold starts it gave first fixes more often
  than Google's port 7276.
- SUPL runs over the mobile data connection: with mobile data off telephony refuses the SUPL
  network request (`DATA_DISABLED`), and with no time aiding either the first fix is a cold
  start.

## GPS week rollover

The modem maps the 10-bit GPS week of the navigation message into weeks 1419-2442 (2007-03-18 to
2026-10-31). Since 2026-11-01 it dates everything 1024 weeks back: NMEA RMC sentences read
2007-03-xx. Positions are not affected, and the modem has no command to move its window
(`QMI_LOC_SET_MIN_GPS_WEEK_NUMBER`; it supports LOC messages 0x20-0x68 only).

`GpsWeekRollover` (g2-common `gps/core`, host test `GpsWeekRolloverTest`) adds, for `LocApiBase`,
the multiple of 1024 weeks that brings a time closest to the system clock (2026-01-01 while the
clock is not set) to position timestamps and to the dates of RMC and ZDA sentences, whose checksums
it updates. This holds for any system clock within 9.8 years of the true date.

The rollover can also stop the engine: it predicts the wrong GPS satellites, the GPS satellites
it tracks get no position and it finds no GPS fix, while GLONASS stays right. The fault seems to
come from mixing the true GPS week (an injected time, XTRA data) with the week mapped into the
window (decoded data, and presumably SUPL's 10-bit week). `LocEngAdapter::setTime` therefore
injects no time past the window (`isPastModemGpsWeekWindow`); the modem rejects a time moved back
by 1024 weeks into the window (`QMI_LOC_INJECT_UTC_TIME`: general failure), so no corrected time
is injected either. With XTRA rejected the modem works with the mapped week only. The cost is
slower first fixes: a median of about 19 s, against about 10 s with the time and XTRA.
[Decision 0001](decisions/0001-no-time-injection-past-gps-week-window.md) has the observations.

If the fault appears, stop every GPS session (the modem refuses the delete while one runs), clear
the assistance data, then start a session:

```sh
adb shell cmd location providers send-extra-command gps delete_aiding_data
```

## XTRA injection

The modem takes XTRA data only while no session runs and it knows GPS time, i.e. after a satellite
fix. It requests the data when a session starts, while it is busy, and does not ask again.
`LocApiV02::setXtraData()` reports success even when the modem refuses the data, so
`loc_eng_xtra.cpp` keeps any data injected while the modem could refuse it and injects it again
when a session stops after a fix. The modem now rejects every XTRA file (`INVALID_PARAMETER`), so
SUPL alone assists the first fix.

## Setup wizard

Skipping the setup wizard leaves `assisted_gps_enabled` at 0 (the wizard sets it to 1):

```sh
adb shell settings put global assisted_gps_enabled 1
```

## Checks

```sh
adb shell dumpsys location | grep -E "Capabilities|TTFF"
adb shell setprop log.tag.GnssConfiguration DEBUG   # (root) read at system_server start:
adb shell setprop ctl.restart zygote
adb logcat | grep "Gps config: SUPL_HOST"           # the SUPL server the HAL gets
adb logcat -b all | grep -E "SUPL&|avc.*hal_gnss"    # SUPL network requests, denials
adb logcat -b all | grep -E "setXtraData|XTRA data kept|injecting kept"
adb shell cmd location providers send-extra-command gps force_psds_injection
```

Restart the HAL: `adb root && adb shell setprop ctl.restart vendor.gnss_service`.
