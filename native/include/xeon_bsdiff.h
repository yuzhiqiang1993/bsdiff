#ifndef XEON_BSDIFF_H
#define XEON_BSDIFF_H

#include <stddef.h>
#include <stdint.h>

#ifdef __cplusplus
extern "C" {
#endif

#if defined(_WIN32) && defined(XEON_BSDIFF_BUILD_SHARED)
#define XEON_API __declspec(dllexport)
#elif defined(__GNUC__) || defined(__clang__)
#define XEON_API __attribute__((visibility("default")))
#else
#define XEON_API
#endif

/* ============================================================================
 * 错误码（绝不调用 exit/err 终止宿主进程）
 * ============================================================================ */
typedef enum xeon_status {
    XEON_OK = 0,
    XEON_ERR_INVALID_ARG = -1,
    XEON_ERR_IO = -2,
    XEON_ERR_OOM = -3,
    XEON_ERR_CORRUPT_PATCH = -4,
    XEON_ERR_UNSUPPORTED_FORMAT = -5,
    XEON_ERR_CODEC = -6,
    XEON_ERR_CANCELLED = -7,
    XEON_ERR_CHECKSUM_MISMATCH = -8,
    XEON_ERR_OLD_FILE_MISMATCH = -9,
    XEON_ERR_FILE_TOO_LARGE = -10
} xeon_status_t;

/* ============================================================================
 * 补丁容器格式与压缩算法
 * ============================================================================ */
typedef enum xeon_patch_format {
    /** 经典标准 BSDIFF40 格式（仅支持 BZIP2，与系统 bsdiff/bspatch 100% 互通） */
    XEON_FORMAT_BSDIFF40 = 1,
    /** 现代扩展 XBSDIF20 格式（支持 BZIP2/ZSTD/NONE，内置新旧文件 SHA-256 校验元数据） */
    XEON_FORMAT_XBSDIF20 = 2
} xeon_patch_format_t;

typedef enum xeon_codec_type {
    XEON_CODEC_BZIP2 = 1,
    XEON_CODEC_ZSTD = 2,
    XEON_CODEC_NONE = 3
} xeon_codec_type_t;

/* ============================================================================
 * 进度与协作式取消回调
 * ============================================================================ */
typedef enum xeon_phase {
    XEON_PHASE_READING = 1,
    XEON_PHASE_INDEXING = 2,
    XEON_PHASE_DIFFING = 3,
    XEON_PHASE_COMPRESSING = 4,
    XEON_PHASE_PATCHING = 5,
    XEON_PHASE_VERIFYING = 6
} xeon_phase_t;

typedef void (*xeon_progress_fn)(
    void *user_data,
    xeon_phase_t phase,
    int64_t processed_bytes,
    int64_t total_bytes
);

/** 返回非 0 表示请求取消当前操作 */
typedef int (*xeon_cancel_fn)(void *user_data);

/* ============================================================================
 * 抽象流接口（支持文件路径、FD、内存缓冲区或上层自定义流）
 * ============================================================================ */
typedef struct xeon_stream {
    void *opaque;
    /** 读取最多 size 字节到 buf；返回实际读取字节数，0 表示 EOF，<0 表示错误 */
    int64_t (*read)(void *opaque, void *buf, size_t size);
    /** 写入 size 字节；返回实际写入字节数（成功须等于 size），<0 表示错误 */
    int64_t (*write)(void *opaque, const void *buf, size_t size);
    /** 定位到绝对字节偏移 offset；返回 0 成功，<0 表示错误 */
    int (*seek)(void *opaque, int64_t offset);
    /** 返回当前绝对偏移；<0 表示错误 */
    int64_t (*tell)(void *opaque);
    /** 返回流总字节长度（读流必需）；<0 表示未知或错误 */
    int64_t (*size)(void *opaque);
} xeon_stream_t;

/* ============================================================================
 * 选项与输出结果
 * ============================================================================ */
typedef struct xeon_diff_options {
    xeon_patch_format_t format;
    xeon_codec_type_t codec;
    /** 压缩级别：0 表示使用算法默认级别（BZIP2=9, ZSTD=3） */
    int compression_level;
    xeon_progress_fn progress_cb;
    xeon_cancel_fn cancel_cb;
    void *user_data;
} xeon_diff_options_t;

typedef struct xeon_patch_options {
    /** 非 0 时，对 XBSDIF20 强制校验旧文件前缀指纹与新文件完整 SHA-256（默认 1） */
    int verify_embedded_checksum;
    /** 可选：非 NULL 且非空字符串时，校验合成目标的 64 字符小写十六进制 SHA-256 */
    const char *expected_new_sha256_hex;
    /** 可选：非 NULL 且非空字符串时，校验旧文件的 64 字符小写十六进制 SHA-256 */
    const char *expected_old_sha256_hex;
    xeon_progress_fn progress_cb;
    xeon_cancel_fn cancel_cb;
    void *user_data;
} xeon_patch_options_t;

typedef struct xeon_patch_info {
    xeon_patch_format_t format;
    xeon_codec_type_t codec;
    int has_checksums;
    int64_t patch_size;
    int64_t old_size;        /* BSDIFF40 时为 -1 */
    int64_t new_size;
    int64_t ctrl_len;
    int64_t diff_len;
    int64_t extra_len;
    char new_sha256_hex[65]; /* 无内嵌摘要时为空字符串 */
    char old_sha256_prefix_hex[17];
} xeon_patch_info_t;

typedef struct xeon_diff_result {
    xeon_patch_format_t format;
    xeon_codec_type_t codec;
    int64_t old_size;
    int64_t new_size;
    int64_t patch_size;
    int64_t ctrl_len;
    int64_t diff_len;
    int64_t extra_len;
    char old_sha256_hex[65];
    char new_sha256_hex[65];
    char patch_sha256_hex[65];
} xeon_diff_result_t;

typedef struct xeon_patch_result {
    xeon_patch_format_t format;
    xeon_codec_type_t codec;
    int64_t old_size;
    int64_t patch_size;
    int64_t new_size;
    int checksum_verified;
    char new_sha256_hex[65];
} xeon_patch_result_t;

typedef struct xeon_error_detail {
    xeon_status_t code;
    char message[256];
} xeon_error_detail_t;

/* ============================================================================
 * 辅助初始化与工具函数
 * ============================================================================ */
XEON_API void xeon_diff_options_init(xeon_diff_options_t *opts);
XEON_API void xeon_patch_options_init(xeon_patch_options_t *opts);
XEON_API const char *xeon_status_name(xeon_status_t status);

/* ============================================================================
 * 流级核心 API
 * ============================================================================ */
XEON_API xeon_status_t xeon_diff_stream(
    xeon_stream_t *old_stream,
    xeon_stream_t *new_stream,
    xeon_stream_t *patch_stream,
    const xeon_diff_options_t *options,
    xeon_diff_result_t *out_result,
    xeon_error_detail_t *out_error
);

XEON_API xeon_status_t xeon_patch_stream(
    xeon_stream_t *old_stream,
    xeon_stream_t *patch_stream,
    xeon_stream_t *out_stream,
    const xeon_patch_options_t *options,
    xeon_patch_result_t *out_result,
    xeon_error_detail_t *out_error
);

XEON_API xeon_status_t xeon_inspect_stream(
    xeon_stream_t *patch_stream,
    xeon_patch_info_t *out_info,
    xeon_error_detail_t *out_error
);

/* ============================================================================
 * 文件路径 API
 * ============================================================================ */
XEON_API xeon_status_t xeon_diff_file(
    const char *old_path,
    const char *new_path,
    const char *patch_path,
    const xeon_diff_options_t *options,
    xeon_diff_result_t *out_result,
    xeon_error_detail_t *out_error
);

XEON_API xeon_status_t xeon_patch_file(
    const char *old_path,
    const char *patch_path,
    const char *out_path,
    const xeon_patch_options_t *options,
    xeon_patch_result_t *out_result,
    xeon_error_detail_t *out_error
);

XEON_API xeon_status_t xeon_inspect_file(
    const char *patch_path,
    xeon_patch_info_t *out_info,
    xeon_error_detail_t *out_error
);

XEON_API xeon_status_t xeon_sha256_file(
    const char *file_path,
    char out_hex[65],
    xeon_error_detail_t *out_error
);

/* ============================================================================
 * 内存字节缓冲区 API（零磁盘落盘）
 * ============================================================================ */
XEON_API xeon_status_t xeon_diff_memory(
    const uint8_t *old_data,
    size_t old_size,
    const uint8_t *new_data,
    size_t new_size,
    const xeon_diff_options_t *options,
    uint8_t **out_patch_data,
    size_t *out_patch_size,
    xeon_diff_result_t *out_result,
    xeon_error_detail_t *out_error
);

XEON_API xeon_status_t xeon_patch_memory(
    const uint8_t *old_data,
    size_t old_size,
    const uint8_t *patch_data,
    size_t patch_size,
    const xeon_patch_options_t *options,
    uint8_t **out_new_data,
    size_t *out_new_size,
    xeon_patch_result_t *out_result,
    xeon_error_detail_t *out_error
);

XEON_API xeon_status_t xeon_inspect_memory(
    const uint8_t *patch_data,
    size_t patch_size,
    xeon_patch_info_t *out_info,
    xeon_error_detail_t *out_error
);

XEON_API void xeon_sha256_memory(
    const uint8_t *data,
    size_t size,
    char out_hex[65]
);

XEON_API void xeon_free(void *ptr);

/* ============================================================================
 * 文件描述符 API（专为 Android SAF ParcelFileDescriptor / POSIX FD 优化）
 * 不会关闭调用方传入的原始 fd（内部通过 dup 或不 close 保持所有权隔离）
 * ============================================================================ */
XEON_API xeon_status_t xeon_diff_fd(
    int old_fd,
    int new_fd,
    int patch_fd,
    const xeon_diff_options_t *options,
    xeon_diff_result_t *out_result,
    xeon_error_detail_t *out_error
);

XEON_API xeon_status_t xeon_patch_fd(
    int old_fd,
    int patch_fd,
    int out_fd,
    const xeon_patch_options_t *options,
    xeon_patch_result_t *out_result,
    xeon_error_detail_t *out_error
);

XEON_API xeon_status_t xeon_inspect_fd(
    int patch_fd,
    xeon_patch_info_t *out_info,
    xeon_error_detail_t *out_error
);

#ifdef __cplusplus
}
#endif

#endif /* XEON_BSDIFF_H */
