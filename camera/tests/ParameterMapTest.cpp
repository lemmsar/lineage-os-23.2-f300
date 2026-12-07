/*
 * Copyright (C) 2026 The LineageOS Project
 *
 * SPDX-License-Identifier: Apache-2.0
 */

#include "ParameterMap.h"

#include <gtest/gtest.h>

namespace camera_wrapper {
namespace {

std::string normalize(const std::string &flattened) {
    return ParameterMap(flattened).flatten();
}

TEST(ParameterMapTest, FlattensEntriesSortedByKey) {
    EXPECT_EQ("a=1;b=2;c=3", normalize("c=3;a=1;b=2"));
}

TEST(ParameterMapTest, SortsKeysByUnsignedByteValue) {
    // Uppercase before lowercase, a key before its extensions, bytes above 0x7f last.
    EXPECT_EQ("Z=1;preview=2;preview-size=3;\xc3\xa9=4",
              normalize("\xc3\xa9=4;preview-size=3;preview=2;Z=1"));
}

TEST(ParameterMapTest, RepeatedKeyKeepsLastValue) {
    EXPECT_EQ("a=3;b=2", normalize("a=1;b=2;a=3"));
    EXPECT_EQ("a=2;b=3", normalize("a=1;a=2;b=3"));
}

TEST(ParameterMapTest, ValueRunsToNextSemicolonAndMayContainEquals) {
    ParameterMap parameters("a=b=c;d=e");
    EXPECT_EQ("b=c", parameters.get("a"));
    EXPECT_EQ("a=b=c;d=e", parameters.flatten());
}

TEST(ParameterMapTest, DropsTrailingTextWithoutEquals) {
    EXPECT_EQ("a=1", normalize("a=1;junk"));
    EXPECT_EQ("a=1", normalize("a=1;"));
}

TEST(ParameterMapTest, TextWithoutEqualsJoinsTheNextKey) {
    ParameterMap parameters("junk;a=1");
    EXPECT_EQ("", parameters.get("a"));
    EXPECT_EQ("1", parameters.get("junk;a"));
    EXPECT_EQ("junk;a=1", parameters.flatten());
}

TEST(ParameterMapTest, EmptyEntryJoinsTheNextKey) {
    // The key after ";;" is ";a", which sorts before letters.
    EXPECT_EQ(";a=2;b=1", normalize("b=1;;a=2"));
}

TEST(ParameterMapTest, KeepsEmptyKeysAndValues) {
    EXPECT_EQ("=1;a=", normalize("a=;=1"));
}

TEST(ParameterMapTest, StringWithoutEqualsHasNoEntries) {
    EXPECT_EQ("", normalize(""));
    EXPECT_EQ("", normalize("junk"));
    EXPECT_EQ("", normalize(";;"));
}

TEST(ParameterMapTest, GetReadsUnsetAndEmptyValuesAsEmpty) {
    ParameterMap parameters("a=;b=2");
    EXPECT_EQ("", parameters.get("a"));
    EXPECT_EQ("", parameters.get("missing"));
    EXPECT_EQ("2", parameters.get("b"));
}

TEST(ParameterMapTest, SetAddsOrReplaces) {
    ParameterMap parameters("b=2");
    parameters.set("a", "1");
    parameters.set("b", "3");
    parameters.set("c", "");
    EXPECT_EQ("a=1;b=3;c=", parameters.flatten());
}

TEST(ParameterMapTest, SetIgnoresSeparatorsInKeyOrValue) {
    ParameterMap parameters("x=1");
    parameters.set("a=b", "1");
    parameters.set("c;d", "1");
    parameters.set("x", "1=2");
    parameters.set("x", "1;2");
    EXPECT_EQ("x=1", parameters.flatten());
}

}  // namespace
}  // namespace camera_wrapper
