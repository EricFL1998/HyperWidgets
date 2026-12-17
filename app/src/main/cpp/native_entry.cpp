#include "loaded_image.h"
#include "widget_policy.h"

#include <android/log.h>
#include <atomic>
#include <cerrno>
#include <cstring>
#include <dlfcn.h>
#include <fcntl.h>
#include <pthread.h>
#include <sys/mman.h>
#include <unistd.h>

namespace {

struct NativeAPIEntries {
    uint32_t version;
    int (*hook)(void*, void*, void**);
    int (*unhook)(void*);
};
using LibraryLoaded = void (*)(const char*, void*);
using BundleGetter = uint64_t (*)(const void*, const char*, size_t);
using Madvise = int (*)(void*, size_t, int);

constexpr char kLogTag[] = "HyosWidget";
constexpr char kLauncher[] = "libapp_launcher.so";
constexpr char kRuntime[] = "libhyper_os_flutter.so";
constexpr char kBundleSchema[] = "libhyper_os_schema_public.so";
constexpr char kSpawner[] = "/system_ext/bin/hyos_spawner";
constexpr char kLauncherProcess[] = "com.miui.home";

struct CallSite {
    uintptr_t call;
    uint32_t instructions[6];
};

constexpr CallSite kCallSites[] = {
    {0x708bcc, {0x91233021, 0xaa1303e0, 0x52800142, 0x941db709, 0x53082008, 0x7200001f}},
    {0x73d0b8, {0x91233021, 0x52800142, 0xaa0003fb, 0x941ce5ce, 0x53082008, 0x7200001f}},
    {0x73d148, {0x528001a2, 0x1a8813e8, 0xb90553e8, 0x941ce5aa, 0x52802028, 0xf0ffd6a1}},
    {0x73d178, {0xaa1b03e0, 0x12000108, 0x39156fe8, 0x941ce59e, 0x53082008, 0x7200001f}},
    {0x84e400, {0xf85e83a2, 0xf94002e0, 0xaa1503e1, 0x9418a0fc, 0x53082009, 0x52800048}},
};

pthread_mutex_t install_lock = PTHREAD_MUTEX_INITIALIZER;
bool attempted = false;
uintptr_t launcher_base = 0;
uintptr_t guarded_pages[2]{};
std::atomic<BundleGetter> original_get_boolean{nullptr};
BundleGetter get_i32 = nullptr;
std::atomic<Madvise> original_madvise{nullptr};
std::atomic<bool> launcher_hook_active{false};
std::atomic<bool> guard_active{false};
std::atomic_flag policy_seen = ATOMIC_FLAG_INIT;
std::atomic<unsigned> policy_reads_logged{0};

const char* BaseName(const char* path) {
    const char* slash = std::strrchr(path, '/');
    return slash == nullptr ? path : slash + 1;
}

bool IsHyosSpawner() {
    char path[sizeof(kSpawner)]{};
    const auto size = readlink("/proc/self/exe", path, sizeof(path));
    return size == sizeof(kSpawner) - 1 && std::memcmp(path, kSpawner, size) == 0;
}

bool IsLauncherProcess() {
    const int fd = open("/proc/self/cmdline", O_RDONLY | O_CLOEXEC);
    if (fd < 0) return false;
    char name[sizeof(kLauncherProcess)]{};
    ssize_t size;
    do {
        size = read(fd, name, sizeof(name));
    } while (size < 0 && errno == EINTR);
    close(fd);
    return size == sizeof(name) && std::memcmp(name, kLauncherProcess, sizeof(name)) == 0;
}

bool MatchesLauncherProfile(const LoadedImage& image) {
    for (const auto& site : kCallSites) {
        const auto* code = image.At(image.base + site.call - 12, sizeof(site.instructions), PF_R | PF_X);
        if (code == nullptr || std::memcmp(code, site.instructions, sizeof(site.instructions)) != 0) return false;
    }
    return true;
}

void* ReadSlot(void** slot) {
    return slot == nullptr ? nullptr : __atomic_load_n(slot, __ATOMIC_ACQUIRE);
}

bool BelongsTo(const void* pointer, const char* library) {
    Dl_info owner{};
    return pointer != nullptr && dladdr(pointer, &owner) != 0 && owner.dli_fname != nullptr &&
           std::strcmp(BaseName(owner.dli_fname), library) == 0;
}

int PreserveRelro(void* address, size_t length, int advice) {
    const auto next = original_madvise.load(std::memory_order_acquire);
    const auto begin = reinterpret_cast<uintptr_t>(address);
    if (!guard_active.load(std::memory_order_acquire) || advice != MADV_DONTNEED || length == 0 ||
        begin != PageStart(begin) || length > UINTPTR_MAX - begin) {
        return next(address, length, advice);
    }
    const auto end = begin + length;
    auto cursor = begin;
    for (const auto page : guarded_pages) {
        if (page < cursor || page >= end) continue;
        if (page > cursor && next(reinterpret_cast<void*>(cursor), page - cursor, advice) != 0) {
            return -1;
        }
        cursor = page + PageSize();
    }
    if (cursor >= end) return 0;
    return next(reinterpret_cast<void*>(cursor), end - cursor, advice);
}

__attribute__((noinline)) uint64_t ReadWidgetBoolean(const void* bundle, const char* name, size_t length) {
    const auto next = original_get_boolean.load(std::memory_order_acquire);
    const uint64_t original = next(bundle, name, length);
    if (!launcher_hook_active.load(std::memory_order_acquire) || bundle == nullptr || name == nullptr) return original;
    if ((original & 0x101) == 0x100) return original;
    const auto caller = reinterpret_cast<uintptr_t>(
        __builtin_extract_return_addr(__builtin_return_address(0)));
    if (caller < launcher_base + 4 || (length != 10 && length != 13 && length != 21)) return original;
    const auto call = caller - launcher_base - 4;
    const std::string_view key{name, length};
    if (widget::FeatureAt(call, key) == 0) return original;

    const uint64_t raw_policy = get_i32(bundle, widget::kPolicyKey.data(), widget::kPolicyKey.size());
    const auto policy = (raw_policy & 1) == 0 ? static_cast<uint32_t>(raw_policy >> 32) : 0;
    const bool received = (policy & ~widget::kFeatureMask) == widget::kPolicyVersion;
    if (received && !policy_seen.test_and_set(std::memory_order_relaxed)) {
        __android_log_print(ANDROID_LOG_INFO, kLogTag, "Launcher received widget policy from the bridge");
    }
    const auto result = widget::ResolveBoolean(call, key, policy, original);
    if (policy_reads_logged.load(std::memory_order_relaxed) < 24 &&
        policy_reads_logged.fetch_add(1, std::memory_order_relaxed) < 24) {
        __android_log_print(ANDROID_LOG_INFO, kLogTag,
                            "Widget capability %.*s at %zx: policy=%u flags=%u changed=%u",
                            static_cast<int>(length), name, static_cast<size_t>(call),
                            static_cast<unsigned>(received), policy & widget::kFeatureMask,
                            static_cast<unsigned>(result != original));
    }
    return result;
}

bool InstallHooks(const LoadedImage& image, const LoadedImage& runtime) {
    if (!MatchesLauncherProfile(image)) {
        __android_log_print(ANDROID_LOG_WARN, kLogTag, "Unrecognized launcher widget call sites");
        return false;
    }
    auto** boolean_slot = image.PltSlot("Bundle_get_boolean");
    auto* boolean_getter = ReadSlot(boolean_slot);
    auto* int_getter = ReadSlot(image.PltSlot("Bundle_get_i32"));
    if (reinterpret_cast<uintptr_t>(boolean_slot) != image.base + 0xf8cc38 ||
        !image.InRelro(boolean_slot) || !BelongsTo(boolean_getter, kBundleSchema) ||
        !BelongsTo(int_getter, kBundleSchema)) {
        __android_log_print(ANDROID_LOG_WARN, kLogTag, "Launcher Bundle bindings do not match the profile");
        return false;
    }
    auto** madvise_slot = runtime.PltSlot("madvise");
    auto* madvise = ReadSlot(madvise_slot);
    Dl_info owner{};
    if (madvise == nullptr || dladdr(madvise, &owner) == 0 || !runtime.InRelro(madvise_slot)) {
        __android_log_print(ANDROID_LOG_WARN, kLogTag, "Runtime discard guard could not be resolved");
        return false;
    }

    launcher_base = image.base;
    original_get_boolean = reinterpret_cast<BundleGetter>(boolean_getter);
    get_i32 = reinterpret_cast<BundleGetter>(int_getter);
    original_madvise = reinterpret_cast<Madvise>(madvise);
    const auto guard_page = PageStart(reinterpret_cast<uintptr_t>(madvise_slot));
    const auto widget_page = PageStart(reinterpret_cast<uintptr_t>(boolean_slot));
    guarded_pages[0] = guard_page < widget_page ? guard_page : widget_page;
    guarded_pages[1] = guard_page < widget_page ? widget_page : guard_page;

    auto* guard = reinterpret_cast<void*>(PreserveRelro);
    guard_active.store(true, std::memory_order_release);
    if (!ReplaceRelroSlot(runtime, madvise_slot, madvise, guard)) {
        guard_active.store(false, std::memory_order_release);
        __android_log_print(ANDROID_LOG_WARN, kLogTag, "Runtime discard guard could not be installed");
        return false;
    }
    if (!ReplaceRelroSlot(image, boolean_slot, boolean_getter, reinterpret_cast<void*>(ReadWidgetBoolean))) {
        guard_active.store(false, std::memory_order_release);
        ReplaceRelroSlot(runtime, madvise_slot, guard, madvise);
        __android_log_print(ANDROID_LOG_WARN, kLogTag, "Launcher widget hook could not be installed");
        return false;
    }
    launcher_hook_active.store(true, std::memory_order_release);
    return true;
}

void TryInstall() {
    if (!IsLauncherProcess()) return;
    pthread_mutex_lock(&install_lock);
    LoadedImage image;
    LoadedImage runtime;
    if (!attempted && FindLoadedImage(kLauncher, image) && FindLoadedImage(kRuntime, runtime)) {
        attempted = true;
        if (InstallHooks(image, runtime)) {
            __android_log_print(ANDROID_LOG_INFO, kLogTag, "Launcher widget native hook installed");
        }
    }
    pthread_mutex_unlock(&install_lock);
}

void OnLibraryLoaded(const char* name, void* handle) {
    if (name == nullptr || handle == nullptr) return;
    const char* base_name = BaseName(name);
    if (std::strcmp(base_name, kLauncher) == 0 || std::strcmp(base_name, kRuntime) == 0) TryInstall();
}

}

extern "C" __attribute__((visibility("default")))
LibraryLoaded native_init(const NativeAPIEntries* entries) {
    if (entries == nullptr || entries->hook == nullptr || entries->unhook == nullptr || !IsHyosSpawner()) {
        return nullptr;
    }
    TryInstall();
    return OnLibraryLoaded;
}
