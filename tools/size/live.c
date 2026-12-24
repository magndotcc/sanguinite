// What is in memory when a running program needs the most of it. Build as allocs.c; run: LIVE=out.txt LD_PRELOAD=./live.so PROGRAM.
// Takes one allocation in every 32 KB with its callers, forgets it when it is freed, and writes LIVE anew whenever the
// resident size has grown 2 % past the last time: `rss KB`, then `bytes address address ...` a line, as allocs.c does.
// Bytes are estimates (each sample stands for 32 KB or its own size). Memory Blood keeps for reuse after a free counts as in use.
#define _GNU_SOURCE
#include <fcntl.h>
#include <link.h>
#include <pthread.h>
#include <stdatomic.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <unistd.h>

extern void *__libc_malloc(size_t), *__libc_calloc(size_t, size_t), *__libc_realloc(void *, size_t), *__libc_memalign(size_t, size_t);
extern void __libc_free(void *);
enum { DEPTH = 14, SLOTS = 1 << 20, EVERY = 32768, PROBE = 16 };
static struct { _Atomic uint64_t ptr; uint64_t weight, at[DEPTH]; } live[SLOTS];
static uint64_t base, end; static atomic_ulong lost; static __thread long left = EVERY; static __thread uint32_t dice;

static uint64_t slot_of(uint64_t p) { return (p >> 4) * 11400714819323198485ull >> 44; }
static __attribute__((noinline)) void *keep(void *p, size_t size, uint64_t *fp) {
    if (!p) return p;
    // The next one after a random distance, so that a repeating pattern of sizes is not seen askew.
    dice = dice * 1664525 + 1013904223 + (uint32_t)(uintptr_t)&dice; left = EVERY / 2 + dice % EVERY;
    uint64_t at[DEPTH] = {0}; int n = 0;
    while (n < DEPTH && fp && !((uint64_t)fp & 7)) {
        uint64_t ret = fp[1], *up = (uint64_t *)fp[0];
        if (ret >= base && ret < end) at[n++] = ret - base;
        if ((uint64_t)up - (uint64_t)fp - 1 >= 1 << 20) break; // also when it lies below, or is no address at all
        fp = up;
    }
    for (int k = 0; k < PROBE; k++) {
        typeof(live[0]) *s = &live[(slot_of((uint64_t)p) + k) % SLOTS]; uint64_t none = 0;
        if (!atomic_compare_exchange_strong(&s->ptr, &none, 1)) continue;
        memcpy(s->at, at, sizeof at); s->weight = size > EVERY ? size : EVERY; atomic_store(&s->ptr, (uint64_t)p); return p;
    }
    lost++; return p;
}
static void drop(void *p) {
    if (!p) return;
    for (int k = 0; k < PROBE; k++) {
        typeof(live[0]) *s = &live[(slot_of((uint64_t)p) + k) % SLOTS];
        if (atomic_load_explicit(&s->ptr, memory_order_relaxed) == (uint64_t)p) { atomic_store(&s->ptr, 0); return; }
    }
}
static long resident(void) {
    char b[128] = {0}; int f = open("/proc/self/statm", O_RDONLY); long all = 0, r = 0; if (read(f, b, sizeof b - 1) > 0) sscanf(b, "%ld %ld", &all, &r); close(f); return r * 4;
}
static void *watch(void *x) {
    (void)x; long top = 0;
    for (;;) {
        usleep(20000); long r = resident(); if (r < top + top / 50) continue;
        top = r; char name[512]; snprintf(name, sizeof name, "%s.new", getenv("LIVE") ? getenv("LIVE") : "live.txt");
        FILE *f = fopen(name, "w"); if (!f) continue;
        fprintf(f, "rss %ld lost %lu\n", r, (unsigned long)lost);
        for (int i = 0; i < SLOTS; i++) if (atomic_load(&live[i].ptr) > 1) {
            fprintf(f, "%lu", (unsigned long)live[i].weight);
            for (int k = 0; k < DEPTH && live[i].at[k]; k++) fprintf(f, " %lx", (unsigned long)live[i].at[k]);
            fputc('\n', f);
        }
        fclose(f); char to[512]; snprintf(to, sizeof to, "%.*s", (int)strlen(name) - 4, name); rename(name, to);
    }
    return 0;
}
static int first(struct dl_phdr_info *i, size_t n, void *d) {
    (void)n; (void)d; base = i->dlpi_addr; end = base;
    for (int k = 0; k < i->dlpi_phnum; k++) { uint64_t e = base + i->dlpi_phdr[k].p_vaddr + i->dlpi_phdr[k].p_memsz; if (i->dlpi_phdr[k].p_type == PT_LOAD && e > end) end = e; }
    return 1;
}
__attribute__((constructor)) static void start(void) { dl_iterate_phdr(first, 0); pthread_t t; pthread_create(&t, 0, watch, 0); }

#define TAKE(p, n) ({ void *q_ = (p); (left -= (long)(n)) < 0 ? keep(q_, n, __builtin_frame_address(0)) : q_; })
void *malloc(size_t n) { return TAKE(__libc_malloc(n), n); }
void *calloc(size_t a, size_t b) { return TAKE(__libc_calloc(a, b), a * b); }
void *realloc(void *p, size_t n) { drop(p); return TAKE(__libc_realloc(p, n), n); }
void *aligned_alloc(size_t a, size_t n) { return TAKE(__libc_memalign(a, n), n); }
int posix_memalign(void **p, size_t a, size_t n) { *p = TAKE(__libc_memalign(a, n), n); return *p ? 0 : 12; }
void free(void *p) { drop(p); __libc_free(p); }
