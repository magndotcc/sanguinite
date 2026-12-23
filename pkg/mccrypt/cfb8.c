/* AES-128-CFB8 kernels for `mccrypt.AesNative`: AES-NI on x86-64, nothing elsewhere.
 *
 * Every entry point returns 0 without touching its arguments when this CPU has no AES
 * instructions; the caller then runs the Blood software path. Pointers and lengths come from
 * Blood slices. No alignment is assumed and a zero length never dereferences its pointer. */
#include <stddef.h>
#if defined(__x86_64__)
#include <stdint.h>
#else
/* Compiler built-ins, so that cross-compiling needs no libc headers for the target. */
typedef __UINT8_TYPE__ uint8_t;
typedef __UINT32_TYPE__ uint32_t;
typedef __UINT64_TYPE__ uint64_t;
#endif

/* Matches the `@repr(C)` struct `mccrypt.Cfb8`: FIPS 197 words, most significant byte first. */
typedef struct {
    uint32_t rk[44];
    uint32_t reg[4];
} cfb8_state;
_Static_assert(sizeof(cfb8_state) == 192, "Cfb8 layout");

/* Matches the `@repr(C)` struct `mccrypt.Cfb8Job`. */
typedef struct {
    uint64_t stream, from, to;
} cfb8_job;
_Static_assert(sizeof(cfb8_job) == 24, "Cfb8Job layout");

#if defined(__x86_64__)
#include <cpuid.h>
#include <immintrin.h>

#define HW __attribute__((target("aes,avx")))
#define HW_INLINE __attribute__((target("aes,avx"), always_inline)) static inline
#define UNROLL _Pragma("clang loop unroll(full)")
#define LANES 8

static int detect(void) {
    const unsigned need = bit_AES | bit_AVX | bit_OSXSAVE;
    unsigned a, b, c, d;
    if (!__get_cpuid(1, &a, &b, &c, &d) || (c & need) != need) return 0;
    unsigned lo, hi;
    __asm__("xgetbv" : "=a"(lo), "=d"(hi) : "c"(0));
    return (lo & 6) == 6; /* the OS saves XMM and YMM */
}

/* 0 unknown, 1 absent, 2 present. Racing threads all store the same answer. */
static int hw_state;

uint32_t mccrypt_aes_hw(void) {
    int s = __atomic_load_n(&hw_state, __ATOMIC_RELAXED);
    if (s == 0) {
        s = 1 + detect();
        __atomic_store_n(&hw_state, s, __ATOMIC_RELAXED);
    }
    return s == 2;
}

/* Reverses the bytes of each 32-bit word: big-endian words to AES byte order and back. */
HW_INLINE __m128i swap_words(__m128i x) {
    return _mm_shuffle_epi8(x, _mm_set_epi8(12, 13, 14, 15, 8, 9, 10, 11, 4, 5, 6, 7, 0, 1, 2, 3));
}

HW_INLINE __m128i loadu(const void *p) { return _mm_loadu_si128((const __m128i *)p); }

HW_INLINE void load_keys(const cfb8_state *s, __m128i k[11]) {
    UNROLL for (int i = 0; i < 11; i++) k[i] = swap_words(loadu(s->rk + 4 * i));
}

/* Encryption keeps its feedback register pre-whitened and off by one byte, so that the only
 * work between two AES blocks is one `palignr`:
 *   w   = register ^ (k0 << 8 bits), whose bytes 1..15 are bytes 0..14 of the next input;
 *   last = k10 with k0's byte 15 folded into byte 0, so `aesenclast` against last ^ plaintext
 *          gives ciphertext ^ k0[15], which is byte 15 of the next input. */
typedef struct {
    __m128i k0, last, fix;
} enc_keys;

HW_INLINE enc_keys enc_prepare(const __m128i k[11]) {
    enc_keys e;
    e.k0 = k[0];
    e.last = _mm_xor_si128(k[10], _mm_srli_si128(k[0], 15));
    /* From one pre-whitened input to the next, a byte moves down one place: undo k0 at the old
     * place and apply it at the new one. */
    e.fix = _mm_xor_si128(k[0], _mm_slli_si128(k[0], 1));
    return e;
}

HW static void encrypt_one(cfb8_state *s, uint8_t *p, size_t n) {
    __m128i k[11];
    load_keys(s, k);
    const enc_keys e = enc_prepare(k);
    const uint8_t k0_15 = (uint8_t)_mm_extract_epi8(k[0], 15);
    __m128i in = _mm_xor_si128(swap_words(loadu(s->reg)), e.k0);
    for (size_t i = 0; i < n; i++) {
        __m128i x = in;
        UNROLL for (int r = 1; r < 10; r++) x = _mm_aesenc_si128(x, k[r]);
        x = _mm_aesenclast_si128(x, _mm_xor_si128(e.last, _mm_cvtsi32_si128(p[i])));
        p[i] = (uint8_t)_mm_cvtsi128_si32(x) ^ k0_15;
        in = _mm_alignr_epi8(x, _mm_xor_si128(in, e.fix), 1);
    }
    _mm_storeu_si128((__m128i *)s->reg, swap_words(_mm_xor_si128(in, e.k0)));
}

/* One byte per lane per step, `steps` steps, for `N` independent streams. */
HW_INLINE void encrypt_lanes(int N, cfb8_state *const st[], uint8_t *const p[], size_t steps) {
    __m128i k[LANES][11], in[LANES], x[LANES];
    enc_keys e[LANES];
    uint8_t k0_15[LANES];
    for (int l = 0; l < N; l++) {
        load_keys(st[l], k[l]);
        e[l] = enc_prepare(k[l]);
        k0_15[l] = (uint8_t)_mm_extract_epi8(k[l][0], 15);
        in[l] = _mm_xor_si128(swap_words(loadu(st[l]->reg)), e[l].k0);
    }
    for (size_t i = 0; i < steps; i++) {
        UNROLL for (int l = 0; l < N; l++) x[l] = _mm_aesenc_si128(in[l], k[l][1]);
        UNROLL for (int r = 2; r < 10; r++)
            UNROLL for (int l = 0; l < N; l++) x[l] = _mm_aesenc_si128(x[l], k[l][r]);
        UNROLL for (int l = 0; l < N; l++) {
            x[l] = _mm_aesenclast_si128(x[l], _mm_xor_si128(e[l].last, _mm_cvtsi32_si128(p[l][i])));
            p[l][i] = (uint8_t)_mm_cvtsi128_si32(x[l]) ^ k0_15[l];
            in[l] = _mm_alignr_epi8(x[l], _mm_xor_si128(in[l], e[l].fix), 1);
        }
    }
    for (int l = 0; l < N; l++)
        _mm_storeu_si128((__m128i *)st[l]->reg, swap_words(_mm_xor_si128(in[l], e[l].k0)));
}

#define LANE_FN(N)                                                                          \
    HW static void encrypt_x##N(cfb8_state *const st[], uint8_t *const p[], size_t steps) { \
        encrypt_lanes(N, st, p, steps);                                                     \
    }
LANE_FN(2) LANE_FN(3) LANE_FN(4) LANE_FN(5) LANE_FN(6) LANE_FN(7)

/* Keystream for the 16 windows starting at src[0..16): 31 bytes are read.
 *
 * CFB8 uses only byte 0 of each block. That byte needs one column of round 9 and one byte of
 * round 10, so after round 8 four blocks fold into one and after round 9 those four into one:
 * 8 * 16 + 4 + 1 = 133 AES instructions instead of 160. */
/* Inverse ShiftRows, cancelling the one inside `aesenclast`. */
#define UNSHIFT _mm_setr_epi8(0, 13, 10, 7, 4, 1, 14, 11, 8, 5, 2, 15, 12, 9, 6, 3)

typedef struct {
    __m128i k[9], k9, k10;
} dec_keys;

HW_INLINE __m128i fold4(const __m128i x[4], __m128i k9) {
    /* Column 0 after round 9 needs bytes 0, 5, 10, 15; rotating block j by j columns lines its
     * four bytes up with output column j. */
    const __m128i m0 = _mm_setr_epi8(-1, 0, 0, 0, 0, -1, 0, 0, 0, 0, -1, 0, 0, 0, 0, -1);
    const __m128i a = _mm_and_si128(x[0], m0);
    const __m128i b = _mm_shuffle_epi32(_mm_and_si128(x[1], m0), _MM_SHUFFLE(2, 1, 0, 3));
    const __m128i c = _mm_shuffle_epi32(_mm_and_si128(x[2], m0), _MM_SHUFFLE(1, 0, 3, 2));
    const __m128i d = _mm_shuffle_epi32(_mm_and_si128(x[3], m0), _MM_SHUFFLE(0, 3, 2, 1));
    return _mm_aesenc_si128(_mm_or_si128(_mm_or_si128(a, b), _mm_or_si128(c, d)), k9);
}

HW_INLINE __m128i keystream16(const uint8_t *src, const dec_keys *d) {
    __m128i q[4];
    UNROLL for (int g = 0; g < 4; g++) {
        __m128i x[4];
        UNROLL for (int j = 0; j < 4; j++) x[j] = _mm_xor_si128(loadu(src + 4 * g + j), d->k[0]);
        UNROLL for (int r = 1; r < 9; r++)
            UNROLL for (int j = 0; j < 4; j++) x[j] = _mm_aesenc_si128(x[j], d->k[r]);
        q[g] = fold4(x, d->k9);
    }
    /* Row 0 of the four columns of q[g] is keystream 4g..4g+3 before the last SubBytes. */
    const __m128i row0 = _mm_set1_epi32(0xff);
    const __m128i q01 = _mm_packs_epi32(_mm_and_si128(q[0], row0), _mm_and_si128(q[1], row0));
    const __m128i q23 = _mm_packs_epi32(_mm_and_si128(q[2], row0), _mm_and_si128(q[3], row0));
    return _mm_aesenclast_si128(_mm_shuffle_epi8(_mm_packus_epi16(q01, q23), UNSHIFT), d->k10);
}

HW static void decrypt_one(cfb8_state *s, uint8_t *p, size_t n) {
    __m128i k[11];
    load_keys(s, k);
    dec_keys d;
    UNROLL for (int i = 0; i < 9; i++) d.k[i] = k[i];
    d.k9 = _mm_shuffle_epi32(k[9], 0);
    d.k10 = _mm_set1_epi8((char)_mm_cvtsi128_si32(k[10]));

    /* Block t is the 16 ciphertext bytes before p[t]. Going from the end to the start, those are
     * still ciphertext when a block needs them, so the buffer itself is the input. */
    const __m128i iv = swap_words(loadu(s->reg));
    uint8_t win[32];
    _mm_storeu_si128((__m128i *)win, iv);
    _mm_storeu_si128((__m128i *)(win + 16), _mm_setzero_si128());
    const size_t head = n < 16 ? n : 16;
    for (size_t j = 0; j < head; j++) win[16 + j] = p[j];
    const __m128i reg = n < 16 ? loadu(win + n) : loadu(p + n - 16);

    size_t end = n;
    for (; end >= 32; end -= 16) {
        const __m128i c = loadu(p + end - 16);
        _mm_storeu_si128((__m128i *)(p + end - 16),
                         _mm_xor_si128(c, keystream16(p + end - 32, &d)));
    }
    if (end > 16) {
        uint8_t ks[16], tail[32];
        /* The windows of p[16..end) start at p[0]; copy so that no read passes p[end). */
        const size_t m = end - 16;
        _mm_storeu_si128((__m128i *)(tail + 16), _mm_setzero_si128());
        _mm_storeu_si128((__m128i *)tail, loadu(p));
        for (size_t j = 0; j < m; j++) tail[16 + j] = p[16 + j];
        _mm_storeu_si128((__m128i *)ks, keystream16(tail, &d));
        for (size_t j = 0; j < m; j++) p[16 + j] ^= ks[j];
    }
    uint8_t ks[16];
    _mm_storeu_si128((__m128i *)ks, keystream16(win, &d));
    for (size_t j = 0; j < head; j++) p[j] ^= ks[j];
    _mm_storeu_si128((__m128i *)s->reg, swap_words(reg));
}

/* Eight lanes through the folds of `keystream16`, with each lane's own key in its column. */
HW static void encrypt_x8(cfb8_state *const st[], uint8_t *const p[], size_t steps) {
    __m128i k[LANES][11], in[LANES], fix[LANES], k9[2];
    uint8_t last[16] = {0};
    uint32_t col[LANES];
    for (int l = 0; l < LANES; l++) {
        load_keys(st[l], k[l]);
        fix[l] = enc_prepare(k[l]).fix;
        in[l] = _mm_xor_si128(swap_words(loadu(st[l]->reg)), k[l][0]);
        col[l] = (uint32_t)_mm_cvtsi128_si32(k[l][9]);
        last[l] = (uint8_t)_mm_cvtsi128_si32(k[l][10]);
        last[8 + l] = last[l] ^ (uint8_t)_mm_extract_epi8(k[l][0], 15);
    }
    k9[0] = loadu(col);
    k9[1] = loadu(col + 4);
    const __m128i k10 = loadu(last), row0 = _mm_set1_epi32(0xff);
    for (size_t i = 0; i < steps; i++) {
        __m128i q[2];
        UNROLL for (int g = 0; g < 2; g++) {
            __m128i x[4];
            UNROLL for (int j = 0; j < 4; j++) x[j] = _mm_aesenc_si128(in[4 * g + j], k[4 * g + j][1]);
            UNROLL for (int r = 2; r < 9; r++)
                UNROLL for (int j = 0; j < 4; j++) x[j] = _mm_aesenc_si128(x[j], k[4 * g + j][r]);
            q[g] = _mm_and_si128(fold4(x, k9[g]), row0);
        }
        uint64_t plain = 0;
        UNROLL for (int l = 0; l < LANES; l++) plain |= (uint64_t)p[l][i] << (8 * l);
        /* Both halves hold the eight ciphertext bytes; the upper one also carries k0[15]. */
        const __m128i w = _mm_packs_epi32(q[0], q[1]);
        const __m128i c = _mm_xor_si128(
            _mm_aesenclast_si128(_mm_shuffle_epi8(_mm_packus_epi16(w, w), UNSHIFT), k10),
            _mm_set1_epi64x((long long)plain));
        const uint64_t out = (uint64_t)_mm_cvtsi128_si64(c);
        UNROLL for (int l = 0; l < LANES; l++) p[l][i] = (uint8_t)(out >> (8 * l));
#define NEXT(l) \
    in[l] = _mm_alignr_epi8(_mm_srli_si128(c, 8 + l), _mm_xor_si128(in[l], fix[l]), 1)
        NEXT(0); NEXT(1); NEXT(2); NEXT(3); NEXT(4); NEXT(5); NEXT(6); NEXT(7);
#undef NEXT
    }
    for (int l = 0; l < LANES; l++)
        _mm_storeu_si128((__m128i *)st[l]->reg, swap_words(_mm_xor_si128(in[l], k[l][0])));
}

uint32_t mccrypt_cfb8_encrypt(cfb8_state *s, uint8_t *p, size_t n) {
    if (!mccrypt_aes_hw()) return 0;
    if (n > 0) encrypt_one(s, p, n);
    return 1;
}

uint32_t mccrypt_cfb8_decrypt(cfb8_state *s, uint8_t *p, size_t n) {
    if (!mccrypt_aes_hw()) return 0;
    if (n > 0) decrypt_one(s, p, n);
    return 1;
}

/* The caller has checked that every job is in bounds and that no two share a stream or a byte. */
uint32_t mccrypt_cfb8_encrypt_many(cfb8_state *streams, size_t stream_count, uint8_t *data,
                                   size_t len, const cfb8_job *jobs, size_t job_count) {
    if (!mccrypt_aes_hw()) return 0;
    cfb8_state *st[LANES];
    uint8_t *p[LANES];
    size_t left[LANES];
    int n = 0;
    size_t next = 0;
    for (;;) {
        for (; n < LANES && next < job_count; next++) {
            const cfb8_job j = jobs[next];
            if (j.stream >= stream_count || j.from >= j.to || j.to > len) continue;
            st[n] = streams + j.stream;
            p[n] = data + j.from;
            left[n++] = j.to - j.from;
        }
        if (n == 0) return 1;
        size_t steps = left[0];
        for (int l = 1; l < n; l++)
            if (left[l] < steps) steps = left[l];
        switch (n) {
        case 1: encrypt_one(st[0], p[0], steps); break;
        case 2: encrypt_x2(st, p, steps); break;
        case 3: encrypt_x3(st, p, steps); break;
        case 4: encrypt_x4(st, p, steps); break;
        case 5: encrypt_x5(st, p, steps); break;
        case 6: encrypt_x6(st, p, steps); break;
        case 7: encrypt_x7(st, p, steps); break;
        default: encrypt_x8(st, p, steps); break;
        }
        /* Drop finished lanes, keeping the rest packed at the front. */
        int kept = 0;
        for (int l = 0; l < n; l++) {
            if (left[l] == steps) continue;
            st[kept] = st[l];
            p[kept] = p[l] + steps;
            left[kept++] = left[l] - steps;
        }
        n = kept;
    }
}

#else

uint32_t mccrypt_aes_hw(void) { return 0; }

uint32_t mccrypt_cfb8_encrypt(cfb8_state *s, uint8_t *p, size_t n) {
    (void)s, (void)p, (void)n;
    return 0;
}

uint32_t mccrypt_cfb8_decrypt(cfb8_state *s, uint8_t *p, size_t n) {
    (void)s, (void)p, (void)n;
    return 0;
}

uint32_t mccrypt_cfb8_encrypt_many(cfb8_state *streams, size_t stream_count, uint8_t *data,
                                   size_t len, const cfb8_job *jobs, size_t job_count) {
    (void)streams, (void)stream_count, (void)data, (void)len, (void)jobs, (void)job_count;
    return 0;
}

#endif
