#include "GpsWeekRollover.h"

#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <time.h>

namespace loc_core {

static const int64_t kGpsWeekRolloverMs = 1024LL * 7 * 24 * 60 * 60 * 1000;
static const int64_t kEarliestPlausibleUtcMs = 1767225600000LL;  // 2026-01-01
// The modem maps GPS weeks into 1419-2442; week 2443 starts at 2026-10-31 23:59:42 UTC.
static const int64_t kModemWeekWindowEndUtcMs = 1793491182000LL;

static const int kRmcTimeField = 1;
static const int kRmcDateField = 9;
static const int kZdaTimeField = 1;
static const int kZdaDayField = 2;
static const int64_t kDayMs = 24LL * 60 * 60 * 1000;

struct CivilTime {
    int year, month, day;
    int hour, minute, second;
};

// days_from_civil/civil_from_days (H. Hinnant): 64-bit, unlike timegm/gmtime_r with a 32-bit time_t.
static int64_t daysFromCivil(int year, int month, int day)
{
    year -= month <= 2;
    int64_t era = (year >= 0 ? year : year - 399) / 400;
    int64_t yoe = year - era * 400;
    int64_t doy = (153 * (month + (month > 2 ? -3 : 9)) + 2) / 5 + day - 1;
    int64_t doe = yoe * 365 + yoe / 4 - yoe / 100 + doy;
    return era * 146097 + doe - 719468;
}

static void civilFromDays(int64_t days, CivilTime* t)
{
    days += 719468;
    int64_t era = (days >= 0 ? days : days - 146096) / 146097;
    int64_t doe = days - era * 146097;
    int64_t yoe = (doe - doe / 1460 + doe / 36524 - doe / 146096) / 365;
    int64_t doy = doe - (365 * yoe + yoe / 4 - yoe / 100);
    int64_t mp = (5 * doy + 2) / 153;
    t->day = (int)(doy - (153 * mp + 2) / 5 + 1);
    t->month = (int)(mp < 10 ? mp + 3 : mp - 9);
    t->year = (int)(yoe + era * 400 + (t->month <= 2));
}

static int64_t civilToMs(const CivilTime& t)
{
    return daysFromCivil(t.year, t.month, t.day) * kDayMs +
           ((int64_t)t.hour * 3600 + t.minute * 60 + t.second) * 1000;
}

static void msToCivil(int64_t ms, CivilTime* t)
{
    int64_t days = ms / kDayMs - (ms % kDayMs < 0);
    int64_t secondOfDay = (ms - days * kDayMs) / 1000;
    civilFromDays(days, t);
    t->hour = (int)(secondOfDay / 3600);
    t->minute = (int)(secondOfDay / 60 % 60);
    t->second = (int)(secondOfDay % 60);
}

// Whether the calendar and the clock have this time: no February 31, no 28:00.
static bool isRealTime(const CivilTime& t)
{
    CivilTime real;
    msToCivil(civilToMs(t), &real);
    return real.year == t.year && real.month == t.month && real.day == t.day &&
           real.hour == t.hour && real.minute == t.minute && real.second == t.second;
}

int64_t correctGpsWeekRollover(int64_t utcMs, int64_t nowMs)
{
    if (utcMs <= 0)
        return utcMs;
    if (nowMs < kEarliestPlausibleUtcMs)
        nowMs = kEarliestPlausibleUtcMs;
    if (utcMs >= nowMs - kGpsWeekRolloverMs / 2)
        return utcMs;
    int64_t rollovers = (nowMs - utcMs + kGpsWeekRolloverMs / 2) / kGpsWeekRolloverMs;
    return utcMs + rollovers * kGpsWeekRolloverMs;
}

static int64_t systemClockMs()
{
    struct timespec now;
    clock_gettime(CLOCK_REALTIME, &now);
    return (int64_t)now.tv_sec * 1000 + now.tv_nsec / 1000000;
}

int64_t correctGpsWeekRollover(int64_t utcMs)
{
    return correctGpsWeekRollover(utcMs, systemClockMs());
}

static char* findNmeaField(char* sentence, int index)
{
    char* field = sentence;
    for (; index > 0 && field != NULL; index--) {
        field = strchr(field, ',');
        if (field != NULL)
            field++;
    }
    return field;
}

static int parseTwoDigits(const char* text)
{
    if (text[0] < '0' || text[0] > '9' || text[1] < '0' || text[1] > '9')
        return -1;
    return (text[0] - '0') * 10 + (text[1] - '0');
}

static bool parseTimeOfDay(const char* hhmmss, CivilTime* t)
{
    return (t->hour = parseTwoDigits(hhmmss)) >= 0 &&
           (t->minute = parseTwoDigits(hhmmss + 2)) >= 0 &&
           (t->second = parseTwoDigits(hhmmss + 4)) >= 0;
}

static bool parseRmcDate(const char* ddmmyy, CivilTime* t)
{
    int yy;
    if ((t->day = parseTwoDigits(ddmmyy)) < 1 || (t->month = parseTwoDigits(ddmmyy + 2)) < 1 ||
        (yy = parseTwoDigits(ddmmyy + 4)) < 0)
        return false;
    t->year = yy >= 80 ? 1900 + yy : 2000 + yy;
    return true;
}

static bool parseZdaDate(const char* dd_mm_yyyy, CivilTime* t)
{
    int century, yy;
    if ((t->day = parseTwoDigits(dd_mm_yyyy)) < 1 || dd_mm_yyyy[2] != ',' ||
        (t->month = parseTwoDigits(dd_mm_yyyy + 3)) < 1 || dd_mm_yyyy[5] != ',' ||
        (century = parseTwoDigits(dd_mm_yyyy + 6)) < 0 || (yy = parseTwoDigits(dd_mm_yyyy + 8)) < 0)
        return false;
    t->year = century * 100 + yy;
    return true;
}

static void writeRmcDate(char* ddmmyy, const CivilTime& t)
{
    char text[16];
    snprintf(text, sizeof(text), "%02d%02d%02d", t.day, t.month, t.year % 100);
    memcpy(ddmmyy, text, 6);
}

static void writeZdaDate(char* dd_mm_yyyy, const CivilTime& t)
{
    char text[16];
    snprintf(text, sizeof(text), "%02d,%02d,%04d", t.day, t.month, t.year % 10000);
    memcpy(dd_mm_yyyy, text, 10);
}

static unsigned char nmeaChecksum(const char* sentence, const char* star)
{
    unsigned char sum = 0;
    for (const char* c = sentence + 1; c < star; c++)
        sum ^= (unsigned char)*c;
    return sum;
}

static bool hasValidChecksum(const char* sentence)
{
    const char* star = strchr(sentence, '*');
    if (star == NULL)
        return true;
    char hex[3] = {star[1], star[1] ? star[2] : '\0', '\0'};
    char* end;
    unsigned long given = strtoul(hex, &end, 16);
    return end == hex + 2 && given == nmeaChecksum(sentence, star);
}

static void updateNmeaChecksum(char* sentence)
{
    char* star = strchr(sentence, '*');
    if (star == NULL || strlen(star) < 3)
        return;
    char text[4];
    snprintf(text, sizeof(text), "%02X", nmeaChecksum(sentence, star));
    memcpy(star + 1, text, 2);
}

bool correctNmeaDate(char* sentence, int64_t nowMs)
{
    if (sentence[0] != '$' || strlen(sentence) < 7)
        return false;
    bool isRmc = strncmp(sentence + 3, "RMC,", 4) == 0;
    bool isZda = strncmp(sentence + 3, "ZDA,", 4) == 0;
    if ((!isRmc && !isZda) || !hasValidChecksum(sentence))
        return false;
    char* hhmmss = findNmeaField(sentence, isRmc ? kRmcTimeField : kZdaTimeField);
    char* date = findNmeaField(sentence, isRmc ? kRmcDateField : kZdaDayField);
    CivilTime t;
    if (hhmmss == NULL || date == NULL || !parseTimeOfDay(hhmmss, &t) ||
        !(isRmc ? parseRmcDate(date, &t) : parseZdaDate(date, &t)))
        return false;
    // Second 60, a leap second or a time rounded up, belongs to the day it is written with.
    if (t.second == 60)
        t.second = 59;
    if (!isRealTime(t))
        return false;
    int64_t utcMs = civilToMs(t);
    int64_t correctedMs = correctGpsWeekRollover(utcMs, nowMs);
    if (correctedMs == utcMs)
        return false;
    CivilTime corrected;
    msToCivil(correctedMs, &corrected);
    if (isRmc)
        writeRmcDate(date, corrected);
    else
        writeZdaDate(date, corrected);
    updateNmeaChecksum(sentence);
    return true;
}

bool correctNmeaDate(char* sentence)
{
    return correctNmeaDate(sentence, systemClockMs());
}

bool isPastModemGpsWeekWindow(int64_t utcMs)
{
    return utcMs >= kModemWeekWindowEndUtcMs;
}

}  // namespace loc_core
