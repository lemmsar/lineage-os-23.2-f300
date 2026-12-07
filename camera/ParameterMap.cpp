/*
 * Copyright (C) 2026 The LineageOS Project
 *
 * SPDX-License-Identifier: Apache-2.0
 */

#include "ParameterMap.h"

namespace camera_wrapper {

ParameterMap::ParameterMap(const std::string &flattened) {
    size_t keyStart = 0;
    for (;;) {
        const size_t equals = flattened.find('=', keyStart);
        if (equals == std::string::npos)
            break;
        const std::string key = flattened.substr(keyStart, equals - keyStart);
        const size_t valueStart = equals + 1;
        const size_t semicolon = flattened.find(';', valueStart);
        if (semicolon == std::string::npos) {
            mValues[key] = flattened.substr(valueStart);
            break;
        }
        mValues[key] = flattened.substr(valueStart, semicolon - valueStart);
        keyStart = semicolon + 1;
    }
}

std::string ParameterMap::flatten() const {
    std::string flattened;
    const char *separator = "";
    for (const auto &[key, value] : mValues) {
        flattened += separator;
        flattened += key;
        flattened += '=';
        flattened += value;
        separator = ";";
    }
    return flattened;
}

std::string ParameterMap::get(const std::string &key) const {
    const auto entry = mValues.find(key);
    return entry == mValues.end() ? std::string() : entry->second;
}

void ParameterMap::set(const std::string &key, const std::string &value) {
    if (key.find_first_of("=;") != std::string::npos ||
            value.find_first_of("=;") != std::string::npos)
        return;
    mValues[key] = value;
}

}  // namespace camera_wrapper
