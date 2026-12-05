# 0001: No time injection past the modem's GPS week window

## Context

The modem maps the 10-bit GPS week into weeks 1419-2442 and has no command to move that window
([gps.md](../gps.md#gps-week-rollover)). Past the window, besides the dates that `GpsWeekRollover`
corrects, the GPS engine can fail: it predicts the wrong GPS satellites, the GPS satellites it
tracks get no position and it finds no GPS fix, while GLONASS stays right. The framework injects
the network time and hands the HAL the XTRA data it downloads; both carry the true GPS week.

## Decision

`LocEngAdapter::setTime` (g2-common `gps/loc_api/libloc_api_50001`) injects no time past the
window (`isPastModemGpsWeekWindow` in `gps/core/GpsWeekRollover.cpp`) and logs a warning instead.
Injecting the network time before every session start was tried first and removed.

## Consequences

- With XTRA data rejected, the modem works with the week mapped into its window only.
- First fixes are slower: a median of about 19 s, against about 10 s with the time and XTRA.
- Without mobile data (no SUPL) the first fix is a cold start.
- The cause is an inference, not a proven mechanism: mixing the true GPS week (an injected time,
  XTRA data) with the mapped week (decoded data, and presumably SUPL's 10-bit week). If the fault
  appears anyway, clearing the assistance data recovers it ([gps.md](../gps.md#gps-week-rollover)).

## Evidence

Observed on an F300S on SK Telecom:

- With the network time injected at every session start and an XTRA file accepted: 20 hours
  without the fault (2026-11-05/06).
- The fault after boots on 2026-11-07, with the time injected and XTRA rejected; injecting the time
  again did not clear it.
- Once, the fault with no time injected since the HAL started; an injected time and an accepted
  XTRA file then cleared it.
- With the assistance data deleted, a session with the network time injected found no GPS fix in
  4 minutes; sessions without a time got 13-15 SUPL ephemerides within 12 s and fixed in 6 to 19 s.
- The modem rejects a time moved back by 1024 weeks into its window (`QMI_LOC_INJECT_UTC_TIME`:
  general failure).
- After the change: no fault in 48 self-tests over 9 hours.
- XTRA: the modem accepted some XTRA files on 2026-11-05 and rejected every file
  (`INVALID_PARAMETER`) from 2026-11-07.

The change and the observations are in the g2-common commits 61465c48 ("gps: inject no time past
the modem's GPS week window") and 934d12a1 ("gps: say what was observed about times past the week
window").
