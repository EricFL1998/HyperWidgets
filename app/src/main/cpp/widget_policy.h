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

struct CallSite {
    uintptr_t call;
    uint32_t feature;
    uint32_t instructions[6];
};

struct LauncherProfile {
    const char* version;
    uintptr_t boolean_slot;
    CallSite sites[5];
};

inline constexpr LauncherProfile kLauncherProfiles[] = {
    {"8.01.03.343", 0xf8cc38, {
        {0x708bcc, 0,            {0x91233021, 0xaa1303e0, 0x52800142, 0x941db709, 0x53082008, 0x7200001f}},
        {0x73d0b8, kMiuiWidget,  {0x91233021, 0x52800142, 0xaa0003fb, 0x941ce5ce, 0x53082008, 0x7200001f}},
        {0x73d148, kAutoScale,   {0x528001a2, 0x1a8813e8, 0xb90553e8, 0x941ce5aa, 0x52802028, 0xf0ffd6a1}},
        {0x73d178, kBlur,        {0xaa1b03e0, 0x12000108, 0x39156fe8, 0x941ce59e, 0x53082008, 0x7200001f}},
        {0x84e400, kMiuiWidget,  {0xf85e83a2, 0xf94002e0, 0xaa1503e1, 0x9418a0fc, 0x53082009, 0x52800048}},
    }},
    {"8.01.03.1032", 0xfd0420, {
        {0x72bff0, 0,            {0x9101d021, 0xaa1303e0, 0x52800142, 0x941e2aa8, 0x53082008, 0x7200001f}},
        {0x763cd4, kMiuiWidget,  {0x9101d021, 0x52800142, 0xaa0003fb, 0x941d4b6f, 0x53082008, 0x7200001f}},
        {0x763d60, kAutoScale,   {0x528001a2, 0x1a8813e8, 0xb9055be8, 0x941d4b4c, 0x52802028, 0xd0ffd5c1}},
        {0x763d90, kBlur,        {0xaa1b03e0, 0x12000108, 0x39158fe8, 0x941d4b40, 0x53082008, 0x7200001f}},
        {0x8776c0, kMiuiWidget,  {0xf85e83a2, 0xf94002e0, 0xaa1503e1, 0x9418fcf4, 0x53082009, 0x52800048}},
    }},
    {"8.01.03.1383", 0xff7d10, {
        {0x742318, 0,            {0x911e3421, 0xaa1303e0, 0x52800142, 0x941e67e2, 0x53082008, 0x7200001f}},
        {0x77af50, kMiuiWidget,  {0x911e3421, 0x52800142, 0xaa0003fb, 0x941d84d4, 0x53082008, 0x7200001f}},
        {0x77afdc, kAutoScale,   {0x528001a2, 0x1a8813e8, 0xb9055be8, 0x941d84b1, 0x52802028, 0xf0ffd521}},
        {0x77b00c, kBlur,        {0xaa1b03e0, 0x12000108, 0x39158fe8, 0x941d84a5, 0x53082008, 0x7200001f}},
        {0x891d80, kMiuiWidget,  {0xf85e83a2, 0xf94002e0, 0xaa1503e1, 0x94192948, 0x53082009, 0x52800048}},
    }},
    {"8.01.03.1052", 0xfd2f60, {
        {0x72de98, 0,            {0x910bf021, 0xaa1303e0, 0x52800142, 0x941e2cc2, 0x53082008, 0x7200001f}},
        {0x765cf4, kMiuiWidget,  {0x910bf021, 0x52800142, 0xaa0003fb, 0x941d4d2b, 0x53082008, 0x7200001f}},
        {0x765d80, kAutoScale,   {0x528001a2, 0x1a8813e8, 0xb9055be8, 0x941d4d08, 0x52802028, 0x90ffd5c1}},
        {0x765db0, kBlur,        {0xaa1b03e0, 0x12000108, 0x39158fe8, 0x941d4cfc, 0x53082008, 0x7200001f}},
        {0x879620, kMiuiWidget,  {0xf85e83a2, 0xf94002e0, 0xaa1503e1, 0x9418fee0, 0x53082009, 0x52800048}},
    }},
};

constexpr uint32_t FeatureAt(const LauncherProfile& profile, uintptr_t call, std::string_view key) {
    for (const auto& site : profile.sites) {
        if (site.call != call) continue;
        switch (site.feature) {
            case kMiuiWidget: return key == "miuiWidget" ? kMiuiWidget : 0;
            case kAutoScale: return key == "miuiAutoScale" ? kAutoScale : 0;
            case kBlur: return key == "supportBackgroundBlur" ? kBlur : 0;
            default: return 0;
        }
    }
    return 0;
}

constexpr uint64_t ResolveBoolean(uint32_t feature, uint32_t policy, uint64_t original) {
    if ((policy & ~kFeatureMask) != kPolicyVersion) return original;
    return (policy & feature) != 0 ? 0x100 : original;
}

}
