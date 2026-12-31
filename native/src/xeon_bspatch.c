#include "xeon_bsdiff_internal.h"
#include <limits.h>

#define XEON_PATCH_BUF_SIZE (64 * 1024)

/* 安全的带符号 64 位饱和/溢出检查加法 */
static int safe_add_i64(int64_t a, int64_t b, int64_t *out) {
    if (b > 0 && a > INT64_MAX - b) return 0;
    if (b < 0 && a < INT64_MIN - b) return 0;
    *out = a + b;
    return 1;
}

xeon_status_t xeon_parse_patch_header(
    xeon_stream_t *patch_stream,
    xeon_parsed_header_t *out_header,
    xeon_error_detail_t *err
) {
    if (!patch_stream || !out_header || !patch_stream->read || !patch_stream->seek || !patch_stream->size) {
        xeon_set_error(err, XEON_ERR_INVALID_ARG, "invalid patch stream or output header");
        return XEON_ERR_INVALID_ARG;
    }

    int64_t patch_size = patch_stream->size(patch_stream->opaque);
    if (patch_size < XEON_BSDIFF40_HEADER_SIZE) {
        xeon_set_error(err, XEON_ERR_CORRUPT_PATCH, "patch is smaller than minimum 32-byte header (%lld bytes)", (long long)patch_size);
        return XEON_ERR_CORRUPT_PATCH;
    }
    if (patch_stream->seek(patch_stream->opaque, 0) != 0) {
        xeon_set_error(err, XEON_ERR_IO, "failed seeking patch stream to header");
        return XEON_ERR_IO;
    }

    uint8_t magic[8];
    xeon_status_t st = xeon_stream_read_exact(patch_stream, magic, 8, err);
    if (st != XEON_OK) {
        xeon_set_error(err, XEON_ERR_CORRUPT_PATCH, "failed reading patch magic bytes");
        return XEON_ERR_CORRUPT_PATCH;
    }

    memset(out_header, 0, sizeof(*out_header));
    out_header->patch_size = patch_size;

    if (memcmp(magic, XEON_MAGIC_BSDIFF40, 8) == 0) {
        uint8_t rest[XEON_BSDIFF40_HEADER_SIZE - 8];
        st = xeon_stream_read_exact(patch_stream, rest, sizeof(rest), err);
        if (st != XEON_OK) {
            xeon_set_error(err, XEON_ERR_CORRUPT_PATCH, "truncated BSDIFF40 header");
            return XEON_ERR_CORRUPT_PATCH;
        }
        int64_t ctrl_len = xeon_offtin(rest);
        int64_t diff_len = xeon_offtin(rest + 8);
        int64_t new_size = xeon_offtin(rest + 16);

        if (ctrl_len < 0 || diff_len < 0 || new_size < 0) {
            xeon_set_error(err, XEON_ERR_CORRUPT_PATCH, "negative section size in BSDIFF40 header");
            return XEON_ERR_CORRUPT_PATCH;
        }
        int64_t data_end = 0;
        if (!safe_add_i64(XEON_BSDIFF40_HEADER_SIZE, ctrl_len, &data_end) ||
            !safe_add_i64(data_end, diff_len, &data_end) ||
            data_end > patch_size) {
            xeon_set_error(err, XEON_ERR_CORRUPT_PATCH, "BSDIFF40 section lengths exceed patch file size");
            return XEON_ERR_CORRUPT_PATCH;
        }

        out_header->format = XEON_FORMAT_BSDIFF40;
        out_header->codec = XEON_CODEC_BZIP2;
        out_header->has_checksums = 0;
        out_header->header_size = XEON_BSDIFF40_HEADER_SIZE;
        out_header->old_size = -1;
        out_header->new_size = new_size;
        out_header->ctrl_len = ctrl_len;
        out_header->diff_len = diff_len;
        out_header->extra_len = patch_size - data_end;
        return XEON_OK;
    }

    if (memcmp(magic, XEON_MAGIC_XBSDIF20, 8) == 0) {
        if (patch_size < XEON_XBSDIF20_HEADER_SIZE) {
            xeon_set_error(err, XEON_ERR_CORRUPT_PATCH, "truncated XBSDIF20 header (%lld bytes)", (long long)patch_size);
            return XEON_ERR_CORRUPT_PATCH;
        }
        uint8_t rest[XEON_XBSDIF20_HEADER_SIZE - 8];
        st = xeon_stream_read_exact(patch_stream, rest, sizeof(rest), err);
        if (st != XEON_OK) {
            xeon_set_error(err, XEON_ERR_CORRUPT_PATCH, "failed reading XBSDIF20 header");
            return XEON_ERR_CORRUPT_PATCH;
        }
        uint8_t codec = rest[0];
        uint8_t flags = rest[1];
        uint16_t hdr_size = xeon_get_le16(rest + 2);
        if (hdr_size < XEON_XBSDIF20_HEADER_SIZE || hdr_size > patch_size) {
            xeon_set_error(err, XEON_ERR_CORRUPT_PATCH, "invalid XBSDIF20 header size: %u", (unsigned)hdr_size);
            return XEON_ERR_CORRUPT_PATCH;
        }
        if (codec != XEON_CODEC_BZIP2 && codec != XEON_CODEC_ZSTD && codec != XEON_CODEC_NONE) {
            xeon_set_error(err, XEON_ERR_UNSUPPORTED_FORMAT, "unsupported codec in XBSDIF20 header: %u", (unsigned)codec);
            return XEON_ERR_UNSUPPORTED_FORMAT;
        }

        int64_t old_size = xeon_get_le64(rest + 8);
        int64_t new_size = xeon_get_le64(rest + 16);
        int64_t ctrl_len = xeon_get_le64(rest + 24);
        int64_t diff_len = xeon_get_le64(rest + 32);
        int64_t extra_len = xeon_get_le64(rest + 40);

        if (old_size < 0 || new_size < 0 || ctrl_len < 0 || diff_len < 0 || extra_len < 0) {
            xeon_set_error(err, XEON_ERR_CORRUPT_PATCH, "negative length in XBSDIF20 header");
            return XEON_ERR_CORRUPT_PATCH;
        }
        int64_t total_end = 0;
        if (!safe_add_i64((int64_t)hdr_size, ctrl_len, &total_end) ||
            !safe_add_i64(total_end, diff_len, &total_end) ||
            !safe_add_i64(total_end, extra_len, &total_end) ||
            total_end > patch_size) {
            xeon_set_error(err, XEON_ERR_CORRUPT_PATCH, "XBSDIF20 section lengths exceed patch file size");
            return XEON_ERR_CORRUPT_PATCH;
        }

        out_header->format = XEON_FORMAT_XBSDIF20;
        out_header->codec = (xeon_codec_type_t)codec;
        out_header->has_checksums = (flags & XEON_XBSDIF20_FLAG_CHECKSUMS) ? 1 : 0;
        out_header->header_size = (int64_t)hdr_size;
        out_header->old_size = old_size;
        out_header->new_size = new_size;
        out_header->ctrl_len = ctrl_len;
        out_header->diff_len = diff_len;
        out_header->extra_len = extra_len;
        memcpy(out_header->new_sha256, rest + 48, 32);
        memcpy(out_header->old_sha256_prefix, rest + 80, 8);
        return XEON_OK;
    }

    xeon_set_error(err, XEON_ERR_UNSUPPORTED_FORMAT, "unrecognized patch magic header (expected BSDIFF40 or XBSDIF20)");
    return XEON_ERR_UNSUPPORTED_FORMAT;
}

xeon_status_t xeon_inspect_stream(
    xeon_stream_t *patch_stream,
    xeon_patch_info_t *out_info,
    xeon_error_detail_t *out_error
) {
    if (!out_info) {
        xeon_set_error(out_error, XEON_ERR_INVALID_ARG, "out_info is null");
        return XEON_ERR_INVALID_ARG;
    }
    xeon_parsed_header_t hdr;
    xeon_status_t st = xeon_parse_patch_header(patch_stream, &hdr, out_error);
    if (st != XEON_OK) {
        return st;
    }
    memset(out_info, 0, sizeof(*out_info));
    out_info->format = hdr.format;
    out_info->codec = hdr.codec;
    out_info->has_checksums = hdr.has_checksums;
    out_info->patch_size = hdr.patch_size;
    out_info->old_size = hdr.old_size;
    out_info->new_size = hdr.new_size;
    out_info->ctrl_len = hdr.ctrl_len;
    out_info->diff_len = hdr.diff_len;
    out_info->extra_len = hdr.extra_len;
    if (hdr.has_checksums) {
        xeon_bytes_to_hex(hdr.new_sha256, 32, out_info->new_sha256_hex);
        xeon_bytes_to_hex(hdr.old_sha256_prefix, 8, out_info->old_sha256_prefix_hex);
    }
    return XEON_OK;
}

static xeon_status_t hash_stream_sha256(
    xeon_stream_t *stream,
    int64_t total_size,
    uint8_t out_digest[32],
    xeon_cancel_fn cancel_cb,
    void *user_data,
    xeon_error_detail_t *err
) {
    if (stream->seek(stream->opaque, 0) != 0) {
        xeon_set_error(err, XEON_ERR_IO, "failed seeking old stream for pre-check");
        return XEON_ERR_IO;
    }
    uint8_t *buf = (uint8_t *)malloc(XEON_PATCH_BUF_SIZE);
    if (!buf) {
        xeon_set_error(err, XEON_ERR_OOM, "failed allocating sha256 verify buffer");
        return XEON_ERR_OOM;
    }
    xeon_sha256_ctx_t ctx;
    xeon_sha256_init(&ctx);
    int64_t done = 0;
    while (done < total_size) {
        if (xeon_is_cancelled(cancel_cb, user_data)) {
            free(buf);
            xeon_set_error(err, XEON_ERR_CANCELLED, "patch cancelled while verifying old file");
            return XEON_ERR_CANCELLED;
        }
        int64_t remain = total_size - done;
        size_t chunk = remain < XEON_PATCH_BUF_SIZE ? (size_t)remain : XEON_PATCH_BUF_SIZE;
        int64_t n = stream->read(stream->opaque, buf, chunk);
        if (n <= 0) {
            free(buf);
            xeon_set_error(err, XEON_ERR_IO, "failed reading old stream during verification");
            return XEON_ERR_IO;
        }
        xeon_sha256_update(&ctx, buf, (size_t)n);
        done += n;
    }
    xeon_sha256_final(&ctx, out_digest);
    free(buf);
    return XEON_OK;
}

xeon_status_t xeon_patch_stream(
    xeon_stream_t *old_stream,
    xeon_stream_t *patch_stream,
    xeon_stream_t *out_stream,
    const xeon_patch_options_t *options,
    xeon_patch_result_t *out_result,
    xeon_error_detail_t *out_error
) {
    if (!old_stream || !patch_stream || !out_stream ||
        !old_stream->read || !old_stream->seek || !old_stream->size ||
        !patch_stream->read || !patch_stream->seek || !patch_stream->size ||
        !out_stream->write) {
        xeon_set_error(out_error, XEON_ERR_INVALID_ARG, "invalid stream callbacks for patch");
        return XEON_ERR_INVALID_ARG;
    }

    xeon_patch_options_t opts;
    if (options) {
        opts = *options;
    } else {
        xeon_patch_options_init(&opts);
    }

    xeon_parsed_header_t hdr;
    xeon_status_t status = xeon_parse_patch_header(patch_stream, &hdr, out_error);
    if (status != XEON_OK) {
        return status;
    }

    int64_t old_size = old_stream->size(old_stream->opaque);
    if (old_size < 0) {
        xeon_set_error(out_error, XEON_ERR_IO, "failed determining old file size");
        return XEON_ERR_IO;
    }

    /* 预检旧文件大小与指纹，早拦截版本不匹配的旧包 */
    int need_old_embedded_check = (hdr.format == XEON_FORMAT_XBSDIF20 && hdr.has_checksums && opts.verify_embedded_checksum);
    int need_old_explicit_check = (opts.expected_old_sha256_hex != NULL && opts.expected_old_sha256_hex[0] != '\0');

    if (need_old_embedded_check && hdr.old_size >= 0 && old_size != hdr.old_size) {
        xeon_set_error(out_error, XEON_ERR_OLD_FILE_MISMATCH,
                       "old file size mismatch (expected %lld, actual %lld)",
                       (long long)hdr.old_size, (long long)old_size);
        return XEON_ERR_OLD_FILE_MISMATCH;
    }

    if (need_old_embedded_check || need_old_explicit_check) {
        xeon_report_progress(opts.progress_cb, opts.user_data, XEON_PHASE_VERIFYING, 0, old_size);
        uint8_t actual_old_digest[32];
        status = hash_stream_sha256(old_stream, old_size, actual_old_digest, opts.cancel_cb, opts.user_data, out_error);
        if (status != XEON_OK) {
            return status;
        }
        if (need_old_embedded_check && memcmp(actual_old_digest, hdr.old_sha256_prefix, 8) != 0) {
            xeon_set_error(out_error, XEON_ERR_OLD_FILE_MISMATCH, "old file SHA-256 prefix does not match patch header");
            return XEON_ERR_OLD_FILE_MISMATCH;
        }
        if (need_old_explicit_check) {
            char actual_hex[65];
            xeon_bytes_to_hex(actual_old_digest, 32, actual_hex);
            if (!xeon_hex_equals_ci(actual_hex, opts.expected_old_sha256_hex, 64)) {
                xeon_set_error(out_error, XEON_ERR_OLD_FILE_MISMATCH, "old file SHA-256 does not match expected hash");
                return XEON_ERR_OLD_FILE_MISMATCH;
            }
        }
        xeon_report_progress(opts.progress_cb, opts.user_data, XEON_PHASE_VERIFYING, old_size, old_size);
    }

    /* 构造三路独立切片读取器（复用单一 patch_stream，零额外句柄，低内存常量开销） */
    int64_t ctrl_start = hdr.header_size;
    int64_t diff_start = ctrl_start + hdr.ctrl_len;
    int64_t extra_start = diff_start + hdr.diff_len;

    xeon_slice_reader_t ctrl_reader = { patch_stream, ctrl_start, diff_start, ctrl_start };
    xeon_slice_reader_t diff_reader = { patch_stream, diff_start, extra_start, diff_start };
    xeon_slice_reader_t extra_reader = { patch_stream, extra_start, extra_start + hdr.extra_len, extra_start };

    xeon_decompressor_t *ctrl_dec = NULL;
    xeon_decompressor_t *diff_dec = NULL;
    xeon_decompressor_t *extra_dec = NULL;
    uint8_t *work_buf = NULL;
    uint8_t *old_buf = NULL;

    ctrl_dec = xeon_decompressor_create(hdr.codec, &ctrl_reader, out_error);
    diff_dec = xeon_decompressor_create(hdr.codec, &diff_reader, out_error);
    extra_dec = xeon_decompressor_create(hdr.codec, &extra_reader, out_error);
    if (!ctrl_dec || !diff_dec || !extra_dec) {
        status = (out_error && out_error->code != XEON_OK) ? out_error->code : XEON_ERR_OOM;
        goto cleanup;
    }

    work_buf = (uint8_t *)malloc(XEON_PATCH_BUF_SIZE);
    old_buf = (uint8_t *)malloc(XEON_PATCH_BUF_SIZE);
    if (!work_buf || !old_buf) {
        xeon_set_error(out_error, XEON_ERR_OOM, "failed allocating streaming patch buffers");
        status = XEON_ERR_OOM;
        goto cleanup;
    }

    xeon_sha256_ctx_t out_sha;
    xeon_sha256_init(&out_sha);

    int64_t old_pos = 0;
    int64_t new_pos = 0;
    int64_t old_stream_cursor = -1;
    int64_t next_progress = 0;

    xeon_report_progress(opts.progress_cb, opts.user_data, XEON_PHASE_PATCHING, 0, hdr.new_size);

    while (new_pos < hdr.new_size) {
        if (xeon_is_cancelled(opts.cancel_cb, opts.user_data)) {
            xeon_set_error(out_error, XEON_ERR_CANCELLED, "patch cancelled by caller");
            status = XEON_ERR_CANCELLED;
            goto cleanup;
        }

        /* 读取 24 字节控制三元组 */
        uint8_t ctrl_raw[24];
        status = xeon_decompressor_read_exact(ctrl_dec, ctrl_raw, 24, out_error);
        if (status != XEON_OK) goto cleanup;

        int64_t add_len = xeon_offtin(ctrl_raw);
        int64_t extra_len = xeon_offtin(ctrl_raw + 8);
        int64_t seek_delta = xeon_offtin(ctrl_raw + 16);

        /* 严格安全校验（修补原版 bsdiff 4.3 CVE-2014-9862 负值与整数溢出漏洞） */
        if (add_len < 0 || extra_len < 0) {
            xeon_set_error(out_error, XEON_ERR_CORRUPT_PATCH, "negative control length in patch (add=%lld, extra=%lld)",
                           (long long)add_len, (long long)extra_len);
            status = XEON_ERR_CORRUPT_PATCH;
            goto cleanup;
        }
        if (add_len > hdr.new_size - new_pos) {
            xeon_set_error(out_error, XEON_ERR_CORRUPT_PATCH, "add block exceeds target new_size");
            status = XEON_ERR_CORRUPT_PATCH;
            goto cleanup;
        }

        /* 1. 分块流式处理 diff + old 相加并写出 */
        int64_t rem_add = add_len;
        while (rem_add > 0) {
            if (xeon_is_cancelled(opts.cancel_cb, opts.user_data)) {
                xeon_set_error(out_error, XEON_ERR_CANCELLED, "patch cancelled during diff block");
                status = XEON_ERR_CANCELLED;
                goto cleanup;
            }
            size_t chunk = rem_add < XEON_PATCH_BUF_SIZE ? (size_t)rem_add : XEON_PATCH_BUF_SIZE;
            status = xeon_decompressor_read_exact(diff_dec, work_buf, chunk, out_error);
            if (status != XEON_OK) goto cleanup;

            /* 计算当前 chunk 对应的 old 合法交集 [overlap_start, overlap_end) */
            int64_t chunk_old_start = old_pos;
            int64_t chunk_old_end = 0;
            if (!safe_add_i64(chunk_old_start, (int64_t)chunk, &chunk_old_end)) {
                xeon_set_error(out_error, XEON_ERR_CORRUPT_PATCH, "old_pos overflow in patch");
                status = XEON_ERR_CORRUPT_PATCH;
                goto cleanup;
            }

            if (chunk_old_end > 0 && chunk_old_start < old_size) {
                int64_t overlap_start = chunk_old_start < 0 ? 0 : chunk_old_start;
                int64_t overlap_end = chunk_old_end > old_size ? old_size : chunk_old_end;
                size_t valid_len = (size_t)(overlap_end - overlap_start);
                size_t dst_offset = (size_t)(overlap_start - chunk_old_start);

                if (old_stream_cursor != overlap_start) {
                    if (old_stream->seek(old_stream->opaque, overlap_start) != 0) {
                        xeon_set_error(out_error, XEON_ERR_IO, "failed seeking old stream to %lld", (long long)overlap_start);
                        status = XEON_ERR_IO;
                        goto cleanup;
                    }
                    old_stream_cursor = overlap_start;
                }
                status = xeon_stream_read_exact(old_stream, old_buf, valid_len, out_error);
                if (status != XEON_OK) goto cleanup;
                old_stream_cursor += (int64_t)valid_len;

                for (size_t k = 0; k < valid_len; k++) {
                    work_buf[dst_offset + k] = (uint8_t)(work_buf[dst_offset + k] + old_buf[k]);
                }
            }

            status = xeon_stream_write_all(out_stream, work_buf, chunk, out_error);
            if (status != XEON_OK) goto cleanup;
            xeon_sha256_update(&out_sha, work_buf, chunk);

            new_pos += (int64_t)chunk;
            old_pos = chunk_old_end;
            rem_add -= (int64_t)chunk;

            if (new_pos >= next_progress) {
                xeon_report_progress(opts.progress_cb, opts.user_data, XEON_PHASE_PATCHING, new_pos, hdr.new_size);
                next_progress = new_pos + XEON_PATCH_BUF_SIZE;
            }
        }

        /* 2. 分块流式处理 extra 拷贝并写出 */
        if (extra_len > hdr.new_size - new_pos) {
            xeon_set_error(out_error, XEON_ERR_CORRUPT_PATCH, "extra block exceeds target new_size");
            status = XEON_ERR_CORRUPT_PATCH;
            goto cleanup;
        }
        int64_t rem_extra = extra_len;
        while (rem_extra > 0) {
            if (xeon_is_cancelled(opts.cancel_cb, opts.user_data)) {
                xeon_set_error(out_error, XEON_ERR_CANCELLED, "patch cancelled during extra block");
                status = XEON_ERR_CANCELLED;
                goto cleanup;
            }
            size_t chunk = rem_extra < XEON_PATCH_BUF_SIZE ? (size_t)rem_extra : XEON_PATCH_BUF_SIZE;
            status = xeon_decompressor_read_exact(extra_dec, work_buf, chunk, out_error);
            if (status != XEON_OK) goto cleanup;

            status = xeon_stream_write_all(out_stream, work_buf, chunk, out_error);
            if (status != XEON_OK) goto cleanup;
            xeon_sha256_update(&out_sha, work_buf, chunk);

            new_pos += (int64_t)chunk;
            rem_extra -= (int64_t)chunk;

            if (new_pos >= next_progress) {
                xeon_report_progress(opts.progress_cb, opts.user_data, XEON_PHASE_PATCHING, new_pos, hdr.new_size);
                next_progress = new_pos + XEON_PATCH_BUF_SIZE;
            }
        }

        /* 3. 安全推进 old_pos */
        if (!safe_add_i64(old_pos, seek_delta, &old_pos)) {
            xeon_set_error(out_error, XEON_ERR_CORRUPT_PATCH, "old_pos overflow after seek_delta");
            status = XEON_ERR_CORRUPT_PATCH;
            goto cleanup;
        }
    }

    xeon_report_progress(opts.progress_cb, opts.user_data, XEON_PHASE_PATCHING, hdr.new_size, hdr.new_size);

    /* 校验合成目标的 SHA-256 */
    uint8_t final_digest[32];
    char final_hex[65];
    xeon_sha256_final(&out_sha, final_digest);
    xeon_bytes_to_hex(final_digest, 32, final_hex);

    int verified = 0;
    if (hdr.format == XEON_FORMAT_XBSDIF20 && hdr.has_checksums && opts.verify_embedded_checksum) {
        if (memcmp(final_digest, hdr.new_sha256, 32) != 0) {
            xeon_set_error(out_error, XEON_ERR_CHECKSUM_MISMATCH, "patched output SHA-256 does not match embedded patch checksum");
            status = XEON_ERR_CHECKSUM_MISMATCH;
            goto cleanup;
        }
        verified = 1;
    }
    if (opts.expected_new_sha256_hex != NULL && opts.expected_new_sha256_hex[0] != '\0') {
        if (!xeon_hex_equals_ci(final_hex, opts.expected_new_sha256_hex, 64)) {
            xeon_set_error(out_error, XEON_ERR_CHECKSUM_MISMATCH, "patched output SHA-256 does not match expected hash");
            status = XEON_ERR_CHECKSUM_MISMATCH;
            goto cleanup;
        }
        verified = 1;
    }

    if (out_result) {
        memset(out_result, 0, sizeof(*out_result));
        out_result->format = hdr.format;
        out_result->codec = hdr.codec;
        out_result->old_size = old_size;
        out_result->patch_size = hdr.patch_size;
        out_result->new_size = hdr.new_size;
        out_result->checksum_verified = verified;
        memcpy(out_result->new_sha256_hex, final_hex, sizeof(final_hex));
    }

cleanup:
    free(old_buf);
    free(work_buf);
    xeon_decompressor_destroy(ctrl_dec);
    xeon_decompressor_destroy(diff_dec);
    xeon_decompressor_destroy(extra_dec);
    return status;
}
