# 0003: No app compaction

## Context

ActivityManager's CachedAppOptimizer can compact cached apps: it asks the kernel, through
`process_madvise()` with `MADV_COLD` and `MADV_PAGEOUT`, to move their memory to zram. 3.4 has
neither call, so compaction does nothing here. They were backported and tried (with `RssAnon` in
`/proc/<pid>/status`, without which every compaction was throttled).

## Decision

Not taken: the kernel has no `MADV_COLD`, `MADV_PAGEOUT` or `process_madvise()`. It was tried
again in #26 and left out for the same reason.

## Consequences

- Cached apps stay in RAM until lmkd kills them or the kernel reclaims them on its own.
- `process_madvise()` and the two advice values are not there for apps to reach.
- `use_compaction` still reads true and ActivityManager still asks for compactions. Each one ends at
  the check of the process's anonymous memory, which reads 0 without `RssAnon`, so `dumpsys activity`
  counts it as throttled and none as performed (2026-12-13).

## Evidence

Same kernel, compaction on or off through `device_config`, a fresh boot each, warm starts of 7
apps under a 600 MiB memory hog (2026-12-11):

- compaction worked: 29 to 75 full compactions per run, about 6 MB of anonymous memory each;
- warm-start sums 1683, 1694 and 2466 ms with it, 1343 and 1382 ms without (22 to 84% slower);
- swap-ins 50036 to 55907 with it, 2587 to 4102 without; major faults 55821 to 77322 against
  8333 to 13512;
- cold starts and lmkd kills were not better.

Compaction pushes cached apps to zram, and the next start of the app reads them back.
