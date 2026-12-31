#include "xeon_bsdiff_internal.h"
#include "bzlib.h"
#include "zstd.h"

#define XEON_CODEC_BUF_SIZE (32 * 1024)

/* ============================================================================
 * 动态字节缓冲区
 * ============================================================================ */
void xeon_byte_buf_init(xeon_byte_buf_t *buf) {
    buf->data = NULL;
    buf->size = 0;
    buf->capacity = 0;
}

void xeon_byte_buf_free(xeon_byte_buf_t *buf) {
    if (buf && buf->data) {
        free(buf->data);
        buf->data = NULL;
        buf->size = 0;
        buf->capacity = 0;
    }
}

int xeon_byte_buf_append(xeon_byte_buf_t *buf, const uint8_t *data, size_t len) {
    if (len == 0) {
        return 0;
    }
    if (SIZE_MAX - buf->size < len) {
        return -1;
    }
    size_t required = buf->size + len;
    if (required > buf->capacity) {
        size_t new_cap = buf->capacity == 0 ? 4096 : buf->capacity;
        while (new_cap < required) {
            if (new_cap > SIZE_MAX / 2) {
                new_cap = required;
                break;
            }
            new_cap *= 2;
        }
        uint8_t *grown = (uint8_t *)realloc(buf->data, new_cap);
        if (!grown) {
            return -1;
        }
        buf->data = grown;
        buf->capacity = new_cap;
    }
    memcpy(buf->data + buf->size, data, len);
    buf->size += len;
    return 0;
}

/* ============================================================================
 * 压缩器
 * ============================================================================ */
struct xeon_compressor {
    xeon_codec_type_t codec;
    xeon_byte_buf_t *out_buf;
    uint8_t scratch[XEON_CODEC_BUF_SIZE];
    int finished;
    union {
        bz_stream bz;
        ZSTD_CCtx *zstd;
    } impl;
};

xeon_compressor_t *xeon_compressor_create(
    xeon_codec_type_t codec,
    int level,
    xeon_byte_buf_t *out_buf,
    xeon_error_detail_t *err
) {
    if (!out_buf) {
        xeon_set_error(err, XEON_ERR_INVALID_ARG, "compressor output buffer is null");
        return NULL;
    }
    xeon_compressor_t *c = (xeon_compressor_t *)calloc(1, sizeof(xeon_compressor_t));
    if (!c) {
        xeon_set_error(err, XEON_ERR_OOM, "failed to allocate compressor");
        return NULL;
    }
    c->codec = codec;
    c->out_buf = out_buf;

    if (codec == XEON_CODEC_BZIP2) {
        int block_size = (level >= 1 && level <= 9) ? level : 9;
        int ret = BZ2_bzCompressInit(&c->impl.bz, block_size, 0, 0);
        if (ret != BZ_OK) {
            free(c);
            xeon_set_error(err, XEON_ERR_CODEC, "BZ2_bzCompressInit failed: %d", ret);
            return NULL;
        }
    } else if (codec == XEON_CODEC_ZSTD) {
        c->impl.zstd = ZSTD_createCCtx();
        if (!c->impl.zstd) {
            free(c);
            xeon_set_error(err, XEON_ERR_OOM, "ZSTD_createCCtx failed");
            return NULL;
        }
        int zlevel = (level == 0) ? 3 : level;
        if (zlevel < ZSTD_minCLevel()) zlevel = ZSTD_minCLevel();
        if (zlevel > ZSTD_maxCLevel()) zlevel = ZSTD_maxCLevel();
        size_t zret = ZSTD_CCtx_setParameter(c->impl.zstd, ZSTD_c_compressionLevel, zlevel);
        if (ZSTD_isError(zret)) {
            ZSTD_freeCCtx(c->impl.zstd);
            free(c);
            xeon_set_error(err, XEON_ERR_CODEC, "ZSTD set level failed: %s", ZSTD_getErrorName(zret));
            return NULL;
        }
    } else if (codec == XEON_CODEC_NONE) {
        /* 无需初始化 */
    } else {
        free(c);
        xeon_set_error(err, XEON_ERR_UNSUPPORTED_FORMAT, "unsupported codec: %d", (int)codec);
        return NULL;
    }
    return c;
}

xeon_status_t xeon_compressor_write(
    xeon_compressor_t *comp,
    const uint8_t *data,
    size_t len,
    xeon_error_detail_t *err
) {
    if (!comp || (!data && len > 0)) {
        xeon_set_error(err, XEON_ERR_INVALID_ARG, "invalid compressor write arguments");
        return XEON_ERR_INVALID_ARG;
    }
    if (len == 0) {
        return XEON_OK;
    }
    if (comp->codec == XEON_CODEC_NONE) {
        if (xeon_byte_buf_append(comp->out_buf, data, len) != 0) {
            xeon_set_error(err, XEON_ERR_OOM, "out of memory appending raw compressed block");
            return XEON_ERR_OOM;
        }
        return XEON_OK;
    }
    if (comp->codec == XEON_CODEC_BZIP2) {
        size_t offset = 0;
        while (offset < len) {
            size_t chunk = len - offset;
            if (chunk > (size_t)UINT32_MAX) {
                chunk = (size_t)UINT32_MAX;
            }
            comp->impl.bz.next_in = (char *)(data + offset);
            comp->impl.bz.avail_in = (unsigned int)chunk;
            while (comp->impl.bz.avail_in > 0) {
                comp->impl.bz.next_out = (char *)comp->scratch;
                comp->impl.bz.avail_out = (unsigned int)sizeof(comp->scratch);
                int ret = BZ2_bzCompress(&comp->impl.bz, BZ_RUN);
                if (ret != BZ_RUN_OK) {
                    xeon_set_error(err, XEON_ERR_CODEC, "BZ2_bzCompress failed: %d", ret);
                    return XEON_ERR_CODEC;
                }
                size_t produced = sizeof(comp->scratch) - comp->impl.bz.avail_out;
                if (produced > 0 && xeon_byte_buf_append(comp->out_buf, comp->scratch, produced) != 0) {
                    xeon_set_error(err, XEON_ERR_OOM, "out of memory storing bzip2 output");
                    return XEON_ERR_OOM;
                }
            }
            offset += chunk;
        }
        return XEON_OK;
    }
    if (comp->codec == XEON_CODEC_ZSTD) {
        ZSTD_inBuffer input = { data, len, 0 };
        while (input.pos < input.size) {
            ZSTD_outBuffer output = { comp->scratch, sizeof(comp->scratch), 0 };
            size_t ret = ZSTD_compressStream2(comp->impl.zstd, &output, &input, ZSTD_e_continue);
            if (ZSTD_isError(ret)) {
                xeon_set_error(err, XEON_ERR_CODEC, "ZSTD_compressStream2 failed: %s", ZSTD_getErrorName(ret));
                return XEON_ERR_CODEC;
            }
            if (output.pos > 0 && xeon_byte_buf_append(comp->out_buf, comp->scratch, output.pos) != 0) {
                xeon_set_error(err, XEON_ERR_OOM, "out of memory storing zstd output");
                return XEON_ERR_OOM;
            }
        }
        return XEON_OK;
    }
    return XEON_ERR_UNSUPPORTED_FORMAT;
}

xeon_status_t xeon_compressor_finish(xeon_compressor_t *comp, xeon_error_detail_t *err) {
    if (!comp) {
        return XEON_ERR_INVALID_ARG;
    }
    if (comp->finished) {
        return XEON_OK;
    }
    if (comp->codec == XEON_CODEC_BZIP2) {
        comp->impl.bz.next_in = NULL;
        comp->impl.bz.avail_in = 0;
        for (;;) {
            comp->impl.bz.next_out = (char *)comp->scratch;
            comp->impl.bz.avail_out = (unsigned int)sizeof(comp->scratch);
            int ret = BZ2_bzCompress(&comp->impl.bz, BZ_FINISH);
            if (ret != BZ_FINISH_OK && ret != BZ_STREAM_END) {
                xeon_set_error(err, XEON_ERR_CODEC, "BZ2_bzCompress(BZ_FINISH) failed: %d", ret);
                return XEON_ERR_CODEC;
            }
            size_t produced = sizeof(comp->scratch) - comp->impl.bz.avail_out;
            if (produced > 0 && xeon_byte_buf_append(comp->out_buf, comp->scratch, produced) != 0) {
                xeon_set_error(err, XEON_ERR_OOM, "out of memory finishing bzip2 stream");
                return XEON_ERR_OOM;
            }
            if (ret == BZ_STREAM_END) {
                break;
            }
        }
    } else if (comp->codec == XEON_CODEC_ZSTD) {
        ZSTD_inBuffer input = { NULL, 0, 0 };
        size_t remaining = 1;
        while (remaining != 0) {
            ZSTD_outBuffer output = { comp->scratch, sizeof(comp->scratch), 0 };
            remaining = ZSTD_compressStream2(comp->impl.zstd, &output, &input, ZSTD_e_end);
            if (ZSTD_isError(remaining)) {
                xeon_set_error(err, XEON_ERR_CODEC, "ZSTD_compressStream2(end) failed: %s", ZSTD_getErrorName(remaining));
                return XEON_ERR_CODEC;
            }
            if (output.pos > 0 && xeon_byte_buf_append(comp->out_buf, comp->scratch, output.pos) != 0) {
                xeon_set_error(err, XEON_ERR_OOM, "out of memory finishing zstd stream");
                return XEON_ERR_OOM;
            }
        }
    }
    comp->finished = 1;
    return XEON_OK;
}

void xeon_compressor_destroy(xeon_compressor_t *comp) {
    if (!comp) {
        return;
    }
    if (comp->codec == XEON_CODEC_BZIP2) {
        BZ2_bzCompressEnd(&comp->impl.bz);
    } else if (comp->codec == XEON_CODEC_ZSTD && comp->impl.zstd) {
        ZSTD_freeCCtx(comp->impl.zstd);
    }
    free(comp);
}

/* ============================================================================
 * 解压器（通过 xeon_slice_reader 按块从单一 patch 流读取）
 * ============================================================================ */
struct xeon_decompressor {
    xeon_codec_type_t codec;
    xeon_slice_reader_t *reader;
    uint8_t in_buf[XEON_CODEC_BUF_SIZE];
    size_t in_pos;
    size_t in_size;
    int stream_ended;
    union {
        bz_stream bz;
        ZSTD_DCtx *zstd;
    } impl;
};

static int64_t slice_refill(xeon_decompressor_t *d, xeon_error_detail_t *err) {
    xeon_slice_reader_t *r = d->reader;
    if (r->cursor >= r->end) {
        return 0;
    }
    if (r->stream->seek(r->stream->opaque, r->cursor) != 0) {
        xeon_set_error(err, XEON_ERR_IO, "failed seeking patch stream to offset %lld", (long long)r->cursor);
        return -1;
    }
    int64_t avail = r->end - r->cursor;
    size_t to_read = (avail < (int64_t)sizeof(d->in_buf)) ? (size_t)avail : sizeof(d->in_buf);
    int64_t n = r->stream->read(r->stream->opaque, d->in_buf, to_read);
    if (n < 0) {
        xeon_set_error(err, XEON_ERR_IO, "failed reading patch stream at offset %lld", (long long)r->cursor);
        return -1;
    }
    r->cursor += n;
    d->in_pos = 0;
    d->in_size = (size_t)n;
    return n;
}

xeon_decompressor_t *xeon_decompressor_create(
    xeon_codec_type_t codec,
    xeon_slice_reader_t *reader,
    xeon_error_detail_t *err
) {
    if (!reader || !reader->stream) {
        xeon_set_error(err, XEON_ERR_INVALID_ARG, "decompressor reader is null");
        return NULL;
    }
    xeon_decompressor_t *d = (xeon_decompressor_t *)calloc(1, sizeof(xeon_decompressor_t));
    if (!d) {
        xeon_set_error(err, XEON_ERR_OOM, "failed to allocate decompressor");
        return NULL;
    }
    d->codec = codec;
    d->reader = reader;

    if (codec == XEON_CODEC_BZIP2) {
        int ret = BZ2_bzDecompressInit(&d->impl.bz, 0, 0);
        if (ret != BZ_OK) {
            free(d);
            xeon_set_error(err, XEON_ERR_CODEC, "BZ2_bzDecompressInit failed: %d", ret);
            return NULL;
        }
    } else if (codec == XEON_CODEC_ZSTD) {
        d->impl.zstd = ZSTD_createDCtx();
        if (!d->impl.zstd) {
            free(d);
            xeon_set_error(err, XEON_ERR_OOM, "ZSTD_createDCtx failed");
            return NULL;
        }
    } else if (codec == XEON_CODEC_NONE) {
        /* 无需初始化 */
    } else {
        free(d);
        xeon_set_error(err, XEON_ERR_UNSUPPORTED_FORMAT, "unsupported codec: %d", (int)codec);
        return NULL;
    }
    return d;
}

xeon_status_t xeon_decompressor_read_exact(
    xeon_decompressor_t *d,
    uint8_t *out,
    size_t exact_len,
    xeon_error_detail_t *err
) {
    if (exact_len == 0) {
        return XEON_OK;
    }
    if (!d || !out) {
        xeon_set_error(err, XEON_ERR_INVALID_ARG, "invalid decompressor read arguments");
        return XEON_ERR_INVALID_ARG;
    }

    size_t filled = 0;

    if (d->codec == XEON_CODEC_NONE) {
        while (filled < exact_len) {
            if (d->in_pos == d->in_size) {
                int64_t n = slice_refill(d, err);
                if (n < 0) return XEON_ERR_IO;
                if (n == 0) {
                    xeon_set_error(err, XEON_ERR_CORRUPT_PATCH, "unexpected EOF in uncompressed patch section");
                    return XEON_ERR_CORRUPT_PATCH;
                }
            }
            size_t avail = d->in_size - d->in_pos;
            size_t take = (exact_len - filled < avail) ? (exact_len - filled) : avail;
            memcpy(out + filled, d->in_buf + d->in_pos, take);
            d->in_pos += take;
            filled += take;
        }
        return XEON_OK;
    }

    if (d->codec == XEON_CODEC_BZIP2) {
        while (filled < exact_len) {
            if (d->stream_ended) {
                xeon_set_error(err, XEON_ERR_CORRUPT_PATCH, "bzip2 stream ended before expected byte count");
                return XEON_ERR_CORRUPT_PATCH;
            }
            if (d->impl.bz.avail_in == 0) {
                int64_t n = slice_refill(d, err);
                if (n < 0) return XEON_ERR_IO;
                if (n == 0) {
                    xeon_set_error(err, XEON_ERR_CORRUPT_PATCH, "truncated bzip2 stream in patch");
                    return XEON_ERR_CORRUPT_PATCH;
                }
                d->impl.bz.next_in = (char *)d->in_buf;
                d->impl.bz.avail_in = (unsigned int)d->in_size;
            }
            size_t want = exact_len - filled;
            if (want > (size_t)UINT32_MAX) {
                want = (size_t)UINT32_MAX;
            }
            d->impl.bz.next_out = (char *)(out + filled);
            d->impl.bz.avail_out = (unsigned int)want;
            int ret = BZ2_bzDecompress(&d->impl.bz);
            size_t produced = want - d->impl.bz.avail_out;
            filled += produced;
            if (ret == BZ_STREAM_END) {
                d->stream_ended = 1;
            } else if (ret != BZ_OK) {
                xeon_set_error(err, XEON_ERR_CORRUPT_PATCH, "bzip2 decompression error: %d", ret);
                return XEON_ERR_CORRUPT_PATCH;
            }
        }
        return XEON_OK;
    }

    if (d->codec == XEON_CODEC_ZSTD) {
        while (filled < exact_len) {
            ZSTD_outBuffer output = { out + filled, exact_len - filled, 0 };
            if (d->in_pos == d->in_size) {
                int64_t n = slice_refill(d, err);
                if (n < 0) return XEON_ERR_IO;
                if (n == 0) {
                    /* 尝试刷新可能滞留在 zstd 内部缓冲区的剩余输出 */
                    ZSTD_inBuffer empty_in = { NULL, 0, 0 };
                    size_t ret = ZSTD_decompressStream(d->impl.zstd, &output, &empty_in);
                    if (ZSTD_isError(ret)) {
                        xeon_set_error(err, XEON_ERR_CORRUPT_PATCH, "zstd decompress error: %s", ZSTD_getErrorName(ret));
                        return XEON_ERR_CORRUPT_PATCH;
                    }
                    filled += output.pos;
                    if (output.pos == 0 && filled < exact_len) {
                        xeon_set_error(err, XEON_ERR_CORRUPT_PATCH, "truncated zstd stream in patch");
                        return XEON_ERR_CORRUPT_PATCH;
                    }
                    continue;
                }
            }
            ZSTD_inBuffer input = { d->in_buf, d->in_size, d->in_pos };
            size_t ret = ZSTD_decompressStream(d->impl.zstd, &output, &input);
            if (ZSTD_isError(ret)) {
                xeon_set_error(err, XEON_ERR_CORRUPT_PATCH, "zstd decompress error: %s", ZSTD_getErrorName(ret));
                return XEON_ERR_CORRUPT_PATCH;
            }
            d->in_pos = input.pos;
            filled += output.pos;
        }
        return XEON_OK;
    }

    return XEON_ERR_UNSUPPORTED_FORMAT;
}

void xeon_decompressor_destroy(xeon_decompressor_t *decomp) {
    if (!decomp) {
        return;
    }
    if (decomp->codec == XEON_CODEC_BZIP2) {
        BZ2_bzDecompressEnd(&decomp->impl.bz);
    } else if (decomp->codec == XEON_CODEC_ZSTD && decomp->impl.zstd) {
        ZSTD_freeDCtx(decomp->impl.zstd);
    }
    free(decomp);
}
