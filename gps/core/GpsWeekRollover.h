#ifndef GPS_WEEK_ROLLOVER_H
#define GPS_WEEK_ROLLOVER_H

#include <stdint.h>

namespace loc_core {

int64_t correctGpsWeekRollover(int64_t utcMs, int64_t nowMs);
int64_t correctGpsWeekRollover(int64_t utcMs);
bool correctNmeaDate(char* sentence, int64_t nowMs);
bool correctNmeaDate(char* sentence);
bool isPastModemGpsWeekWindow(int64_t utcMs);

}  // namespace loc_core

#endif  // GPS_WEEK_ROLLOVER_H
