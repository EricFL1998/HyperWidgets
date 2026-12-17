#include "loaded_image.h"

#include <android/log.h>
#include <cstdio>
#include <cstring>
#include <sys/mman.h>
#include <unistd.h>

namespace {

bool Contains(uintptr_t start, size_t length, uintptr_t address, size_t bytes) {
    return address >= start && bytes <= length && address - start <= length - bytes;
}

struct ImageSearch {
    const char* name;
    unsigned matches = 0;
    LoadedImage image;
};

int VisitImage(dl_phdr_info* info, size_t, void* data) {
    auto& search = *static_cast<ImageSearch*>(data);
    if (info->dlpi_name == nullptr) return 0;
    const char* path = info->dlpi_name;
    const char* slash = std::strrchr(path, '/');
    if (std::strcmp(slash == nullptr ? path : slash + 1, search.name) != 0) return 0;
    search.image = {info->dlpi_addr, info->dlpi_phdr, info->dlpi_phnum};
    return ++search.matches > 1;
}

uintptr_t DynamicAddress(const LoadedImage& image, uintptr_t value) {
    return image.At(value, 1, PF_R) != nullptr ? value : image.base + value;
}

bool IsPrivateReadOnlyMapping(uintptr_t address, size_t bytes) {
    FILE* maps = std::fopen("/proc/self/maps", "re");
    if (maps == nullptr) return false;
    bool found = false;
    char line[1024];
    while (std::fgets(line, sizeof(line), maps) != nullptr) {
        unsigned long begin = 0;
        unsigned long end = 0;
        char permissions[5]{};
        if (std::sscanf(line, "%lx-%lx %4s", &begin, &end, permissions) != 3 || end < begin) continue;
        if (!Contains(begin, end - begin, address, bytes)) continue;
        found = std::strcmp(permissions, "r--p") == 0;
        break;
    }
    std::fclose(maps);
    return found;
}

}

bool FindLoadedImage(const char* name, LoadedImage& image) {
    ImageSearch search{name, 0, {}};
    dl_iterate_phdr(VisitImage, &search);
    if (search.matches != 1 || search.image.base == 0) return false;
    image = search.image;
    return true;
}

const void* LoadedImage::At(uintptr_t address, size_t bytes, uint32_t flags) const {
    for (size_t i = 0; i < count; ++i) {
        const auto& segment = headers[i];
        if (segment.p_type == PT_LOAD && (segment.p_flags & flags) == flags &&
            Contains(base + segment.p_vaddr, segment.p_memsz, address, bytes)) {
            return reinterpret_cast<const void*>(address);
        }
    }
    return nullptr;
}

bool LoadedImage::InRelro(const void* address) const {
    for (size_t i = 0; i < count; ++i) {
        const auto& segment = headers[i];
        if (segment.p_type == PT_GNU_RELRO &&
            Contains(base + segment.p_vaddr, segment.p_memsz,
                     reinterpret_cast<uintptr_t>(address), sizeof(void*))) return true;
    }
    return false;
}

void** LoadedImage::PltSlot(const char* name) const {
    const ElfW(Dyn)* entries = nullptr;
    size_t entry_count = 0;
    for (size_t i = 0; i < count; ++i) {
        const auto& segment = headers[i];
        if (segment.p_type != PT_DYNAMIC) continue;
        entries = static_cast<const ElfW(Dyn)*>(At(base + segment.p_vaddr, segment.p_memsz, PF_R));
        entry_count = segment.p_memsz / sizeof(*entries);
        break;
    }
    if (entries == nullptr) return nullptr;

    uintptr_t symbol_table = 0;
    uintptr_t string_table = 0;
    uintptr_t relocations = 0;
    size_t string_bytes = 0;
    size_t relocation_bytes = 0;
    size_t symbol_size = 0;
    long relocation_type = 0;
    for (size_t i = 0; i < entry_count && entries[i].d_tag != DT_NULL; ++i) {
        const auto& entry = entries[i];
        switch (entry.d_tag) {
            case DT_SYMTAB: symbol_table = DynamicAddress(*this, entry.d_un.d_ptr); break;
            case DT_STRTAB: string_table = DynamicAddress(*this, entry.d_un.d_ptr); break;
            case DT_JMPREL: relocations = DynamicAddress(*this, entry.d_un.d_ptr); break;
            case DT_STRSZ: string_bytes = entry.d_un.d_val; break;
            case DT_PLTRELSZ: relocation_bytes = entry.d_un.d_val; break;
            case DT_SYMENT: symbol_size = entry.d_un.d_val; break;
            case DT_PLTREL: relocation_type = entry.d_un.d_val; break;
        }
    }
    if (symbol_size != sizeof(ElfW(Sym)) || relocation_type != DT_RELA ||
        relocation_bytes == 0 || relocation_bytes % sizeof(ElfW(Rela)) != 0) return nullptr;
    const auto* strings = static_cast<const char*>(At(string_table, string_bytes, PF_R));
    const auto* rela = static_cast<const ElfW(Rela)*>(At(relocations, relocation_bytes, PF_R));
    if (strings == nullptr || rela == nullptr) return nullptr;
    const size_t name_length = std::strlen(name);
    void** slot = nullptr;
    for (size_t i = 0; i < relocation_bytes / sizeof(*rela); ++i) {
        if (ELF64_R_TYPE(rela[i].r_info) != R_AARCH64_JUMP_SLOT) continue;
        const auto index = ELF64_R_SYM(rela[i].r_info);
        const auto* symbol = static_cast<const ElfW(Sym)*>(At(symbol_table + index * symbol_size, symbol_size, PF_R));
        if (symbol == nullptr || symbol->st_name >= string_bytes) return nullptr;
        if (name_length >= string_bytes - symbol->st_name ||
            std::memcmp(strings + symbol->st_name, name, name_length + 1) != 0) continue;
        if (symbol->st_shndx != SHN_UNDEF || slot != nullptr) return nullptr;
        const uintptr_t address = base + rela[i].r_offset;
        if (address % alignof(void*) != 0 || At(address, sizeof(void*), PF_R | PF_W) == nullptr) return nullptr;
        slot = reinterpret_cast<void**>(address);
    }
    return slot;
}

size_t PageSize() {
    static const size_t result = static_cast<size_t>(getpagesize());
    return result;
}

uintptr_t PageStart(uintptr_t address) {
    return address - address % PageSize();
}

bool ReplaceRelroSlot(const LoadedImage& image, void** slot, void* original, void* replacement) {
    if (slot == nullptr || !image.InRelro(slot)) return false;
    const auto start = PageStart(reinterpret_cast<uintptr_t>(slot));
    if (!IsPrivateReadOnlyMapping(start, PageSize())) return false;
    auto* page = reinterpret_cast<void*>(start);
    if (mprotect(page, PageSize(), PROT_READ | PROT_WRITE) != 0) return false;
    const bool replaced = __atomic_compare_exchange_n(slot, &original, replacement, false,
                                                       __ATOMIC_ACQ_REL, __ATOMIC_ACQUIRE);
    if (mprotect(page, PageSize(), PROT_READ) == 0) return replaced;

    if (replaced) __atomic_store_n(slot, original, __ATOMIC_RELEASE);
    if (mprotect(page, PageSize(), PROT_READ) != 0) {
        __android_log_print(ANDROID_LOG_ERROR, "HyosWidget", "RELRO protection could not be restored");
    }
    return false;
}
