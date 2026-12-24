/* Catches Blood's traps. A trap prints its message with `dprintf` and ends the process with `_exit(101)`. The program
   finds these functions here before libc's, so a thread that set a mark can go on from there instead.
   Until `mctrap_on` nothing is different from libc. x86-64 on Linux; elsewhere a trap ends the process as always. */
#include <stddef.h>
#include <stdint.h>
#include <string.h>

#if defined(__linux__) && defined(__x86_64__)
#include <stdarg.h>
#include <stdio.h>
#include <sys/syscall.h>
#include <unistd.h>

enum { TRAPPED = 101, DEEPEST = 16, TEXT = 4096 };

/* rbx, rbp, r12 to r15, the stack pointer after the return, the return address. */
typedef struct { uint64_t r[8]; } Mark;

static __thread Mark marks[DEEPEST];
static __thread int depth;
/* Whether this thread ever set a mark: one that did is needed, so it is never parked. */
static __thread int needed;
static int on, others, said;
/* Whether this thread's message is the one that is kept: the first trap's, with its backtrace. */
static __thread int telling;
static char text[TEXT];
static int text_len;

__attribute__((used, visibility("hidden"))) int mctrap_keep(const Mark *m) {
    if (depth < DEEPEST) marks[depth] = *m;
    depth++;
    needed = 1;
    return 0;
}

/* Returns 0, and 1 a second time after a trap. The caller must still be running then. */
__attribute__((naked, returns_twice)) int mctrap_mark(void) {
    __asm__(
        "mov (%rsp), %rdx\n lea 8(%rsp), %rcx\n sub $72, %rsp\n"
        "mov %rbx, 0(%rsp)\n mov %rbp, 8(%rsp)\n mov %r12, 16(%rsp)\n mov %r13, 24(%rsp)\n"
        "mov %r14, 32(%rsp)\n mov %r15, 40(%rsp)\n mov %rcx, 48(%rsp)\n mov %rdx, 56(%rsp)\n"
        "mov %rsp, %rdi\n call mctrap_keep\n add $72, %rsp\n ret\n");
}

__attribute__((naked, noreturn)) static void go_back(const Mark *m) {
    __asm__(
        "mov 0(%rdi), %rbx\n mov 8(%rdi), %rbp\n mov 16(%rdi), %r12\n mov 24(%rdi), %r13\n"
        "mov 32(%rdi), %r14\n mov 40(%rdi), %r15\n mov 48(%rdi), %rsp\n mov $1, %eax\n jmp *56(%rdi)\n");
}

void mctrap_unmark(void) { if (depth > 0) depth--; }

void mctrap_on(void) { __atomic_store_n(&on, 1, __ATOMIC_RELEASE); }

/* How many threads trapped without a mark and stand still since. */
int mctrap_others(void) { return __atomic_load_n(&others, __ATOMIC_ACQUIRE); }

/* The first trap's message with its backtrace; its length. */
size_t mctrap_text(uint8_t *out, size_t room) {
    size_t n = (size_t)__atomic_load_n(&text_len, __ATOMIC_ACQUIRE);
    if (n > room) n = room;
    memcpy(out, text, n);
    return n;
}

__attribute__((noreturn)) static void leave(int code) {
    for (;;) syscall(SYS_exit_group, code);
}

__attribute__((noreturn)) static void trapped(void) {
    telling = 0;
    if (depth > DEEPEST) depth = DEEPEST;
    if (depth > 0) go_back(&marks[--depth]);
    if (needed) leave(TRAPPED);
    __atomic_add_fetch(&others, 1, __ATOMIC_ACQ_REL);
    for (;;) pause();
}

/* Hands a caught trap on to the mark before. */
void mctrap_again(void) { trapped(); }

__attribute__((noreturn)) void _exit(int code) {
    if (code == TRAPPED && __atomic_load_n(&on, __ATOMIC_ACQUIRE)) trapped();
    leave(code);
}

/* The backtrace comes this way. Costs every other write one look at a flag. */
ssize_t write(int fd, const void *from, size_t len) {
    if (telling && fd == 2 && text_len + len <= sizeof text) {
        memcpy(text + text_len, from, len);
        __atomic_store_n(&text_len, text_len + (int)len, __ATOMIC_RELEASE);
    }
    return syscall(SYS_write, fd, from, len);
}

int dprintf(int fd, const char *format, ...) {
    char line[1024];
    va_list args;
    va_start(args, format);
    int n = vsnprintf(line, sizeof line, format, args);
    va_end(args);
    if (n < 0) return n;
    size_t len = (size_t)n < sizeof line ? (size_t)n : sizeof line - 1;
    if (len > 11 && memcmp(line, "blood trap:", 11) == 0 && !__atomic_exchange_n(&said, 1, __ATOMIC_ACQ_REL)) {
        telling = 1;
        /* The backtrace has bare addresses: with this they can be looked up in the program. */
        extern const char __ehdr_start[];
        text_len = snprintf(text, sizeof text, "(the program is loaded at %p)\n", (const void *)__ehdr_start);
    }
    for (size_t at = 0; at < len;) {
        ssize_t wrote = write(fd, line + at, len - at);
        if (wrote <= 0) break;
        at += (size_t)wrote;
    }
    return n;
}
#else
int mctrap_mark(void) { return 0; }
void mctrap_unmark(void) {}
void mctrap_on(void) {}
int mctrap_others(void) { return 0; }
size_t mctrap_text(uint8_t *out, size_t room) { (void)out, (void)room; return 0; }
void mctrap_again(void) {}

#endif
