// sample OUT PROGRAM [ARGS]: runs PROGRAM and counts where its threads spend their time, 1000 times a second of processor
// time (RATE=10000: that many), without root or perf. OUT gets a line per place: how often, and the place as the program file's own address.
// CALLERS=1: a line per place and way there, `count address caller caller ...`, as allocs.c writes them.
#define _GNU_SOURCE
#include <linux/perf_event.h>
#include <poll.h>
#include <signal.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/mman.h>
#include <sys/syscall.h>
#include <sys/wait.h>
#include <unistd.h>

enum { PAGES = 64, SLOTS = 1 << 20, DEPTH = 24 };
static uint64_t keys[SLOTS], counts[SLOTS], ways[SLOTS][DEPTH], low = ~0ull, high, lost;
static int callers;
static pid_t child;
static void pass_on(int s) { kill(child, s); }

static void count(uint64_t ip, uint64_t *way, int n) {
    uint64_t key = ip;
    for (int k = 0; k < n; k++) key = (key ^ way[k]) * 0x9E3779B97F4A7C15ull;
    uint64_t i = (key * 0x9E3779B97F4A7C15ull) >> 44;
    while (counts[i] && keys[i] != key) i = (i + 1) & (SLOTS - 1);
    keys[i] = key; if (!counts[i]++) { ways[i][0] = ip; memcpy(ways[i] + 1, way, n * 8); }
}
static void drain(struct perf_event_mmap_page *m, size_t page) {
    char *data = (char *)m + page; uint64_t size = PAGES * page, tail = m->data_tail;
    uint64_t head = __atomic_load_n(&m->data_head, __ATOMIC_ACQUIRE);
    while (tail < head) {
        char rec[4096]; struct perf_event_header h;
        for (size_t i = 0; i < sizeof h; i++) ((char *)&h)[i] = data[(tail + i) % size];
        size_t n = h.size < sizeof rec ? h.size : sizeof rec;
        for (size_t i = 0; i < n; i++) rec[i] = data[(tail + i) % size];
        if (h.type == PERF_RECORD_SAMPLE) {
            uint64_t ip, more = 0, way[DEPTH - 1]; int k = 0; memcpy(&ip, rec + sizeof h, 8);
            if (callers) memcpy(&more, rec + sizeof h + 8, 8);
            for (uint64_t j = 0; j < more && k < DEPTH - 1 && sizeof h + 24 + j * 8 <= n; j++) {
                uint64_t a; memcpy(&a, rec + sizeof h + 16 + j * 8, 8);
                if (a < 1ull << 47 && a != ip) way[k++] = a; // above are marks of the kernel, not places
            }
            count(ip, way, k);
        }
        else if (h.type == PERF_RECORD_LOST) { uint64_t l; memcpy(&l, rec + sizeof h + 8, 8); lost += l; }
        tail += h.size;
    }
    __atomic_store_n(&m->data_tail, tail, __ATOMIC_RELEASE);
}
static void find_program(void) {
    char p[64], exe[4096], own[4096], line[8192]; snprintf(p, sizeof p, "/proc/%d/exe", child);
    ssize_t n = readlink(p, exe, sizeof exe - 1); if (n < 0) return; exe[n] = 0;
    ssize_t o = readlink("/proc/self/exe", own, sizeof own - 1); if (o < 0) return; own[o] = 0;
    if (!strcmp(exe, own)) return; // not started yet: still a copy of this program
    snprintf(p, sizeof p, "/proc/%d/maps", child); FILE *f = fopen(p, "r"); if (!f) return;
    while (fgets(line, sizeof line, f)) {
        uint64_t a, b; char *at = strstr(line, exe); if (!at || at[n] != '\n' || sscanf(line, "%lx-%lx", &a, &b) != 2) continue;
        if (a < low) low = a;
        if (b > high) high = b;
    }
    fclose(f);
}
int main(int argc, char **argv) {
    if (argc < 3) { fprintf(stderr, "sample OUT PROGRAM [ARGS]\n"); return 2; }
    callers = getenv("CALLERS") != 0;
    int go[2]; if (pipe(go)) return 1;
    child = fork();
    if (!child) { char c; close(go[1]); if (read(go[0], &c, 1) != 1) _exit(1); close(go[0]); execvp(argv[2], argv + 2); perror(argv[2]); _exit(127); }
    close(go[0]); signal(SIGTERM, pass_on); signal(SIGINT, pass_on);
    long cpus = sysconf(_SC_NPROCESSORS_CONF); size_t page = sysconf(_SC_PAGESIZE);
    struct perf_event_attr at = { .type = PERF_TYPE_SOFTWARE, .size = sizeof at, .config = PERF_COUNT_SW_CPU_CLOCK, .sample_period = 1000000000 / (getenv("RATE") ? atoi(getenv("RATE")) : 1000),
        .sample_type = PERF_SAMPLE_IP | (callers ? PERF_SAMPLE_CALLCHAIN : 0), .exclude_callchain_kernel = 1, .inherit = 1, .exclude_kernel = 1, .exclude_hv = 1, .disabled = 1, .enable_on_exec = 1, .watermark = 1, .wakeup_watermark = 65536 };
    struct pollfd *fd = calloc(cpus, sizeof *fd); struct perf_event_mmap_page **map = calloc(cpus, sizeof *map);
    for (long i = 0; i < cpus; i++) {
        fd[i].fd = syscall(SYS_perf_event_open, &at, child, (int)i, -1, 0); fd[i].events = POLLIN;
        if (fd[i].fd < 0) { perror("perf_event_open"); kill(child, SIGKILL); return 1; }
        map[i] = mmap(0, (PAGES + 1) * page, PROT_READ | PROT_WRITE, MAP_SHARED, fd[i].fd, 0);
        if (map[i] == MAP_FAILED) { perror("mmap"); kill(child, SIGKILL); return 1; }
    }
    if (write(go[1], "x", 1) != 1) return 1;
    int status, tries = 0;
    for (;;) {
        pid_t done = waitpid(child, &status, WNOHANG);
        if (!done && tries < 50) { find_program(); tries++; }
        for (long i = 0; i < cpus; i++) drain(map[i], page);
        if (done) break;
        poll(fd, cpus, 50);
    }
    FILE *f = fopen(argv[1], "w"); if (!f) return 1;
    uint64_t all = 0, in = 0;
    for (size_t i = 0; i < SLOTS; i++) if (counts[i]) {
        all += counts[i]; if (ways[i][0] < low || ways[i][0] >= high) continue;
        in += counts[i]; fprintf(f, "%lu", counts[i]);
        for (int k = 0; k < DEPTH && ways[i][k]; k++) if (ways[i][k] >= low && ways[i][k] < high) fprintf(f, " %lx", ways[i][k] - low);
        fputc('\n', f);
    }
    fclose(f); fprintf(stderr, "sample: %lu samples, %lu in the program, %lu lost\n", all, in, lost);
    return WIFEXITED(status) ? WEXITSTATUS(status) : 1;
}
