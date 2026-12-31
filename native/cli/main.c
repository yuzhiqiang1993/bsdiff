#include "xeon_bsdiff.h"
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

static void print_usage(const char *prog) {
    fprintf(stderr,
            "XeonBsDiff CLI 2.0.0\n"
            "Usage:\n"
            "  %s diff <old> <new> <patch> [--format bsdiff40|xbsdif20] [--codec bzip2|zstd|none] [--level N]\n"
            "  %s patch <old> <patch> <output> [--no-verify] [--expect-sha256 HEX]\n"
            "  %s inspect <patch>\n"
            "  %s sha256 <file>\n",
            prog, prog, prog, prog);
}

static const char *format_str(xeon_patch_format_t f) {
    return f == XEON_FORMAT_BSDIFF40 ? "BSDIFF40" : (f == XEON_FORMAT_XBSDIF20 ? "XBSDIF20" : "UNKNOWN");
}

static const char *codec_str(xeon_codec_type_t c) {
    switch (c) {
        case XEON_CODEC_BZIP2: return "BZIP2";
        case XEON_CODEC_ZSTD: return "ZSTD";
        case XEON_CODEC_NONE: return "NONE";
        default: return "UNKNOWN";
    }
}

int main(int argc, char *argv[]) {
    if (argc < 2) {
        print_usage(argv[0]);
        return 1;
    }

    const char *cmd = argv[1];
    xeon_error_detail_t err;
    memset(&err, 0, sizeof(err));

    if (strcmp(cmd, "diff") == 0) {
        if (argc < 5) {
            print_usage(argv[0]);
            return 1;
        }
        xeon_diff_options_t opts;
        xeon_diff_options_init(&opts);
        int format_explicit = 0;

        for (int i = 5; i < argc; i++) {
            if (strcmp(argv[i], "--format") == 0 && i + 1 < argc) {
                i++;
                format_explicit = 1;
                if (strcmp(argv[i], "bsdiff40") == 0) opts.format = XEON_FORMAT_BSDIFF40;
                else if (strcmp(argv[i], "xbsdif20") == 0) opts.format = XEON_FORMAT_XBSDIF20;
                else {
                    fprintf(stderr, "Unknown format: %s\n", argv[i]);
                    return 1;
                }
            } else if (strcmp(argv[i], "--codec") == 0 && i + 1 < argc) {
                i++;
                if (strcmp(argv[i], "bzip2") == 0) opts.codec = XEON_CODEC_BZIP2;
                else if (strcmp(argv[i], "zstd") == 0) {
                    opts.codec = XEON_CODEC_ZSTD;
                    if (!format_explicit) opts.format = XEON_FORMAT_XBSDIF20;
                } else if (strcmp(argv[i], "none") == 0) {
                    opts.codec = XEON_CODEC_NONE;
                    if (!format_explicit) opts.format = XEON_FORMAT_XBSDIF20;
                } else {
                    fprintf(stderr, "Unknown codec: %s\n", argv[i]);
                    return 1;
                }
            } else if (strcmp(argv[i], "--level") == 0 && i + 1 < argc) {
                opts.compression_level = atoi(argv[++i]);
            }
        }

        xeon_diff_result_t res;
        xeon_status_t st = xeon_diff_file(argv[2], argv[3], argv[4], &opts, &res, &err);
        if (st != XEON_OK) {
            fprintf(stderr, "diff failed [%s]: %s\n", xeon_status_name(st), err.message);
            return 2;
        }
        printf("format=%s codec=%s old=%lld new=%lld patch=%lld (ctrl=%lld diff=%lld extra=%lld)\nnew_sha256=%s\npatch_sha256=%s\n",
               format_str(res.format), codec_str(res.codec),
               (long long)res.old_size, (long long)res.new_size, (long long)res.patch_size,
               (long long)res.ctrl_len, (long long)res.diff_len, (long long)res.extra_len,
               res.new_sha256_hex, res.patch_sha256_hex);
        return 0;
    }

    if (strcmp(cmd, "patch") == 0) {
        if (argc < 5) {
            print_usage(argv[0]);
            return 1;
        }
        xeon_patch_options_t opts;
        xeon_patch_options_init(&opts);
        for (int i = 5; i < argc; i++) {
            if (strcmp(argv[i], "--no-verify") == 0) {
                opts.verify_embedded_checksum = 0;
            } else if (strcmp(argv[i], "--expect-sha256") == 0 && i + 1 < argc) {
                opts.expected_new_sha256_hex = argv[++i];
            }
        }
        xeon_patch_result_t res;
        xeon_status_t st = xeon_patch_file(argv[2], argv[3], argv[4], &opts, &res, &err);
        if (st != XEON_OK) {
            fprintf(stderr, "patch failed [%s]: %s\n", xeon_status_name(st), err.message);
            return 2;
        }
        printf("format=%s codec=%s old=%lld patch=%lld new=%lld verified=%d\nnew_sha256=%s\n",
               format_str(res.format), codec_str(res.codec),
               (long long)res.old_size, (long long)res.patch_size, (long long)res.new_size,
               res.checksum_verified, res.new_sha256_hex);
        return 0;
    }

    if (strcmp(cmd, "inspect") == 0) {
        if (argc < 3) {
            print_usage(argv[0]);
            return 1;
        }
        xeon_patch_info_t info;
        xeon_status_t st = xeon_inspect_file(argv[2], &info, &err);
        if (st != XEON_OK) {
            fprintf(stderr, "inspect failed [%s]: %s\n", xeon_status_name(st), err.message);
            return 2;
        }
        printf("format=%s codec=%s patch=%lld old=%lld new=%lld ctrl=%lld diff=%lld extra=%lld checksums=%d\n",
               format_str(info.format), codec_str(info.codec),
               (long long)info.patch_size, (long long)info.old_size, (long long)info.new_size,
               (long long)info.ctrl_len, (long long)info.diff_len, (long long)info.extra_len,
               info.has_checksums);
        if (info.has_checksums) {
            printf("old_sha256_prefix=%s\nnew_sha256=%s\n", info.old_sha256_prefix_hex, info.new_sha256_hex);
        }
        return 0;
    }

    if (strcmp(cmd, "sha256") == 0) {
        if (argc < 3) {
            print_usage(argv[0]);
            return 1;
        }
        char hex[65];
        xeon_status_t st = xeon_sha256_file(argv[2], hex, &err);
        if (st != XEON_OK) {
            fprintf(stderr, "sha256 failed [%s]: %s\n", xeon_status_name(st), err.message);
            return 2;
        }
        printf("%s\n", hex);
        return 0;
    }

    print_usage(argv[0]);
    return 1;
}
