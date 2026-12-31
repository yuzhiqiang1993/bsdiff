#ifndef _WIN32
#define _FILE_OFFSET_BITS 64
#include <fcntl.h>
#include <unistd.h>
#else
#include <io.h>
#endif

#include "xeon_bsdiff_internal.h"
#include <errno.h>

/* ============================================================================
 * 工具初始化与状态名
 * ============================================================================ */
void xeon_diff_options_init(xeon_diff_options_t *opts) {
    if (!opts) return;
    memset(opts, 0, sizeof(*opts));
    opts->format = XEON_FORMAT_BSDIFF40;
    opts->codec = XEON_CODEC_BZIP2;
    opts->compression_level = 0;
}

void xeon_patch_options_init(xeon_patch_options_t *opts) {
    if (!opts) return;
    memset(opts, 0, sizeof(*opts));
    opts->verify_embedded_checksum = 1;
}

const char *xeon_status_name(xeon_status_t status) {
    switch (status) {
        case XEON_OK: return "OK";
        case XEON_ERR_INVALID_ARG: return "INVALID_ARG";
        case XEON_ERR_IO: return "IO_ERROR";
        case XEON_ERR_OOM: return "OUT_OF_MEMORY";
        case XEON_ERR_CORRUPT_PATCH: return "CORRUPT_PATCH";
        case XEON_ERR_UNSUPPORTED_FORMAT: return "UNSUPPORTED_FORMAT";
        case XEON_ERR_CODEC: return "CODEC_ERROR";
        case XEON_ERR_CANCELLED: return "CANCELLED";
        case XEON_ERR_CHECKSUM_MISMATCH: return "CHECKSUM_MISMATCH";
        case XEON_ERR_OLD_FILE_MISMATCH: return "OLD_FILE_MISMATCH";
        case XEON_ERR_FILE_TOO_LARGE: return "FILE_TOO_LARGE";
        default: return "UNKNOWN_ERROR";
    }
}

void xeon_free(void *ptr) {
    free(ptr);
}

/* ============================================================================
 * 流读写辅助
 * ============================================================================ */
xeon_status_t xeon_stream_read_exact(
    xeon_stream_t *stream,
    uint8_t *buf,
    size_t len,
    xeon_error_detail_t *err
) {
    size_t total = 0;
    while (total < len) {
        int64_t n = stream->read(stream->opaque, buf + total, len - total);
        if (n < 0) {
            xeon_set_error(err, XEON_ERR_IO, "stream read error");
            return XEON_ERR_IO;
        }
        if (n == 0) {
            xeon_set_error(err, XEON_ERR_IO, "unexpected end of stream (expected %zu, got %zu)", len, total);
            return XEON_ERR_IO;
        }
        total += (size_t)n;
    }
    return XEON_OK;
}

xeon_status_t xeon_stream_write_all(
    xeon_stream_t *stream,
    const uint8_t *buf,
    size_t len,
    xeon_error_detail_t *err
) {
    size_t total = 0;
    while (total < len) {
        int64_t n = stream->write(stream->opaque, buf + total, len - total);
        if (n <= 0) {
            xeon_set_error(err, XEON_ERR_IO, "stream write error");
            return XEON_ERR_IO;
        }
        total += (size_t)n;
    }
    return XEON_OK;
}

/* ============================================================================
 * 内存只读流
 * ============================================================================ */
static int64_t mem_read_fn(void *opaque, void *buf, size_t size) {
    xeon_mem_read_ctx_t *ctx = (xeon_mem_read_ctx_t *)opaque;
    if (ctx->pos >= ctx->size) {
        return 0;
    }
    size_t avail = ctx->size - ctx->pos;
    size_t take = size < avail ? size : avail;
    if (take > 0) {
        memcpy(buf, ctx->data + ctx->pos, take);
        ctx->pos += take;
    }
    return (int64_t)take;
}

static int mem_read_seek_fn(void *opaque, int64_t offset) {
    xeon_mem_read_ctx_t *ctx = (xeon_mem_read_ctx_t *)opaque;
    if (offset < 0 || (uint64_t)offset > (uint64_t)ctx->size) {
        return -1;
    }
    ctx->pos = (size_t)offset;
    return 0;
}

static int64_t mem_read_tell_fn(void *opaque) {
    xeon_mem_read_ctx_t *ctx = (xeon_mem_read_ctx_t *)opaque;
    return (int64_t)ctx->pos;
}

static int64_t mem_read_size_fn(void *opaque) {
    xeon_mem_read_ctx_t *ctx = (xeon_mem_read_ctx_t *)opaque;
    return (int64_t)ctx->size;
}

void xeon_stream_init_mem_read(xeon_stream_t *stream, xeon_mem_read_ctx_t *ctx, const uint8_t *data, size_t size) {
    ctx->data = data;
    ctx->size = size;
    ctx->pos = 0;
    memset(stream, 0, sizeof(*stream));
    stream->opaque = ctx;
    stream->read = mem_read_fn;
    stream->seek = mem_read_seek_fn;
    stream->tell = mem_read_tell_fn;
    stream->size = mem_read_size_fn;
}

/* ============================================================================
 * 内存可写流（支持随机 seek 覆盖写入，用于回写 header）
 * ============================================================================ */
static int64_t mem_write_fn(void *opaque, const void *buf, size_t size) {
    xeon_mem_write_ctx_t *ctx = (xeon_mem_write_ctx_t *)opaque;
    if (size == 0) return 0;
    if (SIZE_MAX - ctx->pos < size) return -1;
    size_t end_pos = ctx->pos + size;
    if (end_pos > ctx->buf.capacity) {
        size_t new_cap = ctx->buf.capacity == 0 ? 4096 : ctx->buf.capacity;
        while (new_cap < end_pos) {
            if (new_cap > SIZE_MAX / 2) {
                new_cap = end_pos;
                break;
            }
            new_cap *= 2;
        }
        uint8_t *grown = (uint8_t *)realloc(ctx->buf.data, new_cap);
        if (!grown) return -1;
        ctx->buf.data = grown;
        ctx->buf.capacity = new_cap;
    }
    if (ctx->pos > ctx->buf.size) {
        memset(ctx->buf.data + ctx->buf.size, 0, ctx->pos - ctx->buf.size);
    }
    memcpy(ctx->buf.data + ctx->pos, buf, size);
    ctx->pos = end_pos;
    if (ctx->pos > ctx->buf.size) {
        ctx->buf.size = ctx->pos;
    }
    return (int64_t)size;
}

static int mem_write_seek_fn(void *opaque, int64_t offset) {
    xeon_mem_write_ctx_t *ctx = (xeon_mem_write_ctx_t *)opaque;
    if (offset < 0) return -1;
    ctx->pos = (size_t)offset;
    return 0;
}

static int64_t mem_write_tell_fn(void *opaque) {
    xeon_mem_write_ctx_t *ctx = (xeon_mem_write_ctx_t *)opaque;
    return (int64_t)ctx->pos;
}

static int64_t mem_write_size_fn(void *opaque) {
    xeon_mem_write_ctx_t *ctx = (xeon_mem_write_ctx_t *)opaque;
    return (int64_t)ctx->buf.size;
}

void xeon_stream_init_mem_write(xeon_stream_t *stream, xeon_mem_write_ctx_t *ctx) {
    xeon_byte_buf_init(&ctx->buf);
    ctx->pos = 0;
    memset(stream, 0, sizeof(*stream));
    stream->opaque = ctx;
    stream->write = mem_write_fn;
    stream->seek = mem_write_seek_fn;
    stream->tell = mem_write_tell_fn;
    stream->size = mem_write_size_fn;
}

/* ============================================================================
 * 64 位文件流（POSIX 使用原生 fd + lseek/lseek64，完美兼容 Android API 21 32 位大文件；
 * Windows 使用 _fseeki64 / _ftelli64）
 * ============================================================================ */
#ifdef _WIN32
typedef struct xeon_file_ctx {
    FILE *fp;
    int64_t cached_size;
} xeon_file_ctx_t;

static int file_seek64(FILE *fp, int64_t offset, int whence) {
    return _fseeki64(fp, offset, whence);
}

static int64_t file_tell64(FILE *fp) {
    return (int64_t)_ftelli64(fp);
}

static int64_t file_read_fn(void *opaque, void *buf, size_t size) {
    xeon_file_ctx_t *ctx = (xeon_file_ctx_t *)opaque;
    size_t n = fread(buf, 1, size, ctx->fp);
    if (n == 0 && ferror(ctx->fp)) return -1;
    return (int64_t)n;
}

static int64_t file_write_fn(void *opaque, const void *buf, size_t size) {
    xeon_file_ctx_t *ctx = (xeon_file_ctx_t *)opaque;
    size_t n = fwrite(buf, 1, size, ctx->fp);
    return (n != size) ? -1 : (int64_t)n;
}

static int file_seek_fn(void *opaque, int64_t offset) {
    xeon_file_ctx_t *ctx = (xeon_file_ctx_t *)opaque;
    return file_seek64(ctx->fp, offset, SEEK_SET) == 0 ? 0 : -1;
}

static int64_t file_tell_fn(void *opaque) {
    xeon_file_ctx_t *ctx = (xeon_file_ctx_t *)opaque;
    return file_tell64(ctx->fp);
}

static int64_t file_size_fn(void *opaque) {
    xeon_file_ctx_t *ctx = (xeon_file_ctx_t *)opaque;
    if (ctx->cached_size >= 0) return ctx->cached_size;
    int64_t cur = file_tell64(ctx->fp);
    if (cur < 0) return -1;
    if (file_seek64(ctx->fp, 0, SEEK_END) != 0) return -1;
    int64_t end = file_tell64(ctx->fp);
    if (file_seek64(ctx->fp, cur, SEEK_SET) != 0) return -1;
    return end;
}

static xeon_status_t init_file_stream_from_fp(
    xeon_stream_t *stream,
    FILE *fp,
    int is_read,
    const char *label,
    xeon_error_detail_t *err
) {
    xeon_file_ctx_t *ctx = (xeon_file_ctx_t *)calloc(1, sizeof(xeon_file_ctx_t));
    if (!ctx) {
        fclose(fp);
        xeon_set_error(err, XEON_ERR_OOM, "failed to allocate file stream context");
        return XEON_ERR_OOM;
    }
    ctx->fp = fp;
    ctx->cached_size = -1;
    if (is_read) {
        if (file_seek64(fp, 0, SEEK_END) != 0) {
            fclose(fp);
            free(ctx);
            xeon_set_error(err, XEON_ERR_IO, "failed seeking end of %s", label);
            return XEON_ERR_IO;
        }
        ctx->cached_size = file_tell64(fp);
        if (ctx->cached_size < 0 || file_seek64(fp, 0, SEEK_SET) != 0) {
            fclose(fp);
            free(ctx);
            xeon_set_error(err, XEON_ERR_IO, "failed determining size of %s", label);
            return XEON_ERR_IO;
        }
    } else {
        file_seek64(fp, 0, SEEK_SET);
    }
    memset(stream, 0, sizeof(*stream));
    stream->opaque = ctx;
    stream->read = file_read_fn;
    stream->write = file_write_fn;
    stream->seek = file_seek_fn;
    stream->tell = file_tell_fn;
    stream->size = file_size_fn;
    return XEON_OK;
}

xeon_status_t xeon_stream_open_file_read(xeon_stream_t *stream, const char *path, xeon_error_detail_t *err) {
    if (!path || path[0] == '\0') {
        xeon_set_error(err, XEON_ERR_INVALID_ARG, "read file path is empty");
        return XEON_ERR_INVALID_ARG;
    }
    FILE *fp = fopen(path, "rb");
    if (!fp) {
        xeon_set_error(err, XEON_ERR_IO, "cannot open file for reading (%s): %s", path, strerror(errno));
        return XEON_ERR_IO;
    }
    return init_file_stream_from_fp(stream, fp, 1, path, err);
}

xeon_status_t xeon_stream_open_file_write(xeon_stream_t *stream, const char *path, xeon_error_detail_t *err) {
    if (!path || path[0] == '\0') {
        xeon_set_error(err, XEON_ERR_INVALID_ARG, "write file path is empty");
        return XEON_ERR_INVALID_ARG;
    }
    FILE *fp = fopen(path, "wb");
    if (!fp) {
        xeon_set_error(err, XEON_ERR_IO, "cannot open file for writing (%s): %s", path, strerror(errno));
        return XEON_ERR_IO;
    }
    return init_file_stream_from_fp(stream, fp, 0, path, err);
}

void xeon_stream_close_file(xeon_stream_t *stream) {
    if (!stream || !stream->opaque) return;
    xeon_file_ctx_t *ctx = (xeon_file_ctx_t *)stream->opaque;
    if (ctx->fp) {
        fflush(ctx->fp);
        fclose(ctx->fp);
    }
    free(ctx);
    stream->opaque = NULL;
}

xeon_status_t xeon_stream_open_fd_read(xeon_stream_t *stream, int fd, xeon_error_detail_t *err) {
    if (fd < 0) {
        xeon_set_error(err, XEON_ERR_INVALID_ARG, "invalid read file descriptor: %d", fd);
        return XEON_ERR_INVALID_ARG;
    }
    int dup_fd = _dup(fd);
    if (dup_fd < 0) {
        xeon_set_error(err, XEON_ERR_IO, "failed to dup read fd: %s", strerror(errno));
        return XEON_ERR_IO;
    }
    FILE *fp = _fdopen(dup_fd, "rb");
    if (!fp) {
        _close(dup_fd);
        xeon_set_error(err, XEON_ERR_IO, "failed to fdopen read fd");
        return XEON_ERR_IO;
    }
    return init_file_stream_from_fp(stream, fp, 1, "fd", err);
}

xeon_status_t xeon_stream_open_fd_write(xeon_stream_t *stream, int fd, xeon_error_detail_t *err) {
    if (fd < 0) {
        xeon_set_error(err, XEON_ERR_INVALID_ARG, "invalid write file descriptor: %d", fd);
        return XEON_ERR_INVALID_ARG;
    }
    int dup_fd = _dup(fd);
    if (dup_fd < 0) {
        xeon_set_error(err, XEON_ERR_IO, "failed to dup write fd: %s", strerror(errno));
        return XEON_ERR_IO;
    }
    FILE *fp = _fdopen(dup_fd, "wb");
    if (!fp) {
        _close(dup_fd);
        xeon_set_error(err, XEON_ERR_IO, "failed to fdopen write fd");
        return XEON_ERR_IO;
    }
    return init_file_stream_from_fp(stream, fp, 0, "fd", err);
}
#else
typedef struct xeon_posix_fd_ctx {
    int fd;
    int64_t cached_size;
} xeon_posix_fd_ctx_t;

static int64_t posix_lseek64(int fd, int64_t offset, int whence) {
#if defined(__ANDROID__)
    return (int64_t)lseek64(fd, (off64_t)offset, whence);
#else
    return (int64_t)lseek(fd, (off_t)offset, whence);
#endif
}

static int64_t posix_read_fn(void *opaque, void *buf, size_t size) {
    xeon_posix_fd_ctx_t *ctx = (xeon_posix_fd_ctx_t *)opaque;
    for (;;) {
        ssize_t n = read(ctx->fd, buf, size);
        if (n < 0 && errno == EINTR) continue;
        return (int64_t)n;
    }
}

static int64_t posix_write_fn(void *opaque, const void *buf, size_t size) {
    xeon_posix_fd_ctx_t *ctx = (xeon_posix_fd_ctx_t *)opaque;
    const uint8_t *ptr = (const uint8_t *)buf;
    size_t written = 0;
    while (written < size) {
        ssize_t n = write(ctx->fd, ptr + written, size - written);
        if (n < 0) {
            if (errno == EINTR) continue;
            return -1;
        }
        if (n == 0) return -1;
        written += (size_t)n;
    }
    return (int64_t)written;
}

static int posix_seek_fn(void *opaque, int64_t offset) {
    xeon_posix_fd_ctx_t *ctx = (xeon_posix_fd_ctx_t *)opaque;
    return posix_lseek64(ctx->fd, offset, SEEK_SET) >= 0 ? 0 : -1;
}

static int64_t posix_tell_fn(void *opaque) {
    xeon_posix_fd_ctx_t *ctx = (xeon_posix_fd_ctx_t *)opaque;
    return posix_lseek64(ctx->fd, 0, SEEK_CUR);
}

static int64_t posix_size_fn(void *opaque) {
    xeon_posix_fd_ctx_t *ctx = (xeon_posix_fd_ctx_t *)opaque;
    if (ctx->cached_size >= 0) return ctx->cached_size;
    int64_t cur = posix_lseek64(ctx->fd, 0, SEEK_CUR);
    if (cur < 0) return -1;
    int64_t end = posix_lseek64(ctx->fd, 0, SEEK_END);
    if (end < 0) return -1;
    if (posix_lseek64(ctx->fd, cur, SEEK_SET) < 0) return -1;
    return end;
}

static xeon_status_t init_posix_fd_stream(
    xeon_stream_t *stream,
    int fd,
    int is_read,
    const char *label,
    xeon_error_detail_t *err
) {
    xeon_posix_fd_ctx_t *ctx = (xeon_posix_fd_ctx_t *)calloc(1, sizeof(xeon_posix_fd_ctx_t));
    if (!ctx) {
        close(fd);
        xeon_set_error(err, XEON_ERR_OOM, "failed to allocate file stream context");
        return XEON_ERR_OOM;
    }
    ctx->fd = fd;
    ctx->cached_size = -1;

    if (is_read) {
        int64_t sz = posix_lseek64(fd, 0, SEEK_END);
        if (sz < 0 || posix_lseek64(fd, 0, SEEK_SET) < 0) {
            close(fd);
            free(ctx);
            xeon_set_error(err, XEON_ERR_IO, "failed determining size of %s: %s", label, strerror(errno));
            return XEON_ERR_IO;
        }
        ctx->cached_size = sz;
    } else {
        posix_lseek64(fd, 0, SEEK_SET);
    }

    memset(stream, 0, sizeof(*stream));
    stream->opaque = ctx;
    stream->read = posix_read_fn;
    stream->write = posix_write_fn;
    stream->seek = posix_seek_fn;
    stream->tell = posix_tell_fn;
    stream->size = posix_size_fn;
    return XEON_OK;
}

xeon_status_t xeon_stream_open_file_read(xeon_stream_t *stream, const char *path, xeon_error_detail_t *err) {
    if (!path || path[0] == '\0') {
        xeon_set_error(err, XEON_ERR_INVALID_ARG, "read file path is empty");
        return XEON_ERR_INVALID_ARG;
    }
    int fd = open(path, O_RDONLY);
    if (fd < 0) {
        xeon_set_error(err, XEON_ERR_IO, "cannot open file for reading (%s): %s", path, strerror(errno));
        return XEON_ERR_IO;
    }
    return init_posix_fd_stream(stream, fd, 1, path, err);
}

xeon_status_t xeon_stream_open_file_write(xeon_stream_t *stream, const char *path, xeon_error_detail_t *err) {
    if (!path || path[0] == '\0') {
        xeon_set_error(err, XEON_ERR_INVALID_ARG, "write file path is empty");
        return XEON_ERR_INVALID_ARG;
    }
    int fd = open(path, O_WRONLY | O_CREAT | O_TRUNC, 0644);
    if (fd < 0) {
        xeon_set_error(err, XEON_ERR_IO, "cannot open file for writing (%s): %s", path, strerror(errno));
        return XEON_ERR_IO;
    }
    return init_posix_fd_stream(stream, fd, 0, path, err);
}

void xeon_stream_close_file(xeon_stream_t *stream) {
    if (!stream || !stream->opaque) return;
    xeon_posix_fd_ctx_t *ctx = (xeon_posix_fd_ctx_t *)stream->opaque;
    if (ctx->fd >= 0) {
        close(ctx->fd);
    }
    free(ctx);
    stream->opaque = NULL;
}

xeon_status_t xeon_stream_open_fd_read(xeon_stream_t *stream, int fd, xeon_error_detail_t *err) {
    if (fd < 0) {
        xeon_set_error(err, XEON_ERR_INVALID_ARG, "invalid read file descriptor: %d", fd);
        return XEON_ERR_INVALID_ARG;
    }
    int dup_fd = dup(fd);
    if (dup_fd < 0) {
        xeon_set_error(err, XEON_ERR_IO, "failed to dup read fd: %s", strerror(errno));
        return XEON_ERR_IO;
    }
    return init_posix_fd_stream(stream, dup_fd, 1, "fd", err);
}

xeon_status_t xeon_stream_open_fd_write(xeon_stream_t *stream, int fd, xeon_error_detail_t *err) {
    if (fd < 0) {
        xeon_set_error(err, XEON_ERR_INVALID_ARG, "invalid write file descriptor: %d", fd);
        return XEON_ERR_INVALID_ARG;
    }
    int dup_fd = dup(fd);
    if (dup_fd < 0) {
        xeon_set_error(err, XEON_ERR_IO, "failed to dup write fd: %s", strerror(errno));
        return XEON_ERR_IO;
    }
    (void)ftruncate(dup_fd, 0);
    return init_posix_fd_stream(stream, dup_fd, 0, "fd", err);
}
#endif

void xeon_stream_close_fd(xeon_stream_t *stream) {
    xeon_stream_close_file(stream);
}

/* ============================================================================
 * 高层便捷入口：文件路径 / 内存 / FD
 * ============================================================================ */
xeon_status_t xeon_diff_file(
    const char *old_path,
    const char *new_path,
    const char *patch_path,
    const xeon_diff_options_t *options,
    xeon_diff_result_t *out_result,
    xeon_error_detail_t *out_error
) {
    xeon_stream_t old_s = {0}, new_s = {0}, patch_s = {0};
    xeon_status_t st = xeon_stream_open_file_read(&old_s, old_path, out_error);
    if (st != XEON_OK) return st;

    st = xeon_stream_open_file_read(&new_s, new_path, out_error);
    if (st != XEON_OK) {
        xeon_stream_close_file(&old_s);
        return st;
    }

    st = xeon_stream_open_file_write(&patch_s, patch_path, out_error);
    if (st != XEON_OK) {
        xeon_stream_close_file(&new_s);
        xeon_stream_close_file(&old_s);
        return st;
    }

    st = xeon_diff_stream(&old_s, &new_s, &patch_s, options, out_result, out_error);
    xeon_stream_close_file(&patch_s);
    xeon_stream_close_file(&new_s);
    xeon_stream_close_file(&old_s);
    return st;
}

xeon_status_t xeon_patch_file(
    const char *old_path,
    const char *patch_path,
    const char *out_path,
    const xeon_patch_options_t *options,
    xeon_patch_result_t *out_result,
    xeon_error_detail_t *out_error
) {
    xeon_stream_t old_s = {0}, patch_s = {0}, out_s = {0};
    xeon_status_t st = xeon_stream_open_file_read(&old_s, old_path, out_error);
    if (st != XEON_OK) return st;

    st = xeon_stream_open_file_read(&patch_s, patch_path, out_error);
    if (st != XEON_OK) {
        xeon_stream_close_file(&old_s);
        return st;
    }

    st = xeon_stream_open_file_write(&out_s, out_path, out_error);
    if (st != XEON_OK) {
        xeon_stream_close_file(&patch_s);
        xeon_stream_close_file(&old_s);
        return st;
    }

    st = xeon_patch_stream(&old_s, &patch_s, &out_s, options, out_result, out_error);
    xeon_stream_close_file(&out_s);
    xeon_stream_close_file(&patch_s);
    xeon_stream_close_file(&old_s);
    return st;
}

xeon_status_t xeon_inspect_file(
    const char *patch_path,
    xeon_patch_info_t *out_info,
    xeon_error_detail_t *out_error
) {
    xeon_stream_t patch_s = {0};
    xeon_status_t st = xeon_stream_open_file_read(&patch_s, patch_path, out_error);
    if (st != XEON_OK) return st;
    st = xeon_inspect_stream(&patch_s, out_info, out_error);
    xeon_stream_close_file(&patch_s);
    return st;
}

xeon_status_t xeon_diff_memory(
    const uint8_t *old_data,
    size_t old_size,
    const uint8_t *new_data,
    size_t new_size,
    const xeon_diff_options_t *options,
    uint8_t **out_patch_data,
    size_t *out_patch_size,
    xeon_diff_result_t *out_result,
    xeon_error_detail_t *out_error
) {
    if (!out_patch_data || !out_patch_size) {
        xeon_set_error(out_error, XEON_ERR_INVALID_ARG, "out_patch_data or out_patch_size is null");
        return XEON_ERR_INVALID_ARG;
    }
    *out_patch_data = NULL;
    *out_patch_size = 0;

    xeon_mem_read_ctx_t old_ctx, new_ctx;
    xeon_mem_write_ctx_t patch_ctx;
    xeon_stream_t old_s, new_s, patch_s;

    xeon_stream_init_mem_read(&old_s, &old_ctx, old_data, old_size);
    xeon_stream_init_mem_read(&new_s, &new_ctx, new_data, new_size);
    xeon_stream_init_mem_write(&patch_s, &patch_ctx);

    xeon_status_t st = xeon_diff_stream(&old_s, &new_s, &patch_s, options, out_result, out_error);
    if (st != XEON_OK) {
        xeon_byte_buf_free(&patch_ctx.buf);
        return st;
    }
    *out_patch_data = patch_ctx.buf.data;
    *out_patch_size = patch_ctx.buf.size;
    return XEON_OK;
}

xeon_status_t xeon_patch_memory(
    const uint8_t *old_data,
    size_t old_size,
    const uint8_t *patch_data,
    size_t patch_size,
    const xeon_patch_options_t *options,
    uint8_t **out_new_data,
    size_t *out_new_size,
    xeon_patch_result_t *out_result,
    xeon_error_detail_t *out_error
) {
    if (!out_new_data || !out_new_size) {
        xeon_set_error(out_error, XEON_ERR_INVALID_ARG, "out_new_data or out_new_size is null");
        return XEON_ERR_INVALID_ARG;
    }
    *out_new_data = NULL;
    *out_new_size = 0;

    xeon_mem_read_ctx_t old_ctx, patch_ctx;
    xeon_mem_write_ctx_t out_ctx;
    xeon_stream_t old_s, patch_s, out_s;

    xeon_stream_init_mem_read(&old_s, &old_ctx, old_data, old_size);
    xeon_stream_init_mem_read(&patch_s, &patch_ctx, patch_data, patch_size);
    xeon_stream_init_mem_write(&out_s, &out_ctx);

    xeon_status_t st = xeon_patch_stream(&old_s, &patch_s, &out_s, options, out_result, out_error);
    if (st != XEON_OK) {
        xeon_byte_buf_free(&out_ctx.buf);
        return st;
    }
    *out_new_data = out_ctx.buf.data;
    *out_new_size = out_ctx.buf.size;
    return XEON_OK;
}

xeon_status_t xeon_inspect_memory(
    const uint8_t *patch_data,
    size_t patch_size,
    xeon_patch_info_t *out_info,
    xeon_error_detail_t *out_error
) {
    xeon_mem_read_ctx_t patch_ctx;
    xeon_stream_t patch_s;
    xeon_stream_init_mem_read(&patch_s, &patch_ctx, patch_data, patch_size);
    return xeon_inspect_stream(&patch_s, out_info, out_error);
}

xeon_status_t xeon_diff_fd(
    int old_fd,
    int new_fd,
    int patch_fd,
    const xeon_diff_options_t *options,
    xeon_diff_result_t *out_result,
    xeon_error_detail_t *out_error
) {
    xeon_stream_t old_s = {0}, new_s = {0}, patch_s = {0};
    xeon_status_t st = xeon_stream_open_fd_read(&old_s, old_fd, out_error);
    if (st != XEON_OK) return st;

    st = xeon_stream_open_fd_read(&new_s, new_fd, out_error);
    if (st != XEON_OK) {
        xeon_stream_close_fd(&old_s);
        return st;
    }

    st = xeon_stream_open_fd_write(&patch_s, patch_fd, out_error);
    if (st != XEON_OK) {
        xeon_stream_close_fd(&new_s);
        xeon_stream_close_fd(&old_s);
        return st;
    }

    st = xeon_diff_stream(&old_s, &new_s, &patch_s, options, out_result, out_error);
    xeon_stream_close_fd(&patch_s);
    xeon_stream_close_fd(&new_s);
    xeon_stream_close_fd(&old_s);
    return st;
}

xeon_status_t xeon_patch_fd(
    int old_fd,
    int patch_fd,
    int out_fd,
    const xeon_patch_options_t *options,
    xeon_patch_result_t *out_result,
    xeon_error_detail_t *out_error
) {
    xeon_stream_t old_s = {0}, patch_s = {0}, out_s = {0};
    xeon_status_t st = xeon_stream_open_fd_read(&old_s, old_fd, out_error);
    if (st != XEON_OK) return st;

    st = xeon_stream_open_fd_read(&patch_s, patch_fd, out_error);
    if (st != XEON_OK) {
        xeon_stream_close_fd(&old_s);
        return st;
    }

    st = xeon_stream_open_fd_write(&out_s, out_fd, out_error);
    if (st != XEON_OK) {
        xeon_stream_close_fd(&patch_s);
        xeon_stream_close_fd(&old_s);
        return st;
    }

    st = xeon_patch_stream(&old_s, &patch_s, &out_s, options, out_result, out_error);
    xeon_stream_close_fd(&out_s);
    xeon_stream_close_fd(&patch_s);
    xeon_stream_close_fd(&old_s);
    return st;
}

xeon_status_t xeon_inspect_fd(
    int patch_fd,
    xeon_patch_info_t *out_info,
    xeon_error_detail_t *out_error
) {
    xeon_stream_t patch_s = {0};
    xeon_status_t st = xeon_stream_open_fd_read(&patch_s, patch_fd, out_error);
    if (st != XEON_OK) return st;
    st = xeon_inspect_stream(&patch_s, out_info, out_error);
    xeon_stream_close_fd(&patch_s);
    return st;
}
