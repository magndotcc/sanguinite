/* Room for deep recursion. Blood asks for 8 MB of stack for each thread it starts and has no setting for it. The program
   finds this function here before libc's, so its threads get 64 MB: addresses only, memory comes with the first use. */
#define _GNU_SOURCE
#include <stddef.h>
#include <stdint.h>

#if defined(__linux__)
#include <dlfcn.h>
#include <fcntl.h>
#include <pthread.h>
#include <unistd.h>

enum { DEEP = 64 << 20 };

/* Where the system promises only what it has (vm.overcommit_memory = 2), room nobody uses counts as memory. */
static int strict(void) {
    char c = '0';
    int fd = open("/proc/sys/vm/overcommit_memory", O_RDONLY | O_CLOEXEC);
    if (fd < 0) return 0;
    if (read(fd, &c, 1) != 1) c = '0';
    close(fd);
    return c == '2';
}

int pthread_attr_setstacksize(pthread_attr_t *a, size_t size) {
    static int (*libc_has)(pthread_attr_t *, size_t);
    static int large;
    int (*f)(pthread_attr_t *, size_t) = __atomic_load_n(&libc_has, __ATOMIC_ACQUIRE);
    if (!f) {
        __atomic_store_n(&large, !strict(), __ATOMIC_RELAXED);
        f = (int (*)(pthread_attr_t *, size_t))dlsym(RTLD_NEXT, "pthread_attr_setstacksize");
        if (!f) return 22;
        __atomic_store_n(&libc_has, f, __ATOMIC_RELEASE);
    }
    if (size < DEEP && __atomic_load_n(&large, __ATOMIC_RELAXED)) size = DEEP;
    return f(a, size);
}

/* The size of the calling thread's stack, 0 when it cannot be told. */
uint64_t mctrap_stack_room(void) {
    pthread_attr_t a;
    void *low;
    size_t size = 0;
    if (pthread_getattr_np(pthread_self(), &a) != 0) return 0;
    if (pthread_attr_getstack(&a, &low, &size) != 0) size = 0;
    pthread_attr_destroy(&a);
    return size;
}
#else
uint64_t mctrap_stack_room(void) { return 0; }
#endif
