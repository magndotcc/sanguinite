// Counts the allocations of a running program by where they are made. Build: cc -O2 -fno-omit-frame-pointer -shared -fPIC
// -o allocs.so allocs.c. Run: BLOOD_RT_NOCACHE=1 ALLOCS=out.txt LD_PRELOAD=./allocs.so PROGRAM (the first turns off Blood's
// own store of freed memory, which would hide most of them). SIGUSR2 starts counting, the next one writes ALLOCS:
// a line per place, `count bytes address address ...`, the caller first, as the program file's own addresses.
#define _GNU_SOURCE
#include <fcntl.h>
#include <link.h>
#include <signal.h>
#include <stdatomic.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <unistd.h>

extern void *__libc_malloc(size_t), *__libc_calloc(size_t, size_t), *__libc_realloc(void *, size_t);
enum { DEPTH = 12, SLOTS = 1 << 16 };
static struct { _Atomic uint64_t key; atomic_ulong count, bytes; uint64_t at[DEPTH]; } slots[SLOTS];
static atomic_int on; static uint64_t base, end;

static __attribute__((noinline)) void note(size_t size, uint64_t *fp) {
    uint64_t at[DEPTH] = {0}, key = 1469598103934665603ull; int n = 0;
    while (n < DEPTH && fp && !((uint64_t)fp & 7)) {
        uint64_t ret = fp[1], *up = (uint64_t *)fp[0];
        if (ret >= base && ret < end) { at[n++] = ret - base; key = (key ^ ret) * 1099511628211ull; }
        if ((uint64_t)up - (uint64_t)fp - 1 >= 1 << 20) break; // also when it lies below, or is no address at all
        fp = up;
    }
    key |= 1;
    for (uint64_t i = key >> 20, k = 0; k < SLOTS; i++, k++) {
        uint64_t none = 0; typeof(slots[0]) *s = &slots[i % SLOTS];
        if (atomic_compare_exchange_strong(&s->key, &none, key)) memcpy(s->at, at, sizeof at);
        else if (none != key) continue;
        s->count++; s->bytes += size; return;
    }
}
static void toggle(int sig) {
    (void)sig;
    if (!atomic_exchange(&on, 1)) return;
    atomic_store(&on, 0);
    int f = open(getenv("ALLOCS") ? getenv("ALLOCS") : "allocs.txt", O_CREAT | O_WRONLY | O_TRUNC, 0644);
    for (int i = 0; i < SLOTS; i++) if (slots[i].key) {
        char line[512]; int n = snprintf(line, sizeof line, "%lu %lu", (unsigned long)slots[i].count, (unsigned long)slots[i].bytes);
        for (int k = 0; k < DEPTH && slots[i].at[k]; k++) n += snprintf(line + n, sizeof line - n, " %lx", slots[i].at[k]);
        line[n++] = '\n'; if (write(f, line, n) != n) break;
    }
    close(f); memset(slots, 0, sizeof slots);
}
static int first(struct dl_phdr_info *i, size_t n, void *d) {
    (void)n; (void)d; base = i->dlpi_addr; end = base;
    for (int k = 0; k < i->dlpi_phnum; k++) { uint64_t e = base + i->dlpi_phdr[k].p_vaddr + i->dlpi_phdr[k].p_memsz; if (i->dlpi_phdr[k].p_type == PT_LOAD && e > end) end = e; }
    return 1;
}
__attribute__((constructor)) static void start(void) { dl_iterate_phdr(first, 0); signal(SIGUSR2, toggle); }

#define NOTE(size) if (atomic_load_explicit(&on, memory_order_relaxed)) note(size, __builtin_frame_address(0))
void *malloc(size_t n) { NOTE(n); return __libc_malloc(n); }
void *calloc(size_t a, size_t b) { NOTE(a * b); return __libc_calloc(a, b); }
void *realloc(void *p, size_t n) { NOTE(n); return __libc_realloc(p, n); }
