/* What std has no call for: how much room a disk has left. */
#include <stddef.h>
#include <stdint.h>

#if defined(__unix__) || defined(__APPLE__)
#include <sys/statvfs.h>

/* Bytes a normal user can still write where `path` is, which ends in a zero byte, as Java's
   FileStore.getUsableSpace counts them. INT64_MAX if the system doesn't say, like vanilla. */
int64_t mcsave_usable_space(const uint8_t *path, size_t len) {
    struct statvfs v;
    if (len == 0 || path[len - 1] != 0 || statvfs((const char *)path, &v) != 0) return INT64_MAX;
    uint64_t unit = v.f_frsize != 0 ? v.f_frsize : v.f_bsize;
    uint64_t bytes;
    if (__builtin_mul_overflow((uint64_t)v.f_bavail, unit, &bytes) || bytes > INT64_MAX) return INT64_MAX;
    return (int64_t)bytes;
}
#else
int64_t mcsave_usable_space(const uint8_t *path, size_t len) {
    (void)path, (void)len;
    return INT64_MAX;
}
#endif
