#include "xeon_bsdiff_internal.h"
#include "divsufsort.h"
#include <limits.h>

#define XEON_MIN(x, y) (((x) < (y)) ? (x) : (y))
#define XEON_DIFF_TEMP_CHUNK (32 * 1024)
#define XEON_PROGRESS_STEP (64 * 1024)

static int64_t matchlen(const uint8_t *old_buf, int64_t old_size, const uint8_t *new_buf, int64_t new_size) {
    int64_t i = 0;
    int64_t limit = XEON_MIN(old_size, new_size);
    while (i < limit && old_buf[i] == new_buf[i]) {
        i++;
    }
    return i;
}

static int64_t search_sa(
    const saidx_t *sa,
    const uint8_t *old_buf,
    int64_t old_size,
    const uint8_t *new_buf,
    int64_t new_size,
    int64_t st,
    int64_t en,
    int64_t *pos
) {
    while (en - st >= 2) {
        int64_t mid = st + (en - st) / 2;
        int64_t idx = (int64_t)sa[mid];
        int64_t cmp_len = XEON_MIN(old_size - idx, new_size);
        int cmp = cmp_len > 0 ? memcmp(old_buf + idx, new_buf, (size_t)cmp_len) : 0;
        if (cmp < 0) {
            st = mid;
        } else {
            en = mid;
        }
    }

    int64_t idx_st = (int64_t)sa[st];
    int64_t idx_en = (int64_t)sa[en];
    int64_t x = matchlen(old_buf + idx_st, old_size - idx_st, new_buf, new_size);
    int64_t y = matchlen(old_buf + idx_en, old_size - idx_en, new_buf, new_size);

    if (x > y) {
        *pos = idx_st;
        return x;
    } else {
        *pos = idx_en;
        return y;
    }
}

static xeon_status_t read_entire_stream(
    xeon_stream_t *stream,
    int64_t total_size,
    uint8_t **out_buf,
    xeon_cancel_fn cancel_cb,
    void *user_data,
    xeon_error_detail_t *err
) {
    if (total_size < 0) {
        xeon_set_error(err, XEON_ERR_IO, "cannot determine input stream size");
        return XEON_ERR_IO;
    }
    if ((uint64_t)total_size > (uint64_t)(SIZE_MAX - 1)) {
        xeon_set_error(err, XEON_ERR_FILE_TOO_LARGE, "input file exceeds addressable memory");
        return XEON_ERR_FILE_TOO_LARGE;
    }
    uint8_t *buf = (uint8_t *)malloc((size_t)total_size + 1);
    if (!buf) {
        xeon_set_error(err, XEON_ERR_OOM, "failed to allocate %lld bytes for input buffer", (long long)total_size);
        return XEON_ERR_OOM;
    }
    if (stream->seek(stream->opaque, 0) != 0) {
        free(buf);
        xeon_set_error(err, XEON_ERR_IO, "failed seeking input stream to start");
        return XEON_ERR_IO;
    }
    int64_t done = 0;
    while (done < total_size) {
        if (xeon_is_cancelled(cancel_cb, user_data)) {
            free(buf);
            xeon_set_error(err, XEON_ERR_CANCELLED, "diff cancelled while reading input");
            return XEON_ERR_CANCELLED;
        }
        int64_t remain = total_size - done;
        size_t chunk = remain < XEON_IO_CHUNK_SIZE ? (size_t)remain : XEON_IO_CHUNK_SIZE;
        int64_t n = stream->read(stream->opaque, buf + done, chunk);
        if (n <= 0) {
            free(buf);
            xeon_set_error(err, XEON_ERR_IO, "short read on input stream");
            return XEON_ERR_IO;
        }
        done += n;
    }
    *out_buf = buf;
    return XEON_OK;
}

xeon_status_t xeon_diff_stream(
    xeon_stream_t *old_stream,
    xeon_stream_t *new_stream,
    xeon_stream_t *patch_stream,
    const xeon_diff_options_t *options,
    xeon_diff_result_t *out_result,
    xeon_error_detail_t *out_error
) {
    if (!old_stream || !new_stream || !patch_stream ||
        !old_stream->read || !old_stream->seek || !old_stream->size ||
        !new_stream->read || !new_stream->seek || !new_stream->size ||
        !patch_stream->write) {
        xeon_set_error(out_error, XEON_ERR_INVALID_ARG, "invalid stream callbacks for diff");
        return XEON_ERR_INVALID_ARG;
    }

    xeon_diff_options_t opts;
    if (options) {
        opts = *options;
    } else {
        xeon_diff_options_init(&opts);
    }

    /* 校验格式与压缩器组合 */
    if (opts.format == XEON_FORMAT_BSDIFF40) {
        if (opts.codec != XEON_CODEC_BZIP2) {
            xeon_set_error(out_error, XEON_ERR_UNSUPPORTED_FORMAT,
                           "BSDIFF40 standard format only supports BZIP2 codec; use XBSDIF20 for ZSTD/NONE");
            return XEON_ERR_UNSUPPORTED_FORMAT;
        }
    } else if (opts.format == XEON_FORMAT_XBSDIF20) {
        if (opts.codec != XEON_CODEC_BZIP2 && opts.codec != XEON_CODEC_ZSTD && opts.codec != XEON_CODEC_NONE) {
            xeon_set_error(out_error, XEON_ERR_UNSUPPORTED_FORMAT, "unsupported codec: %d", (int)opts.codec);
            return XEON_ERR_UNSUPPORTED_FORMAT;
        }
    } else {
        xeon_set_error(out_error, XEON_ERR_UNSUPPORTED_FORMAT, "unsupported patch format: %d", (int)opts.format);
        return XEON_ERR_UNSUPPORTED_FORMAT;
    }

    xeon_status_t status = XEON_OK;
    uint8_t *old_buf = NULL;
    uint8_t *new_buf = NULL;
    saidx_t *sa = NULL;
    uint8_t *diff_chunk = NULL;

    xeon_byte_buf_t ctrl_out, diff_out, extra_out;
    xeon_byte_buf_init(&ctrl_out);
    xeon_byte_buf_init(&diff_out);
    xeon_byte_buf_init(&extra_out);

    xeon_compressor_t *ctrl_comp = NULL;
    xeon_compressor_t *diff_comp = NULL;
    xeon_compressor_t *extra_comp = NULL;

    int64_t old_size = old_stream->size(old_stream->opaque);
    int64_t new_size = new_stream->size(new_stream->opaque);
    if (old_size < 0 || new_size < 0) {
        xeon_set_error(out_error, XEON_ERR_IO, "failed reading input file sizes");
        status = XEON_ERR_IO;
        goto cleanup;
    }
    /* libdivsufsort 32-bit 索引支持单文件至 ~2GB */
    if (old_size > (int64_t)(INT32_MAX - 1)) {
        xeon_set_error(out_error, XEON_ERR_FILE_TOO_LARGE, "old file exceeds 2 GiB suffix array limit");
        status = XEON_ERR_FILE_TOO_LARGE;
        goto cleanup;
    }

    xeon_report_progress(opts.progress_cb, opts.user_data, XEON_PHASE_READING, 0, old_size + new_size);
    status = read_entire_stream(old_stream, old_size, &old_buf, opts.cancel_cb, opts.user_data, out_error);
    if (status != XEON_OK) goto cleanup;

    xeon_report_progress(opts.progress_cb, opts.user_data, XEON_PHASE_READING, old_size, old_size + new_size);
    status = read_entire_stream(new_stream, new_size, &new_buf, opts.cancel_cb, opts.user_data, out_error);
    if (status != XEON_OK) goto cleanup;
    xeon_report_progress(opts.progress_cb, opts.user_data, XEON_PHASE_READING, old_size + new_size, old_size + new_size);

    /* 计算新旧文件 SHA-256（用于 XBSDIF20 内嵌校验与结果报告） */
    uint8_t old_digest[32], new_digest[32];
    {
        xeon_sha256_ctx_t sha;
        xeon_sha256_init(&sha);
        if (old_size > 0) xeon_sha256_update(&sha, old_buf, (size_t)old_size);
        xeon_sha256_final(&sha, old_digest);

        xeon_sha256_init(&sha);
        if (new_size > 0) xeon_sha256_update(&sha, new_buf, (size_t)new_size);
        xeon_sha256_final(&sha, new_digest);
    }

    if (xeon_is_cancelled(opts.cancel_cb, opts.user_data)) {
        xeon_set_error(out_error, XEON_ERR_CANCELLED, "diff cancelled before indexing");
        status = XEON_ERR_CANCELLED;
        goto cleanup;
    }

    /* 使用 libdivsufsort 构造后缀数组（内存仅需 4*(old_size+1) 字节，比原版 qsufsort 省 75% 内存） */
    xeon_report_progress(opts.progress_cb, opts.user_data, XEON_PHASE_INDEXING, 0, old_size);
    sa = (saidx_t *)malloc(((size_t)old_size + 1) * sizeof(saidx_t));
    if (!sa) {
        xeon_set_error(out_error, XEON_ERR_OOM, "failed to allocate suffix array (%lld entries)", (long long)old_size + 1);
        status = XEON_ERR_OOM;
        goto cleanup;
    }
    sa[0] = (saidx_t)old_size;
    if (old_size > 0) {
        if (divsufsort(old_buf, sa + 1, (saidx_t)old_size) != 0) {
            xeon_set_error(out_error, XEON_ERR_OOM, "libdivsufsort failed");
            status = XEON_ERR_OOM;
            goto cleanup;
        }
    }
    xeon_report_progress(opts.progress_cb, opts.user_data, XEON_PHASE_INDEXING, old_size, old_size);

    /* 三路流式压缩器：边算差分边实时压缩，避免再分配 2*new_size 的未压缩 db/eb 巨型数组 */
    ctrl_comp = xeon_compressor_create(opts.codec, opts.compression_level, &ctrl_out, out_error);
    diff_comp = xeon_compressor_create(opts.codec, opts.compression_level, &diff_out, out_error);
    extra_comp = xeon_compressor_create(opts.codec, opts.compression_level, &extra_out, out_error);
    if (!ctrl_comp || !diff_comp || !extra_comp) {
        status = (out_error && out_error->code != XEON_OK) ? out_error->code : XEON_ERR_OOM;
        goto cleanup;
    }

    diff_chunk = (uint8_t *)malloc(XEON_DIFF_TEMP_CHUNK);
    if (!diff_chunk) {
        xeon_set_error(out_error, XEON_ERR_OOM, "failed to allocate diff staging chunk");
        status = XEON_ERR_OOM;
        goto cleanup;
    }

    int64_t scan = 0;
    int64_t len = 0;
    int64_t pos = 0;
    int64_t lastscan = 0;
    int64_t lastpos = 0;
    int64_t lastoffset = 0;
    int64_t next_progress = 0;

    xeon_report_progress(opts.progress_cb, opts.user_data, XEON_PHASE_DIFFING, 0, new_size);

    while (scan < new_size) {
        if (xeon_is_cancelled(opts.cancel_cb, opts.user_data)) {
            xeon_set_error(out_error, XEON_ERR_CANCELLED, "diff cancelled during scan");
            status = XEON_ERR_CANCELLED;
            goto cleanup;
        }

        int64_t oldscore = 0;
        int64_t scsc;

        for (scsc = scan += len; scan < new_size; scan++) {
            if ((scan & 0x3FFF) == 0 && xeon_is_cancelled(opts.cancel_cb, opts.user_data)) {
                xeon_set_error(out_error, XEON_ERR_CANCELLED, "diff cancelled during search");
                status = XEON_ERR_CANCELLED;
                goto cleanup;
            }
            len = search_sa(sa, old_buf, old_size, new_buf + scan, new_size - scan, 0, old_size, &pos);

            for (; scsc < scan + len; scsc++) {
                if ((scsc + lastoffset >= 0) && (scsc + lastoffset < old_size) &&
                    (old_buf[scsc + lastoffset] == new_buf[scsc])) {
                    oldscore++;
                }
            }

            if (((len == oldscore) && (len != 0)) || (len > oldscore + 8)) {
                break;
            }

            if ((scan + lastoffset >= 0) && (scan + lastoffset < old_size) &&
                (old_buf[scan + lastoffset] == new_buf[scan])) {
                oldscore--;
            }
        }

        if ((len != oldscore) || (scan == new_size)) {
            int64_t s = 0, Sf = 0, lenf = 0;
            for (int64_t i = 0; (lastscan + i < scan) && (lastpos + i < old_size);) {
                if (old_buf[lastpos + i] == new_buf[lastscan + i]) s++;
                i++;
                if (s * 2 - i > Sf * 2 - lenf) {
                    Sf = s;
                    lenf = i;
                }
            }

            int64_t lenb = 0;
            if (scan < new_size) {
                s = 0;
                int64_t Sb = 0;
                for (int64_t i = 1; (scan >= lastscan + i) && (pos >= i); i++) {
                    if (old_buf[pos - i] == new_buf[scan - i]) s++;
                    if (s * 2 - i > Sb * 2 - lenb) {
                        Sb = s;
                        lenb = i;
                    }
                }
            }

            if (lastscan + lenf > scan - lenb) {
                int64_t overlap = (lastscan + lenf) - (scan - lenb);
                s = 0;
                int64_t Ss = 0, lens = 0;
                for (int64_t i = 0; i < overlap; i++) {
                    if (new_buf[lastscan + lenf - overlap + i] == old_buf[lastpos + lenf - overlap + i]) {
                        s++;
                    }
                    if (new_buf[scan - lenb + i] == old_buf[pos - lenb + i]) {
                        s--;
                    }
                    if (s > Ss) {
                        Ss = s;
                        lens = i + 1;
                    }
                }
                lenf += lens - overlap;
                lenb -= lens;
            }

            /* 流式写入 diff 块（模 256 差值） */
            int64_t written_diff = 0;
            while (written_diff < lenf) {
                int64_t rem = lenf - written_diff;
                size_t chunk = rem < XEON_DIFF_TEMP_CHUNK ? (size_t)rem : XEON_DIFF_TEMP_CHUNK;
                for (size_t k = 0; k < chunk; k++) {
                    diff_chunk[k] = (uint8_t)(new_buf[lastscan + written_diff + (int64_t)k] -
                                              old_buf[lastpos + written_diff + (int64_t)k]);
                }
                status = xeon_compressor_write(diff_comp, diff_chunk, chunk, out_error);
                if (status != XEON_OK) goto cleanup;
                written_diff += (int64_t)chunk;
            }

            /* 流式写入 extra 块 */
            int64_t extra_len = (scan - lenb) - (lastscan + lenf);
            if (extra_len > 0) {
                status = xeon_compressor_write(extra_comp, new_buf + lastscan + lenf, (size_t)extra_len, out_error);
                if (status != XEON_OK) goto cleanup;
            }

            /* 写入 24 字节控制三元组 (add_len, extra_len, seek_delta) */
            uint8_t ctrl_triplet[24];
            xeon_offtout(lenf, ctrl_triplet);
            xeon_offtout(extra_len, ctrl_triplet + 8);
            xeon_offtout((pos - lenb) - (lastpos + lenf), ctrl_triplet + 16);
            status = xeon_compressor_write(ctrl_comp, ctrl_triplet, 24, out_error);
            if (status != XEON_OK) goto cleanup;

            lastscan = scan - lenb;
            lastpos = pos - lenb;
            lastoffset = pos - scan;

            if (scan >= next_progress || scan == new_size) {
                xeon_report_progress(opts.progress_cb, opts.user_data, XEON_PHASE_DIFFING, scan, new_size);
                next_progress = scan + XEON_PROGRESS_STEP;
            }
        }
    }

    xeon_report_progress(opts.progress_cb, opts.user_data, XEON_PHASE_DIFFING, new_size, new_size);

    /* 收尾压缩流 */
    xeon_report_progress(opts.progress_cb, opts.user_data, XEON_PHASE_COMPRESSING, 0, 3);
    status = xeon_compressor_finish(ctrl_comp, out_error);
    if (status != XEON_OK) goto cleanup;
    xeon_report_progress(opts.progress_cb, opts.user_data, XEON_PHASE_COMPRESSING, 1, 3);

    status = xeon_compressor_finish(diff_comp, out_error);
    if (status != XEON_OK) goto cleanup;
    xeon_report_progress(opts.progress_cb, opts.user_data, XEON_PHASE_COMPRESSING, 2, 3);

    status = xeon_compressor_finish(extra_comp, out_error);
    if (status != XEON_OK) goto cleanup;
    xeon_report_progress(opts.progress_cb, opts.user_data, XEON_PHASE_COMPRESSING, 3, 3);

    /* 组装文件头并顺序写出，同时计算补丁文件本身的 SHA-256 */
    xeon_sha256_ctx_t patch_sha;
    xeon_sha256_init(&patch_sha);
    int64_t header_len = 0;

    if (opts.format == XEON_FORMAT_BSDIFF40) {
        uint8_t header[XEON_BSDIFF40_HEADER_SIZE];
        memcpy(header, XEON_MAGIC_BSDIFF40, 8);
        xeon_offtout((int64_t)ctrl_out.size, header + 8);
        xeon_offtout((int64_t)diff_out.size, header + 16);
        xeon_offtout(new_size, header + 24);
        header_len = XEON_BSDIFF40_HEADER_SIZE;

        status = xeon_stream_write_all(patch_stream, header, sizeof(header), out_error);
        if (status != XEON_OK) goto cleanup;
        xeon_sha256_update(&patch_sha, header, sizeof(header));
    } else {
        uint8_t header[XEON_XBSDIF20_HEADER_SIZE];
        memset(header, 0, sizeof(header));
        memcpy(header, XEON_MAGIC_XBSDIF20, 8);
        header[8] = (uint8_t)opts.codec;
        header[9] = XEON_XBSDIF20_FLAG_CHECKSUMS;
        xeon_put_le16(XEON_XBSDIF20_HEADER_SIZE, header + 10);
        /* header[12..15] reserved = 0 */
        xeon_put_le64(old_size, header + 16);
        xeon_put_le64(new_size, header + 24);
        xeon_put_le64((int64_t)ctrl_out.size, header + 32);
        xeon_put_le64((int64_t)diff_out.size, header + 40);
        xeon_put_le64((int64_t)extra_out.size, header + 48);
        memcpy(header + 56, new_digest, 32);
        memcpy(header + 88, old_digest, 8);
        header_len = XEON_XBSDIF20_HEADER_SIZE;

        status = xeon_stream_write_all(patch_stream, header, sizeof(header), out_error);
        if (status != XEON_OK) goto cleanup;
        xeon_sha256_update(&patch_sha, header, sizeof(header));
    }

    if (ctrl_out.size > 0) {
        status = xeon_stream_write_all(patch_stream, ctrl_out.data, ctrl_out.size, out_error);
        if (status != XEON_OK) goto cleanup;
        xeon_sha256_update(&patch_sha, ctrl_out.data, ctrl_out.size);
    }
    if (diff_out.size > 0) {
        status = xeon_stream_write_all(patch_stream, diff_out.data, diff_out.size, out_error);
        if (status != XEON_OK) goto cleanup;
        xeon_sha256_update(&patch_sha, diff_out.data, diff_out.size);
    }
    if (extra_out.size > 0) {
        status = xeon_stream_write_all(patch_stream, extra_out.data, extra_out.size, out_error);
        if (status != XEON_OK) goto cleanup;
        xeon_sha256_update(&patch_sha, extra_out.data, extra_out.size);
    }

    if (out_result) {
        uint8_t patch_digest[32];
        xeon_sha256_final(&patch_sha, patch_digest);
        memset(out_result, 0, sizeof(*out_result));
        out_result->format = opts.format;
        out_result->codec = opts.codec;
        out_result->old_size = old_size;
        out_result->new_size = new_size;
        out_result->ctrl_len = (int64_t)ctrl_out.size;
        out_result->diff_len = (int64_t)diff_out.size;
        out_result->extra_len = (int64_t)extra_out.size;
        out_result->patch_size = header_len + out_result->ctrl_len + out_result->diff_len + out_result->extra_len;
        xeon_bytes_to_hex(old_digest, 32, out_result->old_sha256_hex);
        xeon_bytes_to_hex(new_digest, 32, out_result->new_sha256_hex);
        xeon_bytes_to_hex(patch_digest, 32, out_result->patch_sha256_hex);
    }

cleanup:
    free(diff_chunk);
    xeon_compressor_destroy(ctrl_comp);
    xeon_compressor_destroy(diff_comp);
    xeon_compressor_destroy(extra_comp);
    xeon_byte_buf_free(&ctrl_out);
    xeon_byte_buf_free(&diff_out);
    xeon_byte_buf_free(&extra_out);
    free(sa);
    free(new_buf);
    free(old_buf);
    return status;
}
