#ifndef XEON_BSDIFF_INTERNAL_H
#define XEON_BSDIFF_INTERNAL_H

#include "xeon_bsdiff.h"
#include <stdbool.h>
#include <stdarg.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

#define XEON_MAGIC_BSDIFF40 "BSDIFF40"
#define XEON_MAGIC_XBSDIF20 "XBSDIF20"
#define XEON_BSDIFF40_HEADER_SIZE 32
#define XEON_XBSDIF20_HEADER_SIZE 96
#define XEON_XBSDIF20_FLAG_CHECKSUMS 0x01
#define XEON_IO_CHUNK_SIZE (64 * 1024)

/* ============================================================================
 * 错误详情填写工具
 * ============================================================================ */
static inline void xeon_set_error(xeon_error_detail_t *err, xeon_status_t code, const char *fmt, ...) {
    if (!err) {
        return;
    }
    err->code = code;
    if (!fmt) {
        err->message[0] = '\0';
        return;
    }
    va_list args;
    va_start(args, fmt);
    vsnprintf(err->message, sizeof(err->message), fmt, args);
    va_end(args);
}

static inline int xeon_is_cancelled(xeon_cancel_fn fn, void *user_data) {
    return (fn != NULL && fn(user_data) != 0) ? 1 : 0;
}

static inline void xeon_report_progress(
    xeon_progress_fn fn,
    void *user_data,
    xeon_phase_t phase,
    int64_t processed,
    int64_t total
) {
    if (fn != NULL) {
        fn(user_data, phase, processed, total);
    }
}

/* ============================================================================
 * 整数编码（BSDIFF 标准 sign-magnitude 64-bit 与小端序）
 * ============================================================================ */
static inline void xeon_offtout(int64_t x, uint8_t buf[8]) {
    uint64_t y = (x < 0) ? (uint64_t)(-(x + 1)) + 1ULL : (uint64_t)x;
    for (int i = 0; i < 8; i++) {
        buf[i] = (uint8_t)(y & 0xFFU);
        y >>= 8;
    }
    if (x < 0) {
        buf[7] |= 0x80U;
    }
}

static inline int64_t xeon_offtin(const uint8_t buf[8]) {
    uint64_t y = (uint64_t)(buf[7] & 0x7FU);
    for (int i = 6; i >= 0; i--) {
        y = (y << 8) | (uint64_t)buf[i];
    }
    if (buf[7] & 0x80U) {
        return -(int64_t)y;
    }
    return (int64_t)y;
}

static inline void xeon_put_le16(uint16_t v, uint8_t buf[2]) {
    buf[0] = (uint8_t)(v & 0xFFU);
    buf[1] = (uint8_t)((v >> 8) & 0xFFU);
}

static inline uint16_t xeon_get_le16(const uint8_t buf[2]) {
    return (uint16_t)((uint16_t)buf[0] | ((uint16_t)buf[1] << 8));
}

static inline void xeon_put_le64(int64_t v, uint8_t buf[8]) {
    uint64_t u = (uint64_t)v;
    for (int i = 0; i < 8; i++) {
        buf[i] = (uint8_t)(u & 0xFFU);
        u >>= 8;
    }
}

static inline int64_t xeon_get_le64(const uint8_t buf[8]) {
    uint64_t u = 0;
    for (int i = 7; i >= 0; i--) {
        u = (u << 8) | (uint64_t)buf[i];
    }
    return (int64_t)u;
}

/* ============================================================================
 * 动态增长字节缓冲区（用于 diff 压缩输出与内存流）
 * ============================================================================ */
typedef struct xeon_byte_buf {
    uint8_t *data;
    size_t size;
    size_t capacity;
} xeon_byte_buf_t;

void xeon_byte_buf_init(xeon_byte_buf_t *buf);
void xeon_byte_buf_free(xeon_byte_buf_t *buf);
int xeon_byte_buf_append(xeon_byte_buf_t *buf, const uint8_t *data, size_t len);

/* ============================================================================
 * 内部流式 SHA-256
 * ============================================================================ */
typedef struct xeon_sha256_ctx {
    uint32_t state[8];
    uint64_t bitlen;
    uint8_t data[64];
    size_t datalen;
} xeon_sha256_ctx_t;

void xeon_sha256_init(xeon_sha256_ctx_t *ctx);
void xeon_sha256_update(xeon_sha256_ctx_t *ctx, const uint8_t *data, size_t len);
void xeon_sha256_final(xeon_sha256_ctx_t *ctx, uint8_t hash[32]);
void xeon_bytes_to_hex(const uint8_t *bytes, size_t len, char *out_hex);
int xeon_hex_equals_ci(const char *a, const char *b, size_t len);

/* ============================================================================
 * 抽象压缩器与解压器（基于内存缓冲驱动，彻底解耦 FILE*）
 * ============================================================================ */
typedef struct xeon_compressor xeon_compressor_t;
typedef struct xeon_decompressor xeon_decompressor_t;

typedef struct xeon_slice_reader {
    xeon_stream_t *stream;
    int64_t start;
    int64_t end;
    int64_t cursor;
} xeon_slice_reader_t;

xeon_compressor_t *xeon_compressor_create(
    xeon_codec_type_t codec,
    int level,
    xeon_byte_buf_t *out_buf,
    xeon_error_detail_t *err
);
xeon_status_t xeon_compressor_write(
    xeon_compressor_t *comp,
    const uint8_t *data,
    size_t len,
    xeon_error_detail_t *err
);
xeon_status_t xeon_compressor_finish(
    xeon_compressor_t *comp,
    xeon_error_detail_t *err
);
void xeon_compressor_destroy(xeon_compressor_t *comp);

xeon_decompressor_t *xeon_decompressor_create(
    xeon_codec_type_t codec,
    xeon_slice_reader_t *reader,
    xeon_error_detail_t *err
);
/** 精确读取 exact_len 字节；如果流提前结束或损坏返回 XEON_ERR_CORRUPT_PATCH / XEON_ERR_CODEC */
xeon_status_t xeon_decompressor_read_exact(
    xeon_decompressor_t *decomp,
    uint8_t *out,
    size_t exact_len,
    xeon_error_detail_t *err
);
void xeon_decompressor_destroy(xeon_decompressor_t *decomp);

/* ============================================================================
 * 内置流构造与销毁
 * ============================================================================ */
typedef struct xeon_mem_read_ctx {
    const uint8_t *data;
    size_t size;
    size_t pos;
} xeon_mem_read_ctx_t;

typedef struct xeon_mem_write_ctx {
    xeon_byte_buf_t buf;
    size_t pos;
} xeon_mem_write_ctx_t;

void xeon_stream_init_mem_read(xeon_stream_t *stream, xeon_mem_read_ctx_t *ctx, const uint8_t *data, size_t size);
void xeon_stream_init_mem_write(xeon_stream_t *stream, xeon_mem_write_ctx_t *ctx);

xeon_status_t xeon_stream_open_file_read(xeon_stream_t *stream, const char *path, xeon_error_detail_t *err);
xeon_status_t xeon_stream_open_file_write(xeon_stream_t *stream, const char *path, xeon_error_detail_t *err);
void xeon_stream_close_file(xeon_stream_t *stream);

xeon_status_t xeon_stream_open_fd_read(xeon_stream_t *stream, int fd, xeon_error_detail_t *err);
xeon_status_t xeon_stream_open_fd_write(xeon_stream_t *stream, int fd, xeon_error_detail_t *err);
void xeon_stream_close_fd(xeon_stream_t *stream);

xeon_status_t xeon_stream_read_exact(xeon_stream_t *stream, uint8_t *buf, size_t len, xeon_error_detail_t *err);
xeon_status_t xeon_stream_write_all(xeon_stream_t *stream, const uint8_t *buf, size_t len, xeon_error_detail_t *err);

/* ============================================================================
 * 内部解析头结构
 * ============================================================================ */
typedef struct xeon_parsed_header {
    xeon_patch_format_t format;
    xeon_codec_type_t codec;
    int has_checksums;
    int64_t header_size;
    int64_t patch_size;
    int64_t old_size;
    int64_t new_size;
    int64_t ctrl_len;
    int64_t diff_len;
    int64_t extra_len;
    uint8_t new_sha256[32];
    uint8_t old_sha256_prefix[8];
} xeon_parsed_header_t;

xeon_status_t xeon_parse_patch_header(
    xeon_stream_t *patch_stream,
    xeon_parsed_header_t *out_header,
    xeon_error_detail_t *err
);

#endif /* XEON_BSDIFF_INTERNAL_H */
