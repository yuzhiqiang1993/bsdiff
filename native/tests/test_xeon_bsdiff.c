#include "xeon_bsdiff.h"
#include <assert.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

#define CHECK(cond, msg) do { \
    if (!(cond)) { \
        fprintf(stderr, "[FAIL] %s:%d: %s\n", __FILE__, __LINE__, msg); \
        return 1; \
    } \
} while (0)

typedef struct progress_tracker {
    int calls;
    int cancel_after;
} progress_tracker_t;

static void on_progress(void *ud, xeon_phase_t phase, int64_t processed, int64_t total) {
    (void)phase;
    (void)processed;
    (void)total;
    progress_tracker_t *t = (progress_tracker_t *)ud;
    t->calls++;
}

static int on_cancel(void *ud) {
    progress_tracker_t *t = (progress_tracker_t *)ud;
    return (t->cancel_after > 0 && t->calls >= t->cancel_after) ? 1 : 0;
}

static void fill_pattern(uint8_t *buf, size_t len, uint32_t seed) {
    uint32_t x = seed;
    for (size_t i = 0; i < len; i++) {
        x = x * 1664525U + 1013904223U;
        buf[i] = (uint8_t)((x >> 16) & 0xFFU);
    }
}

static int test_memory_roundtrip(xeon_patch_format_t format, xeon_codec_type_t codec) {
    const size_t old_len = 256 * 1024;
    const size_t new_len = 260 * 1024;
    uint8_t *old_data = (uint8_t *)malloc(old_len);
    uint8_t *new_data = (uint8_t *)malloc(new_len);
    CHECK(old_data && new_data, "malloc test buffers");

    fill_pattern(old_data, old_len, 42);
    memcpy(new_data, old_data, old_len);
    /* 模拟 3 处局部改动 + 尾部新增 */
    for (size_t i = 1000; i < 1500; i++) new_data[i] ^= 0x5A;
    for (size_t i = 120000; i < 121024; i++) new_data[i] = (uint8_t)(i & 0xFF);
    fill_pattern(new_data + old_len, new_len - old_len, 999);

    xeon_diff_options_t dopts;
    xeon_diff_options_init(&dopts);
    dopts.format = format;
    dopts.codec = codec;

    progress_tracker_t tracker = {0, 0};
    dopts.progress_cb = on_progress;
    dopts.cancel_cb = on_cancel;
    dopts.user_data = &tracker;

    uint8_t *patch_data = NULL;
    size_t patch_size = 0;
    xeon_diff_result_t dres;
    xeon_error_detail_t err;
    xeon_status_t st = xeon_diff_memory(old_data, old_len, new_data, new_len, &dopts,
                                        &patch_data, &patch_size, &dres, &err);
    CHECK(st == XEON_OK, err.message);
    if (codec != XEON_CODEC_NONE) {
        CHECK(patch_size > 0 && patch_size < new_len / 5, "compressed patch should be significantly smaller than new file");
    } else {
        CHECK(patch_size > 0, "uncompressed patch should be non-empty");
    }
    CHECK(tracker.calls > 0, "diff progress should be reported");

    xeon_patch_info_t info;
    st = xeon_inspect_memory(patch_data, patch_size, &info, &err);
    CHECK(st == XEON_OK, err.message);
    CHECK(info.format == format, "inspect format match");
    CHECK(info.codec == codec, "inspect codec match");
    CHECK(info.new_size == (int64_t)new_len, "inspect new_size match");

    xeon_patch_options_t popts;
    xeon_patch_options_init(&popts);
    tracker.calls = 0;
    popts.progress_cb = on_progress;
    popts.cancel_cb = on_cancel;
    popts.user_data = &tracker;
    popts.expected_new_sha256_hex = dres.new_sha256_hex;

    uint8_t *rebuilt = NULL;
    size_t rebuilt_size = 0;
    xeon_patch_result_t pres;
    st = xeon_patch_memory(old_data, old_len, patch_data, patch_size, &popts,
                           &rebuilt, &rebuilt_size, &pres, &err);
    CHECK(st == XEON_OK, err.message);
    CHECK(rebuilt_size == new_len, "rebuilt size matches");
    CHECK(memcmp(rebuilt, new_data, new_len) == 0, "rebuilt bytes identical");
    CHECK(pres.checksum_verified == 1, "checksum verified");
    CHECK(tracker.calls > 0, "patch progress should be reported");

    xeon_free(rebuilt);
    xeon_free(patch_data);
    free(old_data);
    free(new_data);
    return 0;
}

static int test_edge_empty_and_identical(void) {
    uint8_t empty[1] = {0};
    const uint8_t sample[] = "hello xeon bsdiff 2.0!";
    uint8_t *patch = NULL, *out = NULL;
    size_t patch_sz = 0, out_sz = 0;
    xeon_diff_options_t dopts;
    xeon_diff_options_init(&dopts);
    dopts.format = XEON_FORMAT_XBSDIF20;
    dopts.codec = XEON_CODEC_ZSTD;
    xeon_error_detail_t err;

    /* empty -> sample */
    CHECK(xeon_diff_memory(empty, 0, sample, sizeof(sample), &dopts, &patch, &patch_sz, NULL, &err) == XEON_OK, err.message);
    CHECK(xeon_patch_memory(empty, 0, patch, patch_sz, NULL, &out, &out_sz, NULL, &err) == XEON_OK, err.message);
    CHECK(out_sz == sizeof(sample) && memcmp(out, sample, sizeof(sample)) == 0, "empty->sample");
    xeon_free(patch); xeon_free(out);

    /* sample -> empty */
    CHECK(xeon_diff_memory(sample, sizeof(sample), empty, 0, &dopts, &patch, &patch_sz, NULL, &err) == XEON_OK, err.message);
    CHECK(xeon_patch_memory(sample, sizeof(sample), patch, patch_sz, NULL, &out, &out_sz, NULL, &err) == XEON_OK, err.message);
    CHECK(out_sz == 0, "sample->empty");
    xeon_free(patch); xeon_free(out);

    /* identical */
    CHECK(xeon_diff_memory(sample, sizeof(sample), sample, sizeof(sample), &dopts, &patch, &patch_sz, NULL, &err) == XEON_OK, err.message);
    CHECK(xeon_patch_memory(sample, sizeof(sample), patch, patch_sz, NULL, &out, &out_sz, NULL, &err) == XEON_OK, err.message);
    CHECK(out_sz == sizeof(sample) && memcmp(out, sample, sizeof(sample)) == 0, "identical");
    xeon_free(patch); xeon_free(out);
    return 0;
}

static int test_corrupt_and_security_guards(void) {
    uint8_t old_buf[128];
    uint8_t new_buf[128];
    fill_pattern(old_buf, sizeof(old_buf), 7);
    memcpy(new_buf, old_buf, sizeof(old_buf));
    new_buf[50] ^= 0xFF;

    xeon_diff_options_t dopts;
    xeon_diff_options_init(&dopts);
    dopts.format = XEON_FORMAT_XBSDIF20;
    dopts.codec = XEON_CODEC_ZSTD;

    uint8_t *patch = NULL, *out = NULL;
    size_t patch_sz = 0, out_sz = 0;
    xeon_error_detail_t err;

    CHECK(xeon_diff_memory(old_buf, sizeof(old_buf), new_buf, sizeof(new_buf), &dopts, &patch, &patch_sz, NULL, &err) == XEON_OK, err.message);

    /* 1. 旧文件错配拦截 */
    uint8_t wrong_old[128];
    fill_pattern(wrong_old, sizeof(wrong_old), 12345);
    xeon_status_t st = xeon_patch_memory(wrong_old, sizeof(wrong_old), patch, patch_sz, NULL, &out, &out_sz, NULL, &err);
    CHECK(st == XEON_ERR_OLD_FILE_MISMATCH, "wrong old file must return OLD_FILE_MISMATCH");

    /* 2. 截断补丁拦截 */
    st = xeon_patch_memory(old_buf, sizeof(old_buf), patch, 16, NULL, &out, &out_sz, NULL, &err);
    CHECK(st == XEON_ERR_CORRUPT_PATCH, "truncated patch must fail cleanly");

    /* 3. 错误魔数拦截 */
    uint8_t bad_magic[96];
    memset(bad_magic, 'X', sizeof(bad_magic));
    st = xeon_patch_memory(old_buf, sizeof(old_buf), bad_magic, sizeof(bad_magic), NULL, &out, &out_sz, NULL, &err);
    CHECK(st == XEON_ERR_UNSUPPORTED_FORMAT, "bad magic must fail cleanly");

    /* 4. 篡改 XBSDIF20 头中的 new_sha256 导致校验拦截 */
    uint8_t *tampered = (uint8_t *)malloc(patch_sz);
    memcpy(tampered, patch, patch_sz);
    tampered[60] ^= 0x01;
    st = xeon_patch_memory(old_buf, sizeof(old_buf), tampered, patch_sz, NULL, &out, &out_sz, NULL, &err);
    CHECK(st == XEON_ERR_CHECKSUM_MISMATCH, "tampered checksum must return CHECKSUM_MISMATCH");
    free(tampered);

    /* 5. 模拟 CVE-2014-9862 恶意负值控制三元组 (NONE codec) */
    uint8_t crafted[96 + 24];
    memset(crafted, 0, sizeof(crafted));
    memcpy(crafted, "XBSDIF20", 8);
    crafted[8] = (uint8_t)XEON_CODEC_NONE;
    crafted[9] = 0; /* no checksums */
    crafted[10] = 96; crafted[11] = 0;
    crafted[16] = 128; /* old_size = 128 */
    crafted[24] = 128; /* new_size = 128 */
    crafted[32] = 24;  /* ctrl_len = 24 */
    /* ctrl[0] = -10 (sign bit set at byte 7) */
    crafted[96] = 10;
    crafted[96 + 7] = 0x80;
    st = xeon_patch_memory(old_buf, sizeof(old_buf), crafted, sizeof(crafted), NULL, &out, &out_sz, NULL, &err);
    CHECK(st == XEON_ERR_CORRUPT_PATCH, "negative ctrl[0] must be rejected");

    xeon_free(patch);
    return 0;
}

static int test_cancellation(void) {
    const size_t sz = 512 * 1024;
    uint8_t *a = (uint8_t *)malloc(sz);
    uint8_t *b = (uint8_t *)malloc(sz);
    fill_pattern(a, sz, 11);
    fill_pattern(b, sz, 22);

    xeon_diff_options_t dopts;
    xeon_diff_options_init(&dopts);
    progress_tracker_t tracker = {0, 1};
    dopts.progress_cb = on_progress;
    dopts.cancel_cb = on_cancel;
    dopts.user_data = &tracker;

    uint8_t *patch = NULL;
    size_t patch_sz = 0;
    xeon_error_detail_t err;
    xeon_status_t st = xeon_diff_memory(a, sz, b, sz, &dopts, &patch, &patch_sz, NULL, &err);
    CHECK(st == XEON_ERR_CANCELLED, "diff should return CANCELLED");
    CHECK(patch == NULL, "cancelled diff must not leak output");

    free(a);
    free(b);
    return 0;
}

static int test_sha256_vector(void) {
    char hex[65];
    xeon_sha256_memory((const uint8_t *)"abc", 3, hex);
    CHECK(strcmp(hex, "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad") == 0,
          "SHA-256('abc') test vector");
    return 0;
}

int main(void) {
    printf("Running XeonBsDiff 2.0 native C test suite...\n");
    if (test_sha256_vector() != 0) return 1;
    printf("  [PASS] SHA-256 standard vector\n");

    if (test_memory_roundtrip(XEON_FORMAT_BSDIFF40, XEON_CODEC_BZIP2) != 0) return 1;
    printf("  [PASS] BSDIFF40 + BZIP2 roundtrip\n");

    if (test_memory_roundtrip(XEON_FORMAT_XBSDIF20, XEON_CODEC_BZIP2) != 0) return 1;
    printf("  [PASS] XBSDIF20 + BZIP2 roundtrip\n");

    if (test_memory_roundtrip(XEON_FORMAT_XBSDIF20, XEON_CODEC_ZSTD) != 0) return 1;
    printf("  [PASS] XBSDIF20 + ZSTD roundtrip\n");

    if (test_memory_roundtrip(XEON_FORMAT_XBSDIF20, XEON_CODEC_NONE) != 0) return 1;
    printf("  [PASS] XBSDIF20 + NONE roundtrip\n");

    if (test_edge_empty_and_identical() != 0) return 1;
    printf("  [PASS] Empty / identical edge cases\n");

    if (test_corrupt_and_security_guards() != 0) return 1;
    printf("  [PASS] Corrupt patch / CVE-2014-9862 / checksum / old-mismatch guards\n");

    if (test_cancellation() != 0) return 1;
    printf("  [PASS] Cooperative cancellation\n");

    printf("ALL NATIVE C TESTS PASSED!\n");
    return 0;
}
