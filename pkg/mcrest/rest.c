/* What is loaded at the start lies in one stretch of memory. While nobody plays, it is written to a file without a name and
   mapped from it over its own place, so that the system can take the pages back and fetch them again when they're read.

   The mapping is private and writable: whoever writes to a page, the kernel too, gets a page of their own, as always. A page
   is let go only while it is the same as in the file. Nothing here depends on what is in the stretch.

   Until `mcrest_open` the allocator below is libc's, with one comparison more for each `free`. x86-64 on Linux with glibc;
   elsewhere all of it says no. */
#define _GNU_SOURCE
#include <stddef.h>
#include <stdint.h>

/* What a step came to. */
enum { OK = 0, OFF = 1, FAILED = 2, SLOW = 3 };
/* The steps, for tests that make one fail. */
enum { S_RESERVE = 1, S_OPEN, S_WRITE, S_SYNC, S_VIEW, S_PROTECT, S_LOOK, S_MAP, S_LET_GO, S_FETCH, S_SLOW = 12 };

#if defined(__linux__) && defined(__x86_64__) && defined(__GLIBC__)
#include <dlfcn.h>
#include <errno.h>
#include <fcntl.h>
#include <sched.h>
#include <signal.h>
#include <stdatomic.h>
#include <stdlib.h>
#include <string.h>
#include <sys/mman.h>
#include <sys/resource.h>
#include <sys/syscall.h>
#include <time.h>
#include <unistd.h>

#ifndef MADV_POPULATE_WRITE
#define MADV_POPULATE_WRITE 23
#endif

extern void *__libc_malloc(size_t), *__libc_calloc(size_t, size_t), *__libc_realloc(void *, size_t);
extern void __libc_free(void *);

#define PAGE 4096ull
#define SPACE (512ull << 20)
#define PAGES (SPACE / PAGE)
enum { PIECE = 64, HEAD = 16 };

/* libc's, or those of a tool that was loaded before it. */
static void *(*next_malloc)(size_t) = __libc_malloc, *(*next_calloc)(size_t, size_t) = __libc_calloc, *(*next_realloc)(void *, size_t) = __libc_realloc;
static void (*next_free)(void *) = __libc_free;
__attribute__((constructor)) static void find_next(void) {
    void *m = dlsym(RTLD_NEXT, "malloc"), *c = dlsym(RTLD_NEXT, "calloc"), *r = dlsym(RTLD_NEXT, "realloc"), *f = dlsym(RTLD_NEXT, "free");
    if (m && c && r && f) { next_malloc = m; next_calloc = c; next_realloc = r; next_free = f; }
}

/* An address no block is near, until there is a stretch. */
static uint64_t base = 1ull << 63, top;
static atomic_int loading;
/* Threads that talk to the network take no part: the kernel writes into their buffers at any time. */
static __thread int apart;
static atomic_flag lock = ATOMIC_FLAG_INIT;
static uint64_t freed[512];
/* A bit for each 16 bytes: a block that was freed starts there. */
static _Atomic uint8_t *gone;
static _Atomic uint64_t late;
static int fail_at;

static int fails(int step) { return fail_at == step; }
static void take(void) { while (atomic_flag_test_and_set_explicit(&lock, memory_order_acquire)) __builtin_ia32_pause(); }
static void give(void) { atomic_flag_clear_explicit(&lock, memory_order_release); }
static inline int ours(const void *p) { return (uint64_t)p - base < SPACE; }

/* A block is 8 bytes with its size, 8 with what was asked for, and the room. Sizes go in steps of 16 up to 1 KB, then in
   eight steps for each doubling. */
static uint64_t sized(uint64_t n, unsigned *class) {
    if (n <= 1024) { n = (n + 15) & ~15ull; *class = (unsigned)(n >> 4); return n; }
    unsigned b = 63 - (unsigned)__builtin_clzll(n - 1);
    uint64_t step = 1ull << (b - 3), k = (n + step - 1) / step;
    *class = 64 + (b - 10) * 8 + (unsigned)(k - 8);
    return k * step;
}

static void mark(uint64_t block, int is_gone) {
    uint64_t bit = (block - base) >> 4;
    if (is_gone) atomic_fetch_or_explicit(&gone[bit >> 3], (uint8_t)(1u << (bit & 7)), memory_order_relaxed);
    else atomic_fetch_and_explicit(&gone[bit >> 3], (uint8_t)~(1u << (bit & 7)), memory_order_relaxed);
}
static int is_gone(uint64_t block) { uint64_t bit = (block - base) >> 4; return atomic_load_explicit(&gone[bit >> 3], memory_order_relaxed) >> (bit & 7) & 1; }

static void *from_stretch(size_t want) {
    if (want > SPACE / 4) return 0;
    unsigned class;
    uint64_t n = sized(want + HEAD, &class);
    take();
    uint64_t block = freed[class];
    if (block) { freed[class] = *(uint64_t *)(block + HEAD); mark(block, 0); }
    else if (top + n <= base + SPACE) { block = top; top += n; }
    give();
    if (!block) return 0;
    ((uint64_t *)block)[0] = n;
    ((uint64_t *)block)[1] = want;
    return (void *)(block + HEAD);
}

static void to_stretch(void *p) {
    uint64_t block = (uint64_t)p - HEAD;
    if (!atomic_load_explicit(&loading, memory_order_acquire)) {
        /* Its page may be the file's by now, so it isn't touched. `mcrest_sweep` finds it. */
        mark(block, 1);
        atomic_fetch_add_explicit(&late, 1, memory_order_relaxed);
        return;
    }
    unsigned class;
    sized(((uint64_t *)block)[0], &class);
    take();
    mark(block, 1);
    *(uint64_t *)p = freed[class];
    freed[class] = block;
    give();
}

static inline int here(void) { return __builtin_expect(atomic_load_explicit(&loading, memory_order_relaxed), 0) && !apart; }

void *malloc(size_t n) {
    if (here()) { void *p = from_stretch(n); if (p) return p; }
    return next_malloc(n);
}
void *calloc(size_t a, size_t b) {
    size_t n;
    if (here() && !__builtin_mul_overflow(a, b, &n)) { void *p = from_stretch(n); if (p) return memset(p, 0, n); }
    return next_calloc(a, b);
}
void free(void *p) {
    if (__builtin_expect(ours(p), 0)) to_stretch(p);
    else next_free(p);
}
void *realloc(void *p, size_t n) {
    if (!p) return malloc(n);
    if (__builtin_expect(!ours(p), 1)) return next_realloc(p, n);
    if (!n) { free(p); return 0; }
    uint64_t *head = (uint64_t *)((uint64_t)p - HEAD), room = head[0] - HEAD, had = head[1];
    /* What shrinks to less than half moves, so that a table is as large as it says. */
    if (n <= room && n >= room / 2) { head[1] = n; return p; }
    void *q = malloc(n);
    if (!q) return 0;
    memcpy(q, p, had < n ? had : n);
    free(p);
    return q;
}
size_t malloc_usable_size(void *p) {
    static size_t (*next)(void *);
    if (!p) return 0;
    if (ours(p)) return *(uint64_t *)((uint64_t)p - HEAD) - HEAD;
    if (!next) next = dlsym(RTLD_NEXT, "malloc_usable_size");
    return next ? next(p) : 0;
}

/* While a piece is compared and let go, nobody may write to it. Who tries waits here, and then does it again. */
static atomic_int held;
static struct sigaction before_segv, before_bus;
static void hand_on(struct sigaction *b, int s, siginfo_t *i, void *u) {
    if (b->sa_flags & SA_SIGINFO) b->sa_sigaction(s, i, u);
    else if (b->sa_handler == SIG_DFL || b->sa_handler == SIG_IGN) signal(s, SIG_DFL);
    else b->sa_handler(s);
}
static void wrote(int s, siginfo_t *i, void *u) {
    if ((uint64_t)i->si_addr - base < SPACE && i->si_code == SEGV_ACCERR) {
        int e = errno;
        while (atomic_load(&held)) sched_yield();
        errno = e;
        return;
    }
    hand_on(&before_segv, s, i, u);
}
__attribute__((noreturn)) void mcrest_end(void) {
    static const char line[] = "The disk doesn't give back what was put aside while nobody played (idle-memory-to-disk). The world was saved before that. Ending.\n";
    syscall(SYS_write, 2, line, sizeof line - 1);
    for (;;) syscall(SYS_exit_group, 74);
}
/* The disk gives a page no longer. What the server had to save was saved before the pages went (see `bmc`). */
static void lost(int s, siginfo_t *i, void *u) {
    if ((uint64_t)i->si_addr - base < SPACE) {
        mcrest_end();
    }
    hand_on(&before_bus, s, i, u);
}

/* What the last of each took, in microseconds; how many pages the last fetch read from the disk, and how many stayed. */
enum { F_WRITE, F_SYNC, F_READ, F_MAP, F_HELD, F_LET_GO, F_FETCH, F_FAULTS, F_KEPT, FACTS };
static uint64_t facts_[FACTS];
static uint64_t now_us(void) { struct timespec t; clock_gettime(CLOCK_MONOTONIC, &t); return (uint64_t)t.tv_sec * 1000000 + (uint64_t)t.tv_nsec / 1000; }
static uint64_t disk_faults(void) { struct rusage u; return getrusage(RUSAGE_THREAD, &u) ? 0 : (uint64_t)u.ru_majflt; }
void mcrest_facts(uint64_t *out, size_t len) { for (size_t i = 0; i < len; i++) out[i] = i < FACTS ? facts_[i] : 0; }

static uint64_t pages;
static int file = -1, look = -1;
static char *view;
/* 1: nothing in it is used. */
static uint8_t *empty;
/* After a failure in the middle nothing is tried again: all pages are the program's own by then, or `mcrest_fetch` says no. */
static int given_up;

/* Makes the stretch; from now on until `mcrest_loaded` everything allocated lies in it. */
int mcrest_open(void) {
    if (base != 1ull << 63) return FAILED;
    void *g = mmap(0, SPACE >> 7, PROT_READ | PROT_WRITE, MAP_PRIVATE | MAP_ANONYMOUS | MAP_NORESERVE, -1, 0);
    void *e = mmap(0, PAGES, PROT_READ | PROT_WRITE, MAP_PRIVATE | MAP_ANONYMOUS | MAP_NORESERVE, -1, 0);
    void *b = fails(S_RESERVE) ? MAP_FAILED : mmap(0, SPACE, PROT_READ | PROT_WRITE, MAP_PRIVATE | MAP_ANONYMOUS | MAP_NORESERVE, -1, 0);
    if (g == MAP_FAILED || e == MAP_FAILED || b == MAP_FAILED) return FAILED;
    gone = g;
    empty = e;
    top = (uint64_t)b;
    base = (uint64_t)b;
    atomic_store_explicit(&loading, 1, memory_order_release);
    return OK;
}

void mcrest_apart(int32_t on) { apart = on; }

/* Finds the pages in which every block was freed and gives them back. How many pages are in use. Only one thread at a time
   may call this and what follows. */
uint64_t mcrest_sweep(void) {
    if (base == 1ull << 63) return 0;
    pages = (top - base + PAGE - 1) / PAGE;
    uint64_t used = 0, from = 0;
    /* `from`: where the freed blocks before this one began. */
    for (uint64_t at = base; at <= top;) {
        int end = at == top, dead = !end && is_gone(at);
        if (dead && !from) from = at;
        if (!dead && from) {
            /* The first freed block's own size stays readable, so that the next sweep gets past it. */
            uint64_t a = (from + 8 + PAGE - 1) / PAGE, b = at / PAGE;
            if (from + 8 <= a * PAGE && a < b) {
                uint64_t len = at - from;
                /* One block instead of many: they are never used again. */
                if (*(uint64_t *)from != len) *(uint64_t *)from = len;
                for (uint64_t k = a; k < b; k++) empty[k - base / PAGE] = 1;
                madvise((void *)(a * PAGE), (b - a) * PAGE, MADV_DONTNEED);
            }
            from = 0;
        }
        if (end) break;
        at += *(uint64_t *)at;
    }
    for (uint64_t k = 0; k < pages; k++) used += !empty[k];
    return used;
}

/* Loading is over. */
uint64_t mcrest_loaded(void) {
    if (!atomic_exchange(&loading, 0)) return 0;
    take(); /* nobody is in between */
    memset(freed, 0, sizeof freed);
    give();
    return mcrest_sweep();
}

static int put(uint64_t from, uint64_t to) {
    uint64_t at = from * PAGE, end = to * PAGE;
    while (at < end) {
        ssize_t n = fails(S_WRITE) ? -1 : pwrite(file, (void *)(base + at), end - at, (off_t)at);
        if (n < 0 && errno == EINTR && !fails(S_WRITE)) continue;
        if (n <= 0) return 0;
        at += (uint64_t)n;
    }
    return 1;
}
static void forget_file(void) {
    if (view) munmap(view, pages * PAGE);
    if (file >= 0) close(file);
    if (look >= 0) close(look);
    view = 0;
    file = look = -1;
}
static uint64_t run_of(uint64_t i) {
    uint64_t j = i;
    while (j < pages && empty[j] == empty[i]) j++;
    return j;
}
static int same(uint64_t k) { return !memcmp((void *)(base + k * PAGE), view + k * PAGE, PAGE); }
static int hold(uint64_t i, uint64_t n) {
    atomic_store(&held, 1);
    if (!fails(S_PROTECT) && !mprotect((void *)(base + i * PAGE), n * PAGE, PROT_READ)) return 1;
    mprotect((void *)(base + i * PAGE), n * PAGE, PROT_READ | PROT_WRITE);
    atomic_store(&held, 0);
    return 0;
}

/* Makes every page that is used the program's own again, in place: the kernel copies it, and nobody notices. */
int mcrest_fetch(void) {
    if (file < 0) return OK;
    int good = !fails(S_FETCH);
    uint64_t began = now_us(), faults = disk_faults();
    for (uint64_t i = 0, j; i < pages && good; i = j) {
        j = run_of(i);
        if (empty[i]) continue;
        while (madvise((void *)(base + i * PAGE), (j - i) * PAGE, MADV_POPULATE_WRITE)) if (errno != EINTR && errno != EAGAIN) { good = 0; break; }
    }
    facts_[F_FETCH] = now_us() - began;
    facts_[F_FAULTS] = disk_faults() - faults;
    return good ? OK : FAILED;
}

/* Nothing is let go any more. */
static int give_up(void) {
    given_up = 1;
    return FAILED;
}

/* How long the disk takes to give all of it back, not from the system's cache, in microseconds. */
static uint64_t read_back(void) {
    static char part[1 << 18];
    uint64_t began = now_us();
    posix_fadvise(file, 0, 0, POSIX_FADV_DONTNEED);
    for (uint64_t i = 0, j; i < pages; i = j) {
        j = run_of(i);
        if (empty[i]) continue;
        for (uint64_t at = i * PAGE; at < j * PAGE;) {
            uint64_t n = j * PAGE - at < sizeof part ? j * PAGE - at : sizeof part;
            ssize_t got = pread(file, part, n, (off_t)at);
            if (got < 0 && errno == EINTR) continue;
            if (got <= 0) return UINT64_MAX;
            at += (uint64_t)got;
        }
    }
    return now_us() - began;
}

/* Puts the stretch into a file without a name in `folder`, which ends with a 0, and maps it from there. No page is let go
   yet. SLOW, and nothing is mapped, when the disk takes longer than `most` microseconds to give it back. After a failure nothing is mapped, or `mcrest_fetch` is still needed once. */
int mcrest_put_aside(const uint8_t *folder, size_t len, uint64_t most) {
    if (base == 1ull << 63 || atomic_load(&loading)) return OFF;
    if (given_up) return FAILED;
    if (file >= 0) return OK;
    if (!len || folder[len - 1]) return FAILED;
    static int heard;
    if (!heard) {
        struct sigaction a = {.sa_sigaction = wrote, .sa_flags = SA_SIGINFO | SA_NODEFER | SA_ONSTACK}, b = {.sa_sigaction = lost, .sa_flags = SA_SIGINFO | SA_ONSTACK};
        sigaction(SIGSEGV, &a, &before_segv);
        sigaction(SIGBUS, &b, &before_bus);
        heard = 1;
    }
    /* Linux before 5.14 can't fetch in place. */
    if (madvise((void *)base, PAGE, MADV_POPULATE_WRITE)) return give_up();
    mcrest_sweep();
    file = fails(S_OPEN) ? -1 : open((const char *)folder, O_TMPFILE | O_RDWR | O_CLOEXEC, 0600);
    look = open("/proc/self/pagemap", O_RDONLY | O_CLOEXEC);
    uint64_t t0 = now_us();
    int good = file >= 0 && look >= 0 && !ftruncate(file, (off_t)(pages * PAGE));
    for (uint64_t i = 0, j; i < pages && good; i = j) {
        j = run_of(i);
        if (!empty[i]) good = put(i, j);
    }
    uint64_t t1 = now_us();
    /* A full disk or a broken one often says so only now. */
    good = good && !fails(S_SYNC) && !fsync(file);
    facts_[F_WRITE] = t1 - t0;
    facts_[F_SYNC] = now_us() - t1;
    if (good) {
        facts_[F_READ] = read_back();
        if (facts_[F_READ] == UINT64_MAX) good = 0;
        else if (fails(S_SLOW) || facts_[F_READ] > most) { forget_file(); return SLOW; }
    }
    t0 = now_us();
    facts_[F_HELD] = 0;
    if (good) {
        view = fails(S_VIEW) ? MAP_FAILED : mmap(0, pages * PAGE, PROT_READ, MAP_SHARED, file, 0);
        if (view == MAP_FAILED) { view = 0; good = 0; }
    }
    if (!good) { forget_file(); return FAILED; }
    for (uint64_t i = 0; i < pages; i += PIECE) {
        uint64_t n = pages - i < PIECE ? pages - i : PIECE;
        /* Once before, so that hardly any page is read or written while others wait. */
        for (uint64_t k = i; k < i + n && good; k++) if (!empty[k] && !same(k)) good = put(k, k + 1);
        t1 = now_us();
        if (!good || !hold(i, n)) return give_up();
        for (uint64_t k = i; k < i + n && good; k++) if (!empty[k] && !same(k)) good = put(k, k + 1);
        void *at = (void *)(base + i * PAGE);
        good = good && !(fails(S_MAP) && i) && mmap(at, n * PAGE, PROT_READ | PROT_WRITE, MAP_PRIVATE | MAP_FIXED, file, (off_t)(i * PAGE)) != MAP_FAILED;
        if (!good) mprotect(at, n * PAGE, PROT_READ | PROT_WRITE);
        atomic_store(&held, 0);
        if (now_us() - t1 > facts_[F_HELD]) facts_[F_HELD] = now_us() - t1;
        if (!good) return give_up();
    }
    madvise(view, pages * PAGE, MADV_DONTNEED);
    facts_[F_MAP] = now_us() - t0;
    return OK;
}

/* Lets go of the pages that are as in the file, and says in `kept` how many are not. */
int mcrest_let_go(uint64_t *kept, size_t len) {
    if (!len) return FAILED;
    *kept = 0;
    if (file < 0 || given_up) return OFF;
    int good = 1;
    uint64_t began = now_us();
    for (uint64_t i = 0; i < pages && good; i += PIECE) {
        uint64_t n = pages - i < PIECE ? pages - i : PIECE, facts[PIECE];
        if (!hold(i, n)) return FAILED;
        /* Bit 63: it is there. Bit 61: it is still the file's own page. */
        good = !fails(S_LOOK) && pread(look, facts, n * 8, (off_t)((base / PAGE + i) * 8)) == (ssize_t)(n * 8);
        for (uint64_t k = i, j; k < i + n && good; k = j) {
            for (j = k; j < i + n && !empty[j] && facts[j - i] >> 63 && (facts[j - i] >> 61 & 1 || same(j)); j++) {}
            if (j > k) good = !fails(S_LET_GO) && !madvise((void *)(base + k * PAGE), (j - k) * PAGE, MADV_DONTNEED);
            else { *kept += !empty[k] && facts[k - i] >> 63; j++; }
        }
        if (mprotect((void *)(base + i * PAGE), n * PAGE, PROT_READ | PROT_WRITE)) good = 0;
        atomic_store(&held, 0);
    }
    madvise(view, pages * PAGE, MADV_DONTNEED);
    facts_[F_LET_GO] = now_us() - began;
    facts_[F_KEPT] = *kept;
    return good ? OK : FAILED;
}

/* For tests: the step that is to fail, 0 for none. */
void mcrest_fail_at(int32_t step) { fail_at = step; }
/* Blocks that were freed since the loading. */
uint64_t mcrest_late(void) { return atomic_load(&late); }
/* Whether these numbers lie in the stretch. */
int mcrest_holds(const uint64_t *at, size_t len) { (void)len; return ours(at); }
#else
int mcrest_open(void) { return OFF; }
void mcrest_apart(int32_t on) { (void)on; }
uint64_t mcrest_loaded(void) { return 0; }
uint64_t mcrest_sweep(void) { return 0; }
int mcrest_put_aside(const uint8_t *folder, size_t len, uint64_t most) { (void)folder, (void)len, (void)most; return OFF; }
void mcrest_facts(uint64_t *out, size_t len) { for (size_t i = 0; i < len; i++) out[i] = 0; }
int mcrest_let_go(uint64_t *kept, size_t len) { if (len) *kept = 0; return OFF; }
int mcrest_fetch(void) { return OK; }
void mcrest_fail_at(int32_t step) { (void)step; }
void mcrest_end(void) {}
uint64_t mcrest_late(void) { return 0; }
int mcrest_holds(const uint64_t *at, size_t len) { (void)at, (void)len; return 0; }
#endif
