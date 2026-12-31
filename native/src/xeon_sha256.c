#include "xeon_bsdiff_internal.h"

static const uint32_t K256[64] = {
    0x428a2f98U, 0x71374491U, 0xb5c0fbcfU, 0xe9b5dba5U,
    0x3956c25bU, 0x59f111f1U, 0x923f82a4U, 0xab1c5ed5U,
    0xd807aa98U, 0x12835b01U, 0x243185beU, 0x550c7dc3U,
    0x72be5d74U, 0x80deb1feU, 0x9bdc06a7U, 0xc19bf174U,
    0xe49b69c1U, 0xefbe4786U, 0x0fc19dc6U, 0x240ca1ccU,
    0x2de92c6fU, 0x4a7484aaU, 0x5cb0a9dcU, 0x76f988daU,
    0x983e5152U, 0xa831c66dU, 0xb00327c8U, 0xbf597fc7U,
    0xc6e00bf3U, 0xd5a79147U, 0x06ca6351U, 0x14292967U,
    0x27b70a85U, 0x2e1b2138U, 0x4d2c6dfcU, 0x53380d13U,
    0x650a7354U, 0x766a0abbU, 0x81c2c92eU, 0x92722c85U,
    0xa2bfe8a1U, 0xa81a664bU, 0xc24b8b70U, 0xc76c51a3U,
    0xd192e819U, 0xd6990624U, 0xf40e3585U, 0x106aa070U,
    0x19a4c116U, 0x1e376c08U, 0x2748774cU, 0x34b0bcb5U,
    0x391c0cb3U, 0x4ed8aa4aU, 0x5b9cca4fU, 0x682e6ff3U,
    0x748f82eeU, 0x78a5636fU, 0x84c87814U, 0x8cc70208U,
    0x90befffaU, 0xa4506cebU, 0xbef9a3f7U, 0xc67178f2U
};

static inline uint32_t rotr32(uint32_t x, uint32_t n) {
    return (x >> n) | (x << (32U - n));
}

static void xeon_sha256_transform(xeon_sha256_ctx_t *ctx, const uint8_t block[64]) {
    uint32_t m[64];
    for (int i = 0, j = 0; i < 16; ++i, j += 4) {
        m[i] = ((uint32_t)block[j] << 24) |
               ((uint32_t)block[j + 1] << 16) |
               ((uint32_t)block[j + 2] << 8) |
               ((uint32_t)block[j + 3]);
    }
    for (int i = 16; i < 64; ++i) {
        uint32_t s0 = rotr32(m[i - 15], 7) ^ rotr32(m[i - 15], 18) ^ (m[i - 15] >> 3);
        uint32_t s1 = rotr32(m[i - 2], 17) ^ rotr32(m[i - 2], 19) ^ (m[i - 2] >> 10);
        m[i] = m[i - 16] + s0 + m[i - 7] + s1;
    }

    uint32_t a = ctx->state[0];
    uint32_t b = ctx->state[1];
    uint32_t c = ctx->state[2];
    uint32_t d = ctx->state[3];
    uint32_t e = ctx->state[4];
    uint32_t f = ctx->state[5];
    uint32_t g = ctx->state[6];
    uint32_t h = ctx->state[7];

    for (int i = 0; i < 64; ++i) {
        uint32_t S1 = rotr32(e, 6) ^ rotr32(e, 11) ^ rotr32(e, 25);
        uint32_t ch = (e & f) ^ ((~e) & g);
        uint32_t t1 = h + S1 + ch + K256[i] + m[i];
        uint32_t S0 = rotr32(a, 2) ^ rotr32(a, 13) ^ rotr32(a, 22);
        uint32_t maj = (a & b) ^ (a & c) ^ (b & c);
        uint32_t t2 = S0 + maj;

        h = g;
        g = f;
        f = e;
        e = d + t1;
        d = c;
        c = b;
        b = a;
        a = t1 + t2;
    }

    ctx->state[0] += a;
    ctx->state[1] += b;
    ctx->state[2] += c;
    ctx->state[3] += d;
    ctx->state[4] += e;
    ctx->state[5] += f;
    ctx->state[6] += g;
    ctx->state[7] += h;
}

void xeon_sha256_init(xeon_sha256_ctx_t *ctx) {
    ctx->datalen = 0;
    ctx->bitlen = 0;
    ctx->state[0] = 0x6a09e667U;
    ctx->state[1] = 0xbb67ae85U;
    ctx->state[2] = 0x3c6ef372U;
    ctx->state[3] = 0xa54ff53aU;
    ctx->state[4] = 0x510e527fU;
    ctx->state[5] = 0x9b05688cU;
    ctx->state[6] = 0x1f83d9abU;
    ctx->state[7] = 0x5be0cd19U;
}

void xeon_sha256_update(xeon_sha256_ctx_t *ctx, const uint8_t *data, size_t len) {
    if (!data || len == 0) {
        return;
    }
    size_t offset = 0;
    if (ctx->datalen > 0) {
        size_t need = 64 - ctx->datalen;
        size_t copy = len < need ? len : need;
        memcpy(ctx->data + ctx->datalen, data, copy);
        ctx->datalen += copy;
        offset += copy;
        if (ctx->datalen == 64) {
            xeon_sha256_transform(ctx, ctx->data);
            ctx->bitlen += 512;
            ctx->datalen = 0;
        }
    }
    while (len - offset >= 64) {
        xeon_sha256_transform(ctx, data + offset);
        ctx->bitlen += 512;
        offset += 64;
    }
    if (offset < len) {
        size_t rem = len - offset;
        memcpy(ctx->data, data + offset, rem);
        ctx->datalen = rem;
    }
}

void xeon_sha256_final(xeon_sha256_ctx_t *ctx, uint8_t hash[32]) {
    size_t i = ctx->datalen;
    ctx->bitlen += (uint64_t)ctx->datalen * 8ULL;

    if (i < 56) {
        ctx->data[i++] = 0x80U;
        while (i < 56) {
            ctx->data[i++] = 0x00U;
        }
    } else {
        ctx->data[i++] = 0x80U;
        while (i < 64) {
            ctx->data[i++] = 0x00U;
        }
        xeon_sha256_transform(ctx, ctx->data);
        memset(ctx->data, 0, 56);
    }

    for (int shift = 56, idx = 56; idx < 64; shift -= 8, idx++) {
        ctx->data[idx] = (uint8_t)((ctx->bitlen >> shift) & 0xFFU);
    }
    xeon_sha256_transform(ctx, ctx->data);

    for (int s = 0; s < 8; ++s) {
        hash[s * 4] = (uint8_t)((ctx->state[s] >> 24) & 0xFFU);
        hash[s * 4 + 1] = (uint8_t)((ctx->state[s] >> 16) & 0xFFU);
        hash[s * 4 + 2] = (uint8_t)((ctx->state[s] >> 8) & 0xFFU);
        hash[s * 4 + 3] = (uint8_t)(ctx->state[s] & 0xFFU);
    }
}

void xeon_bytes_to_hex(const uint8_t *bytes, size_t len, char *out_hex) {
    static const char HEX[] = "0123456789abcdef";
    for (size_t i = 0; i < len; ++i) {
        out_hex[i * 2] = HEX[(bytes[i] >> 4) & 0x0FU];
        out_hex[i * 2 + 1] = HEX[bytes[i] & 0x0FU];
    }
    out_hex[len * 2] = '\0';
}

int xeon_hex_equals_ci(const char *a, const char *b, size_t len) {
    if (!a || !b) {
        return 0;
    }
    for (size_t i = 0; i < len; ++i) {
        char ca = a[i];
        char cb = b[i];
        if (ca == '\0' || cb == '\0') {
            return 0;
        }
        if (ca >= 'A' && ca <= 'F') ca = (char)(ca - 'A' + 'a');
        if (cb >= 'A' && cb <= 'F') cb = (char)(cb - 'A' + 'a');
        if (ca != cb) {
            return 0;
        }
    }
    return a[len] == '\0' && b[len] == '\0';
}

void xeon_sha256_memory(const uint8_t *data, size_t size, char out_hex[65]) {
    if (!out_hex) {
        return;
    }
    xeon_sha256_ctx_t ctx;
    uint8_t digest[32];
    xeon_sha256_init(&ctx);
    if (data && size > 0) {
        xeon_sha256_update(&ctx, data, size);
    }
    xeon_sha256_final(&ctx, digest);
    xeon_bytes_to_hex(digest, 32, out_hex);
}

xeon_status_t xeon_sha256_file(const char *file_path, char out_hex[65], xeon_error_detail_t *out_error) {
    if (!file_path || !out_hex) {
        xeon_set_error(out_error, XEON_ERR_INVALID_ARG, "file_path or out_hex is null");
        return XEON_ERR_INVALID_ARG;
    }
    xeon_stream_t stream;
    xeon_status_t st = xeon_stream_open_file_read(&stream, file_path, out_error);
    if (st != XEON_OK) {
        return st;
    }

    uint8_t *buf = (uint8_t *)malloc(XEON_IO_CHUNK_SIZE);
    if (!buf) {
        xeon_stream_close_file(&stream);
        xeon_set_error(out_error, XEON_ERR_OOM, "failed to allocate sha256 read buffer");
        return XEON_ERR_OOM;
    }

    xeon_sha256_ctx_t ctx;
    xeon_sha256_init(&ctx);
    for (;;) {
        int64_t n = stream.read(stream.opaque, buf, XEON_IO_CHUNK_SIZE);
        if (n < 0) {
            free(buf);
            xeon_stream_close_file(&stream);
            xeon_set_error(out_error, XEON_ERR_IO, "failed reading file for sha256: %s", file_path);
            return XEON_ERR_IO;
        }
        if (n == 0) {
            break;
        }
        xeon_sha256_update(&ctx, buf, (size_t)n);
    }

    uint8_t digest[32];
    xeon_sha256_final(&ctx, digest);
    xeon_bytes_to_hex(digest, 32, out_hex);
    free(buf);
    xeon_stream_close_file(&stream);
    return XEON_OK;
}
