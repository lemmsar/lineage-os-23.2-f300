# 0002: lmkd in PSI mode instead of the in-kernel low memory killer

## Context

The LG 3.4 kernel had the staging `lowmemorykiller`, and `init.g2.rc` set its `minfree` and `adj`
tables. lmkd sees that driver (`/sys/module/lowmemorykiller/parameters/minfree`) and leaves the
kills to it. lmkd's own mode needs pressure stall information (`/proc/pressure/memory` triggers),
pidfds, and the reclaim counters in `/proc/vmstat` and `/proc/zoneinfo` under their 4.8 names;
3.4 had none of them.

## Decision

The kernel has PSI with triggers, `pidfd_open` and `pidfd_send_signal` with poll, and the vmstat
and zoneinfo fields lmkd parses (#29, follow-ups in #32). `CONFIG_ANDROID_LOW_MEMORY_KILLER` is
off and `g2-common` no longer writes its parameters (#31), so lmkd runs in PSI mode with its
default properties.

## Consequences

- lmkd kills by watermark and PSI events and picks its victims by `oom_score_adj` and size; the
  kernel no longer kills on its own tables.
- Without `process_mrelease` lmkd logs "Process reaping is not supported": the memory of a killed
  app is freed when the app exits, as before.
- Without the workingset refault counters, lmkd's thrashing detection does not trigger.

## Evidence

On the phone, A/B/A/B, a fresh boot each: 90 s idle, cold and warm starts of 7 apps, 5 rounds,
while a 600 MiB memory hog runs, then a 1400 MiB hog for 30 s.

| kernel | cold start sum (median) | swap-ins | major faults | 1400 MiB pass | processes before -> after | memory full stall |
|---|---|---|---|---|---|---|
| in-kernel LMK, run 1 | 8675 ms | 23906 | 45220 | 81.1 s | 362 -> 333 | 12438 ms |
| in-kernel LMK, run 2 | 8494 ms | 23233 | 43643 | 82.5 s | 366 -> 331 | 11337 ms |
| lmkd PSI mode, run 1 | 6162 ms | 2604 | 7998 | 74.0 s | 361 -> 341 | 9334 ms |
| lmkd PSI mode, run 2 | 7154 ms | 1928 | 10015 | 78.8 s | 356 -> 345 | 11230 ms |

No OOM kills in any run. An overnight soak (10 hours; every 20 minutes an 800 MiB hog for a
minute, a freezer and a pidfd test) had no reboot, no ANR and steady free memory and swap.
