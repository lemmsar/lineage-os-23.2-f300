#ifndef GPS_WEEK_ROLLOVER_H
#define GPS_WEEK_ROLLOVER_H

#include <stdint.h>

namespace loc_core {

// Returns utcMs plus the multiple of 1024 weeks that brings it closest to nowMs, never moving it
// back; a nowMs before 2026-01-01 counts as 2026-01-01, and utcMs <= 0 is returned unchanged.
int64_t correctGpsWeekRollover(int64_t utcMs, int64_t nowMs);
// Takes nowMs from the system clock.
int64_t correctGpsWeekRollover(int64_t utcMs);

// Rewrites in place, at the same length, the date of an RMC or ZDA sentence whose time
// correctGpsWeekRollover() moves, then its checksum. Returns whether the sentence changed; other
// sentences, and those with a bad checksum or a date or time that does not exist, stay as they are.
bool correctNmeaDate(char* sentence, int64_t nowMs);
// Takes nowMs from the system clock.
bool correctNmeaDate(char* sentence);

// Returns whether utcMs falls after GPS week 2442, the last week the modem maps its weeks into.
bool isPastModemGpsWeekWindow(int64_t utcMs);

}  // namespace loc_core

#endif  // GPS_WEEK_ROLLOVER_H
