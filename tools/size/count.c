// count OUT PROGRAM [ARGS]: runs PROGRAM and adds a line to OUT with the instructions and cycles its threads spent in user mode,
// by the processor's own counters: far steadier than times. Needs a real machine, not a rented one; on a processor with two
// kinds of cores pin it to one kind (taskset). SIGUSR2 starts counting anew, so that a start can be left out.
#define _GNU_SOURCE
#include <linux/perf_event.h>
#include <signal.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <sys/ioctl.h>
#include <sys/syscall.h>
#include <sys/wait.h>
#include <unistd.h>
static pid_t child; static int fd[2]; static volatile uint64_t from[2];
static uint64_t now(int i) { uint64_t v = 0; if (read(fd[i], &v, 8) != 8) v = 0; return v; }
static void pass_on(int s) { kill(child, s); }
static void again(int s) { (void)s; from[0] = now(0); from[1] = now(1); }
int main(int argc, char **argv) {
    if (argc < 3) { fprintf(stderr, "count OUT PROGRAM [ARGS]\n"); return 2; }
    int go[2]; if (pipe(go)) return 1;
    child = fork();
    if (!child) { char c; close(go[1]); if (read(go[0], &c, 1) != 1) _exit(1); close(go[0]); execvp(argv[2], argv + 2); perror(argv[2]); _exit(127); }
    for (int i = 0; i < 2; i++) {
        struct perf_event_attr a = { .type = PERF_TYPE_HARDWARE, .size = sizeof a, .config = i ? PERF_COUNT_HW_CPU_CYCLES : PERF_COUNT_HW_INSTRUCTIONS,
            .inherit = 1, .exclude_kernel = 1, .exclude_hv = 1, .disabled = 1, .enable_on_exec = 1 };
        fd[i] = syscall(SYS_perf_event_open, &a, child, -1, -1, 0);
        if (fd[i] < 0) { perror("perf_event_open"); kill(child, SIGKILL); return 1; }
    }
    signal(SIGTERM, pass_on); signal(SIGINT, pass_on); signal(SIGUSR2, again);
    if (write(go[1], "x", 1) != 1) return 1;
    int st; while (waitpid(child, &st, 0) < 0) {}
    FILE *f = fopen(argv[1], "a"); if (!f) return 1;
    fprintf(f, "%.1f Minstr %.1f Mcycles\n", (now(0) - from[0]) / 1e6, (now(1) - from[1]) / 1e6); fclose(f);
    return WIFEXITED(st) ? WEXITSTATUS(st) : 1;
}
