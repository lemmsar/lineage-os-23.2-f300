# 0004: The cached apps freezer stays on

## Context

Android freezes cached apps when the kernel has `cgroup.freeze` in the app's cgroup2 directory and
the binder freeze ioctls. Both were added (#30). A frozen app uses no CPU, but its memory is not
touched while it is frozen, so under memory pressure it is reclaimed first and read back when the
app comes to the front.

## Decision

The freezer stays on (`use_freezer=true`, the Android default). It can be turned off in the
developer options ("Suspend execution for cached apps").

## Consequences

- Cached apps use no CPU in the background.
- Under heavy memory pressure, warm starts of apps that were frozen are slower.

## Evidence

Same kernel, freezer on or off in the developer setting, a fresh boot each (2026-12-11):

- background CPU with the screen off, 10 minutes after leaving 8 apps: busy time 1941, 2052, 2183
  and 2635 jiffies with the freezer, 3031, 2753 and 2031 without (15% less on average; the ranges
  overlap); context switches 98k to 122k with, 102k to 154k without (22% less on average);
- without memory pressure, an app that was frozen starts as fast as one that was not (Messaging
  130 and 132 ms, medians of 5);
- under a 600 MiB memory hog, warm starts of 7 apps took 17% longer with the freezer (1343 and
  1382 ms against 1098 to 1289 ms).
