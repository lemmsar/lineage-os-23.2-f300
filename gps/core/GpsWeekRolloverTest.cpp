#include "GpsWeekRollover.h"

#include <gtest/gtest.h>
#include <stdio.h>
#include <string.h>

#include <string>

using loc_core::correctGpsWeekRollover;
using loc_core::correctNmeaDate;
using loc_core::isPastModemGpsWeekWindow;

namespace {

const int64_t kNowMs = 1793853876000LL;          // 2026-11-05 04:44:36 UTC
const int64_t kRolledBackMs = 1174538676000LL;   // the same instant 1024 weeks earlier
const int64_t kRolloverMs = 619315200000LL;

std::string corrected(const char* sentence, int64_t nowMs = kNowMs)
{
    char buffer[128];
    strcpy(buffer, sentence);
    correctNmeaDate(buffer, nowMs);
    return buffer;
}

// Replaces the XX after the star.
std::string withChecksum(const char* sentence)
{
    std::string text(sentence);
    size_t star = text.find('*');
    unsigned char sum = 0;
    for (size_t i = 1; i < star; i++)
        sum ^= (unsigned char)text[i];
    char hex[3];
    snprintf(hex, sizeof(hex), "%02X", sum);
    return text.replace(star + 1, 2, hex);
}

}  // namespace

TEST(GpsWeekRolloverTest, AddsOneRollover)
{
    EXPECT_EQ(kNowMs, correctGpsWeekRollover(kRolledBackMs, kNowMs));
}

TEST(GpsWeekRolloverTest, AddsTwoRollovers)
{
    EXPECT_EQ(kNowMs, correctGpsWeekRollover(kNowMs - 2 * kRolloverMs, kNowMs));
}

TEST(GpsWeekRolloverTest, KeepsCurrentTimes)
{
    EXPECT_EQ(kNowMs, correctGpsWeekRollover(kNowMs, kNowMs));
    EXPECT_EQ(kNowMs - 3600000, correctGpsWeekRollover(kNowMs - 3600000, kNowMs));
    EXPECT_EQ(kNowMs + 3600000, correctGpsWeekRollover(kNowMs + 3600000, kNowMs));
}

TEST(GpsWeekRolloverTest, MovesOnlyTimesMoreThanHalfARolloverBehind)
{
    const int64_t halfRolloverMs = kRolloverMs / 2;
    EXPECT_EQ(kNowMs - halfRolloverMs, correctGpsWeekRollover(kNowMs - halfRolloverMs, kNowMs));
    EXPECT_EQ(kNowMs + halfRolloverMs - 1,
              correctGpsWeekRollover(kNowMs - halfRolloverMs - 1, kNowMs));
    EXPECT_EQ(kNowMs + halfRolloverMs + 1,
              correctGpsWeekRollover(kNowMs + halfRolloverMs + 1, kNowMs));
}

TEST(GpsWeekRolloverTest, KeepsUnsetTimes)
{
    EXPECT_EQ(0, correctGpsWeekRollover(0, kNowMs));
}

TEST(GpsWeekRolloverTest, UsesTheEarliestPlausibleTimeWhileTheClockIsUnset)
{
    EXPECT_EQ(kNowMs, correctGpsWeekRollover(kRolledBackMs, 0));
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

TEST(GpsWeekRolloverTest, KeepsDatesAndTimesThatDoNotExist)
{
    for (const char* sentence : {"$GPRMC,044436.0,A,,,,,,,310207,,,A*XX",
                                 "$GPRMC,044436.0,A,,,,,,,290207,,,A*XX",
                                 "$GPRMC,044436.0,A,,,,,,,221307,,,A*XX",
                                 "$GPRMC,284436.0,A,,,,,,,220307,,,A*XX",
                                 "$GPRMC,046036.0,A,,,,,,,220307,,,A*XX",
                                 "$GPRMC,044475.0,A,,,,,,,220307,,,A*XX",
                                 "$GPZDA,044436.00,31,04,2007,00,00*XX",
                                 "$GPZDA,240000.00,22,03,2007,00,00*XX"}) {
        std::string valid = withChecksum(sentence);
        EXPECT_EQ(valid, corrected(valid.c_str()));
    }
    EXPECT_NE(withChecksum("$GPRMC,044436.0,A,,,,,,,290204,,,A*XX"),
              corrected(withChecksum("$GPRMC,044436.0,A,,,,,,,290204,,,A*XX").c_str()));
}

TEST(GpsWeekRolloverTest, CorrectsSecond60WithinItsDay)
{
    EXPECT_EQ(withChecksum("$GPRMC,235960.0,A,,,,,,,131226,,,A*XX"),
              corrected(withChecksum("$GPRMC,235960.0,A,,,,,,,290407,,,A*XX").c_str(),
                        1797145200000LL));
    EXPECT_EQ(withChecksum("$GPZDA,044460.00,13,12,2026,00,00*XX"),
              corrected(withChecksum("$GPZDA,044460.00,29,04,2007,00,00*XX").c_str(),
                        1797145200000LL));
}

TEST(GpsWeekRolloverTest, KeepsMalformedZda)
{
    const char* twoDigitYear = "$GPZDA,044436.00,22,03,07,00,00*63";
    EXPECT_EQ(twoDigitYear, corrected(twoDigitYear));
}

TEST(GpsWeekRolloverTest, CorrectsDatesAfter2038)
{
    const int64_t now2040Ms = kNowMs + 14LL * 365 * 24 * 3600 * 1000;  // 2040-11
    EXPECT_EQ("$GPZDA,044436.00,01,11,2040,00,00*60",
              corrected("$GPZDA,044436.00,18,03,2021,00,00*6C", now2040Ms));
}

TEST(GpsWeekRolloverTest, TellsTimesPastTheModemWeekWindow)
{
    const int64_t gpsEpochMs = 315964800000LL;  // 1980-01-06 00:00:00 UTC
    const int64_t weekMs = 7LL * 24 * 60 * 60 * 1000;
    const int64_t week2443Ms = gpsEpochMs + 2443 * weekMs - 18000;  // 18 leap seconds
    EXPECT_FALSE(isPastModemGpsWeekWindow(week2443Ms - 1));
    EXPECT_TRUE(isPastModemGpsWeekWindow(week2443Ms));
    EXPECT_TRUE(isPastModemGpsWeekWindow(kNowMs));
    EXPECT_FALSE(isPastModemGpsWeekWindow(kRolledBackMs));
}

TEST(GpsWeekRolloverTest, KeepsSentencesWithoutDate)
{
    const char* noFix = "$GPRMC,,V,,,,,,,,,,N*53";
    const char* gga = "$GPGGA,044436.0,3729.523,N,12701.932,E,1,06,1.6,88.0,M,22.6,M,,*6C";
    EXPECT_EQ(noFix, corrected(noFix));
    EXPECT_EQ(gga, corrected(gga));
}
