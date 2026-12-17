#pragma once

#include <cstddef>
#include <cstdint>
#include <link.h>

struct LoadedImage {
    uintptr_t base = 0;
    const ElfW(Phdr)* headers = nullptr;
    size_t count = 0;

    const void* At(uintptr_t address, size_t bytes, uint32_t flags) const;
    void** PltSlot(const char* name) const;
    bool InRelro(const void* address) const;
};

bool FindLoadedImage(const char* name, LoadedImage& image);
bool ReplaceRelroSlot(const LoadedImage& image, void** slot, void* original, void* replacement);
uintptr_t PageStart(uintptr_t address);
size_t PageSize();
