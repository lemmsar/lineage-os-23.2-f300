/*
 * Copyright (C) 2026 The LineageOS Project
 *
 * SPDX-License-Identifier: Apache-2.0
 */

#pragma once

#include <map>
#include <string>

namespace camera_wrapper {

// Camera parameters in their HALv1 string form, "key=value;key=value".
//
// Parsing and flattening match android::CameraParameters, through which the app side and the
// vendor HAL read the string: entries come out sorted by key, a repeated key keeps its last
// value, and text after the last ';' that has no '=' is dropped.
class ParameterMap {
  public:
    explicit ParameterMap(const std::string &flattened);

    std::string flatten() const;

    // "" for a key that is unset or set to "": CameraParameters::get returns NULL for both.
    std::string get(const std::string &key) const;

    // Ignores a key or value that contains '=' or ';', as CameraParameters::set does: the entry
    // would split when the string is parsed again.
    void set(const std::string &key, const std::string &value);

  private:
    // std::string compares bytes as unsigned char, as the strcmp order of CameraParameters does.
    std::map<std::string, std::string> mValues;
};

}  // namespace camera_wrapper
