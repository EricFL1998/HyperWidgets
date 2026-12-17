#pragma once

#include <cstdint>
#include <string_view>

namespace widget {

inline constexpr std::string_view kPolicyKey = "com.louxuanchen.miuixwidget.policy";
inline constexpr uint32_t kPolicyVersion = 0x57550100;
inline constexpr uint32_t kBlur = 1;
inline constexpr uint32_t kAutoScale = 2;
inline constexpr uint32_t kMiuiWidget = 4;
inline constexpr uint32_t kFeatureMask = kBlur | kAutoScale | kMiuiWidget;

constexpr uint32_t FeatureAt(uintptr_t call, std::string_view key) {
    switch (call) {
        case 0x73d0b8:
        case 0x84e400:
            return key == "miuiWidget" ? kMiuiWidget : 0;
        case 0x73d148:
            return key == "miuiAutoScale" ? kAutoScale : 0;
        case 0x73d178:
            return key == "supportBackgroundBlur" ? kBlur : 0;
        default:
            return 0;
    }
}

constexpr uint64_t ResolveBoolean(uintptr_t call, std::string_view key,
                                  uint32_t policy, uint64_t original) {
    if ((policy & ~kFeatureMask) != kPolicyVersion) return original;
    return (policy & FeatureAt(call, key)) != 0 ? 0x100 : original;
}

}
