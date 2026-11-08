#include "GpsWeekRollover.h"

#include <gtest/gtest.h>
#include <string.h>

#include <string>

using loc_core::correctGpsWeekRollover;
using loc_core::correctNmeaDate;
using loc_core::isPastModemGpsWeekWindow;

namespace {

const int64_t kNow = 1793853876000LL;          // 2026-11-05 04:44:36 UTC
const int64_t kRolledBack = 1174538676000LL;   // the same instant 1024 weeks earlier
const int64_t kWeeks1024 = 619315200000LL;

std::string corrected(const char* sentence, int64_t nowMs = kNow)
{
    char buffer[128];
    strcpy(buffer, sentence);
    correctNmeaDate(buffer, nowMs);
    return buffer;
}

}  // namespace

TEST(GpsWeekRolloverTest, AddsOneRollover)
{
    EXPECT_EQ(kNow, correctGpsWeekRollover(kRolledBack, kNow));
}

TEST(GpsWeekRolloverTest, AddsTwoRollovers)
{
    EXPECT_EQ(kNow, correctGpsWeekRollover(kNow - 2 * kWeeks1024, kNow));
}

TEST(GpsWeekRolloverTest, KeepsCurrentTimes)
{
    EXPECT_EQ(kNow, correctGpsWeekRollover(kNow, kNow));
    EXPECT_EQ(kNow - 3600000, correctGpsWeekRollover(kNow - 3600000, kNow));
    EXPECT_EQ(kNow + 3600000, correctGpsWeekRollover(kNow + 3600000, kNow));
}

TEST(GpsWeekRolloverTest, MovesOnlyTimesMoreThanHalfARolloverBehind)
{
    const int64_t halfRollover = kWeeks1024 / 2;
    EXPECT_EQ(kNow - halfRollover, correctGpsWeekRollover(kNow - halfRollover, kNow));
    EXPECT_EQ(kNow + halfRollover - 1, correctGpsWeekRollover(kNow - halfRollover - 1, kNow));
    EXPECT_EQ(kNow + halfRollover + 1, correctGpsWeekRollover(kNow + halfRollover + 1, kNow));
}

TEST(GpsWeekRolloverTest, KeepsUnsetTimes)
{
    EXPECT_EQ(0, correctGpsWeekRollover(0, kNow));
}

TEST(GpsWeekRolloverTest, UsesTheEarliestPlausibleTimeWhileTheClockIsUnset)
{
    EXPECT_EQ(kNow, correctGpsWeekRollover(kRolledBack, 0));
}

TEST(GpsWeekRolloverTest, CorrectsRmcDateAndChecksum)
{
    EXPECT_EQ("$GPRMC,044436.0,A,3729.523,N,12701.932,E,0.0,,051126,,,A*46",
              corrected("$GPRMC,044436.0,A,3729.523,N,12701.932,E,0.0,,220307,,,A*43"));
}

TEST(GpsWeekRolloverTest, CorrectsZdaDateAndChecksum)
{
    EXPECT_EQ("$GPZDA,044436.00,05,11,2026,00,00*64",
              corrected("$GPZDA,044436.00,22,03,2007,00,00*61"));
}

TEST(GpsWeekRolloverTest, CorrectsRmcYearsFrom80As19xx)
{
    EXPECT_EQ("$GPRMC,044436.0,A,3729.523,N,12701.932,E,0.0,,051126,,,A*46",
              corrected("$GPRMC,044436.0,A,3729.523,N,12701.932,E,0.0,,060887,,,A*46"));
}

TEST(GpsWeekRolloverTest, KeepsCorrectDates)
{
    const char* rmc = "$GPRMC,044436.0,A,3729.523,N,12701.932,E,0.0,,051126,,,A*46";
    EXPECT_EQ(rmc, corrected(rmc));
}

TEST(GpsWeekRolloverTest, KeepsSentencesWithABadChecksum)
{
    const char* corrupt = "$GPRMC,044436.0,A,3729.523,N,12701.932,E,0.0,,220307,,,A*44";
    EXPECT_EQ(corrupt, corrected(corrupt));
}

TEST(GpsWeekRolloverTest, KeepsMalformedZda)
{
    const char* twoDigitYear = "$GPZDA,044436.00,22,03,07,00,00*63";
    EXPECT_EQ(twoDigitYear, corrected(twoDigitYear));
}

TEST(GpsWeekRolloverTest, CorrectsDatesAfter2038)
{
    const int64_t now2040 = kNow + 14LL * 365 * 24 * 3600 * 1000;  // 2040-11
    EXPECT_EQ("$GPZDA,044436.00,01,11,2040,00,00*60",
              corrected("$GPZDA,044436.00,18,03,2021,00,00*6C", now2040));
}

TEST(GpsWeekRolloverTest, TellsTimesPastTheModemWeekWindow)
{
    const int64_t gpsEpochMs = 315964800000LL;  // 1980-01-06 00:00:00 UTC
    const int64_t weekMs = 7LL * 24 * 60 * 60 * 1000;
    const int64_t week2443Ms = gpsEpochMs + 2443 * weekMs - 18000;  // 18 leap seconds
    EXPECT_FALSE(isPastModemGpsWeekWindow(week2443Ms - 1));
    EXPECT_TRUE(isPastModemGpsWeekWindow(week2443Ms));
    EXPECT_TRUE(isPastModemGpsWeekWindow(kNow));
    EXPECT_FALSE(isPastModemGpsWeekWindow(kRolledBack));
}

TEST(GpsWeekRolloverTest, KeepsSentencesWithoutDate)
{
    const char* noFix = "$GPRMC,,V,,,,,,,,,,N*53";
    const char* gga = "$GPGGA,044436.0,3729.523,N,12701.932,E,1,06,1.6,88.0,M,22.6,M,,*6C";
    EXPECT_EQ(noFix, corrected(noFix));
    EXPECT_EQ(gga, corrected(gga));
}
