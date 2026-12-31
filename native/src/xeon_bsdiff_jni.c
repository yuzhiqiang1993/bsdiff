#include <jni.h>
#include "xeon_bsdiff.h"
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

typedef struct jni_callback_ctx {
    JNIEnv *env;
    jobject callback;
    jmethodID on_progress_mid;
    jmethodID is_cancelled_mid;
    int cached_cancelled;
} jni_callback_ctx_t;

static void jni_progress_trampoline(
    void *user_data,
    xeon_phase_t phase,
    int64_t processed,
    int64_t total
) {
    jni_callback_ctx_t *ctx = (jni_callback_ctx_t *)user_data;
    if (!ctx || !ctx->callback || !ctx->on_progress_mid || ctx->cached_cancelled) {
        return;
    }
    (*ctx->env)->CallVoidMethod(
        ctx->env,
        ctx->callback,
        ctx->on_progress_mid,
        (jint)phase,
        (jlong)processed,
        (jlong)total
    );
    if ((*ctx->env)->ExceptionCheck(ctx->env)) {
        (*ctx->env)->ExceptionClear(ctx->env);
        ctx->cached_cancelled = 1;
    }
}

static int jni_cancel_trampoline(void *user_data) {
    jni_callback_ctx_t *ctx = (jni_callback_ctx_t *)user_data;
    if (!ctx || !ctx->callback || !ctx->is_cancelled_mid) {
        return 0;
    }
    if (ctx->cached_cancelled) {
        return 1;
    }
    jboolean cancelled = (*ctx->env)->CallBooleanMethod(ctx->env, ctx->callback, ctx->is_cancelled_mid);
    if ((*ctx->env)->ExceptionCheck(ctx->env)) {
        (*ctx->env)->ExceptionClear(ctx->env);
        ctx->cached_cancelled = 1;
        return 1;
    }
    if (cancelled == JNI_TRUE) {
        ctx->cached_cancelled = 1;
        return 1;
    }
    return 0;
}

static void init_jni_callback(JNIEnv *env, jobject callback, jni_callback_ctx_t *ctx) {
    memset(ctx, 0, sizeof(*ctx));
    ctx->env = env;
    ctx->callback = callback;
    if (!callback) {
        return;
    }
    jclass cls = (*env)->GetObjectClass(env, callback);
    if (!cls) {
        return;
    }
    ctx->on_progress_mid = (*env)->GetMethodID(env, cls, "onProgress", "(IJJ)V");
    ctx->is_cancelled_mid = (*env)->GetMethodID(env, cls, "isCancelled", "()Z");
    (*env)->DeleteLocalRef(env, cls);
}

static void set_str_slot(JNIEnv *env, jobjectArray arr, jsize idx, const char *str) {
    if (!arr) return;
    jstring js = (*env)->NewStringUTF(env, str ? str : "");
    (*env)->SetObjectArrayElement(env, arr, idx, js);
    (*env)->DeleteLocalRef(env, js);
}

static void fill_diff_outputs(
    JNIEnv *env,
    xeon_status_t st,
    const xeon_diff_result_t *res,
    const xeon_error_detail_t *err,
    jlongArray out_longs,
    jobjectArray out_strings
) {
    if (out_longs && st == XEON_OK && res) {
        jlong vals[8] = {
            (jlong)res->format,
            (jlong)res->codec,
            (jlong)res->old_size,
            (jlong)res->new_size,
            (jlong)res->patch_size,
            (jlong)res->ctrl_len,
            (jlong)res->diff_len,
            (jlong)res->extra_len
        };
        (*env)->SetLongArrayRegion(env, out_longs, 0, 8, vals);
    }
    if (out_strings) {
        if (st == XEON_OK && res) {
            set_str_slot(env, out_strings, 0, res->old_sha256_hex);
            set_str_slot(env, out_strings, 1, res->new_sha256_hex);
            set_str_slot(env, out_strings, 2, res->patch_sha256_hex);
            set_str_slot(env, out_strings, 3, "");
        } else {
            set_str_slot(env, out_strings, 3, err ? err->message : xeon_status_name(st));
        }
    }
}

static void fill_patch_outputs(
    JNIEnv *env,
    xeon_status_t st,
    const xeon_patch_result_t *res,
    const xeon_error_detail_t *err,
    jlongArray out_longs,
    jobjectArray out_strings
) {
    if (out_longs && st == XEON_OK && res) {
        jlong vals[6] = {
            (jlong)res->format,
            (jlong)res->codec,
            (jlong)res->old_size,
            (jlong)res->patch_size,
            (jlong)res->new_size,
            (jlong)res->checksum_verified
        };
        (*env)->SetLongArrayRegion(env, out_longs, 0, 6, vals);
    }
    if (out_strings) {
        if (st == XEON_OK && res) {
            set_str_slot(env, out_strings, 0, res->new_sha256_hex);
            set_str_slot(env, out_strings, 1, "");
        } else {
            set_str_slot(env, out_strings, 1, err ? err->message : xeon_status_name(st));
        }
    }
}

static void fill_inspect_outputs(
    JNIEnv *env,
    xeon_status_t st,
    const xeon_patch_info_t *info,
    const xeon_error_detail_t *err,
    jlongArray out_longs,
    jobjectArray out_strings
) {
    if (out_longs && st == XEON_OK && info) {
        jlong vals[9] = {
            (jlong)info->format,
            (jlong)info->codec,
            (jlong)info->has_checksums,
            (jlong)info->patch_size,
            (jlong)info->old_size,
            (jlong)info->new_size,
            (jlong)info->ctrl_len,
            (jlong)info->diff_len,
            (jlong)info->extra_len
        };
        (*env)->SetLongArrayRegion(env, out_longs, 0, 9, vals);
    }
    if (out_strings) {
        if (st == XEON_OK && info) {
            set_str_slot(env, out_strings, 0, info->new_sha256_hex);
            set_str_slot(env, out_strings, 1, info->old_sha256_prefix_hex);
            set_str_slot(env, out_strings, 2, "");
        } else {
            set_str_slot(env, out_strings, 2, err ? err->message : xeon_status_name(st));
        }
    }
}

JNIEXPORT jint JNICALL
Java_com_yzq_bsdiff_core_JniBridge_nativeDiffFile(
    JNIEnv *env,
    jobject thiz,
    jstring j_old_path,
    jstring j_new_path,
    jstring j_patch_path,
    jint format,
    jint codec,
    jint level,
    jobject callback,
    jlongArray out_longs,
    jobjectArray out_strings
) {
    (void)thiz;
    if (!j_old_path || !j_new_path || !j_patch_path) {
        set_str_slot(env, out_strings, 3, "null file path");
        return (jint)XEON_ERR_INVALID_ARG;
    }

    const char *old_path = (*env)->GetStringUTFChars(env, j_old_path, NULL);
    const char *new_path = (*env)->GetStringUTFChars(env, j_new_path, NULL);
    const char *patch_path = (*env)->GetStringUTFChars(env, j_patch_path, NULL);

    xeon_diff_options_t opts;
    xeon_diff_options_init(&opts);
    opts.format = (xeon_patch_format_t)format;
    opts.codec = (xeon_codec_type_t)codec;
    opts.compression_level = (int)level;

    jni_callback_ctx_t cb_ctx;
    init_jni_callback(env, callback, &cb_ctx);
    if (callback) {
        opts.progress_cb = jni_progress_trampoline;
        opts.cancel_cb = jni_cancel_trampoline;
        opts.user_data = &cb_ctx;
    }

    xeon_diff_result_t res;
    xeon_error_detail_t err;
    memset(&res, 0, sizeof(res));
    memset(&err, 0, sizeof(err));

    xeon_status_t st = xeon_diff_file(old_path, new_path, patch_path, &opts, &res, &err);

    (*env)->ReleaseStringUTFChars(env, j_old_path, old_path);
    (*env)->ReleaseStringUTFChars(env, j_new_path, new_path);
    (*env)->ReleaseStringUTFChars(env, j_patch_path, patch_path);

    fill_diff_outputs(env, st, &res, &err, out_longs, out_strings);
    return (jint)st;
}

JNIEXPORT jint JNICALL
Java_com_yzq_bsdiff_core_JniBridge_nativePatchFile(
    JNIEnv *env,
    jobject thiz,
    jstring j_old_path,
    jstring j_patch_path,
    jstring j_out_path,
    jboolean verify_embedded,
    jstring j_expected_old_sha,
    jstring j_expected_new_sha,
    jobject callback,
    jlongArray out_longs,
    jobjectArray out_strings
) {
    (void)thiz;
    if (!j_old_path || !j_patch_path || !j_out_path) {
        set_str_slot(env, out_strings, 1, "null file path");
        return (jint)XEON_ERR_INVALID_ARG;
    }

    const char *old_path = (*env)->GetStringUTFChars(env, j_old_path, NULL);
    const char *patch_path = (*env)->GetStringUTFChars(env, j_patch_path, NULL);
    const char *out_path = (*env)->GetStringUTFChars(env, j_out_path, NULL);
    const char *exp_old = j_expected_old_sha ? (*env)->GetStringUTFChars(env, j_expected_old_sha, NULL) : NULL;
    const char *exp_new = j_expected_new_sha ? (*env)->GetStringUTFChars(env, j_expected_new_sha, NULL) : NULL;

    xeon_patch_options_t opts;
    xeon_patch_options_init(&opts);
    opts.verify_embedded_checksum = verify_embedded == JNI_TRUE ? 1 : 0;
    opts.expected_old_sha256_hex = exp_old;
    opts.expected_new_sha256_hex = exp_new;

    jni_callback_ctx_t cb_ctx;
    init_jni_callback(env, callback, &cb_ctx);
    if (callback) {
        opts.progress_cb = jni_progress_trampoline;
        opts.cancel_cb = jni_cancel_trampoline;
        opts.user_data = &cb_ctx;
    }

    xeon_patch_result_t res;
    xeon_error_detail_t err;
    memset(&res, 0, sizeof(res));
    memset(&err, 0, sizeof(err));

    xeon_status_t st = xeon_patch_file(old_path, patch_path, out_path, &opts, &res, &err);

    (*env)->ReleaseStringUTFChars(env, j_old_path, old_path);
    (*env)->ReleaseStringUTFChars(env, j_patch_path, patch_path);
    (*env)->ReleaseStringUTFChars(env, j_out_path, out_path);
    if (exp_old) (*env)->ReleaseStringUTFChars(env, j_expected_old_sha, exp_old);
    if (exp_new) (*env)->ReleaseStringUTFChars(env, j_expected_new_sha, exp_new);

    fill_patch_outputs(env, st, &res, &err, out_longs, out_strings);
    return (jint)st;
}

JNIEXPORT jint JNICALL
Java_com_yzq_bsdiff_core_JniBridge_nativeInspectFile(
    JNIEnv *env,
    jobject thiz,
    jstring j_patch_path,
    jlongArray out_longs,
    jobjectArray out_strings
) {
    (void)thiz;
    if (!j_patch_path) {
        set_str_slot(env, out_strings, 2, "null patch path");
        return (jint)XEON_ERR_INVALID_ARG;
    }
    const char *patch_path = (*env)->GetStringUTFChars(env, j_patch_path, NULL);
    xeon_patch_info_t info;
    xeon_error_detail_t err;
    memset(&info, 0, sizeof(info));
    memset(&err, 0, sizeof(err));

    xeon_status_t st = xeon_inspect_file(patch_path, &info, &err);
    (*env)->ReleaseStringUTFChars(env, j_patch_path, patch_path);

    fill_inspect_outputs(env, st, &info, &err, out_longs, out_strings);
    return (jint)st;
}

JNIEXPORT jint JNICALL
Java_com_yzq_bsdiff_core_JniBridge_nativeSha256File(
    JNIEnv *env,
    jobject thiz,
    jstring j_file_path,
    jobjectArray out_strings
) {
    (void)thiz;
    if (!j_file_path) {
        set_str_slot(env, out_strings, 1, "null file path");
        return (jint)XEON_ERR_INVALID_ARG;
    }
    const char *file_path = (*env)->GetStringUTFChars(env, j_file_path, NULL);
    char hex[65] = {0};
    xeon_error_detail_t err;
    memset(&err, 0, sizeof(err));

    xeon_status_t st = xeon_sha256_file(file_path, hex, &err);
    (*env)->ReleaseStringUTFChars(env, j_file_path, file_path);

    if (st == XEON_OK) {
        set_str_slot(env, out_strings, 0, hex);
        set_str_slot(env, out_strings, 1, "");
    } else {
        set_str_slot(env, out_strings, 1, err.message);
    }
    return (jint)st;
}

JNIEXPORT jbyteArray JNICALL
Java_com_yzq_bsdiff_core_JniBridge_nativeDiffBytes(
    JNIEnv *env,
    jobject thiz,
    jbyteArray j_old_bytes,
    jbyteArray j_new_bytes,
    jint format,
    jint codec,
    jint level,
    jobject callback,
    jintArray out_status,
    jlongArray out_longs,
    jobjectArray out_strings
) {
    (void)thiz;
    if (!j_old_bytes || !j_new_bytes) {
        jint code = (jint)XEON_ERR_INVALID_ARG;
        if (out_status) (*env)->SetIntArrayRegion(env, out_status, 0, 1, &code);
        set_str_slot(env, out_strings, 3, "null byte array");
        return NULL;
    }

    jsize old_len = (*env)->GetArrayLength(env, j_old_bytes);
    jsize new_len = (*env)->GetArrayLength(env, j_new_bytes);
    jbyte *old_ptr = old_len > 0 ? (*env)->GetByteArrayElements(env, j_old_bytes, NULL) : NULL;
    jbyte *new_ptr = new_len > 0 ? (*env)->GetByteArrayElements(env, j_new_bytes, NULL) : NULL;

    xeon_diff_options_t opts;
    xeon_diff_options_init(&opts);
    opts.format = (xeon_patch_format_t)format;
    opts.codec = (xeon_codec_type_t)codec;
    opts.compression_level = (int)level;

    jni_callback_ctx_t cb_ctx;
    init_jni_callback(env, callback, &cb_ctx);
    if (callback) {
        opts.progress_cb = jni_progress_trampoline;
        opts.cancel_cb = jni_cancel_trampoline;
        opts.user_data = &cb_ctx;
    }

    uint8_t *patch_buf = NULL;
    size_t patch_size = 0;
    xeon_diff_result_t res;
    xeon_error_detail_t err;
    memset(&res, 0, sizeof(res));
    memset(&err, 0, sizeof(err));

    xeon_status_t st = xeon_diff_memory(
        (const uint8_t *)old_ptr, (size_t)old_len,
        (const uint8_t *)new_ptr, (size_t)new_len,
        &opts, &patch_buf, &patch_size, &res, &err
    );

    if (old_ptr) (*env)->ReleaseByteArrayElements(env, j_old_bytes, old_ptr, JNI_ABORT);
    if (new_ptr) (*env)->ReleaseByteArrayElements(env, j_new_bytes, new_ptr, JNI_ABORT);

    jint code = (jint)st;
    if (out_status) (*env)->SetIntArrayRegion(env, out_status, 0, 1, &code);
    fill_diff_outputs(env, st, &res, &err, out_longs, out_strings);

    if (st != XEON_OK) {
        xeon_free(patch_buf);
        return NULL;
    }
    jbyteArray j_out = (*env)->NewByteArray(env, (jsize)patch_size);
    if (j_out && patch_size > 0) {
        (*env)->SetByteArrayRegion(env, j_out, 0, (jsize)patch_size, (const jbyte *)patch_buf);
    }
    xeon_free(patch_buf);
    return j_out;
}

JNIEXPORT jbyteArray JNICALL
Java_com_yzq_bsdiff_core_JniBridge_nativePatchBytes(
    JNIEnv *env,
    jobject thiz,
    jbyteArray j_old_bytes,
    jbyteArray j_patch_bytes,
    jboolean verify_embedded,
    jstring j_expected_old_sha,
    jstring j_expected_new_sha,
    jobject callback,
    jintArray out_status,
    jlongArray out_longs,
    jobjectArray out_strings
) {
    (void)thiz;
    if (!j_old_bytes || !j_patch_bytes) {
        jint code = (jint)XEON_ERR_INVALID_ARG;
        if (out_status) (*env)->SetIntArrayRegion(env, out_status, 0, 1, &code);
        set_str_slot(env, out_strings, 1, "null byte array");
        return NULL;
    }

    jsize old_len = (*env)->GetArrayLength(env, j_old_bytes);
    jsize patch_len = (*env)->GetArrayLength(env, j_patch_bytes);
    jbyte *old_ptr = old_len > 0 ? (*env)->GetByteArrayElements(env, j_old_bytes, NULL) : NULL;
    jbyte *patch_ptr = patch_len > 0 ? (*env)->GetByteArrayElements(env, j_patch_bytes, NULL) : NULL;
    const char *exp_old = j_expected_old_sha ? (*env)->GetStringUTFChars(env, j_expected_old_sha, NULL) : NULL;
    const char *exp_new = j_expected_new_sha ? (*env)->GetStringUTFChars(env, j_expected_new_sha, NULL) : NULL;

    xeon_patch_options_t opts;
    xeon_patch_options_init(&opts);
    opts.verify_embedded_checksum = verify_embedded == JNI_TRUE ? 1 : 0;
    opts.expected_old_sha256_hex = exp_old;
    opts.expected_new_sha256_hex = exp_new;

    jni_callback_ctx_t cb_ctx;
    init_jni_callback(env, callback, &cb_ctx);
    if (callback) {
        opts.progress_cb = jni_progress_trampoline;
        opts.cancel_cb = jni_cancel_trampoline;
        opts.user_data = &cb_ctx;
    }

    uint8_t *new_buf = NULL;
    size_t new_size = 0;
    xeon_patch_result_t res;
    xeon_error_detail_t err;
    memset(&res, 0, sizeof(res));
    memset(&err, 0, sizeof(err));

    xeon_status_t st = xeon_patch_memory(
        (const uint8_t *)old_ptr, (size_t)old_len,
        (const uint8_t *)patch_ptr, (size_t)patch_len,
        &opts, &new_buf, &new_size, &res, &err
    );

    if (old_ptr) (*env)->ReleaseByteArrayElements(env, j_old_bytes, old_ptr, JNI_ABORT);
    if (patch_ptr) (*env)->ReleaseByteArrayElements(env, j_patch_bytes, patch_ptr, JNI_ABORT);
    if (exp_old) (*env)->ReleaseStringUTFChars(env, j_expected_old_sha, exp_old);
    if (exp_new) (*env)->ReleaseStringUTFChars(env, j_expected_new_sha, exp_new);

    jint code = (jint)st;
    if (out_status) (*env)->SetIntArrayRegion(env, out_status, 0, 1, &code);
    fill_patch_outputs(env, st, &res, &err, out_longs, out_strings);

    if (st != XEON_OK) {
        xeon_free(new_buf);
        return NULL;
    }
    jbyteArray j_out = (*env)->NewByteArray(env, (jsize)new_size);
    if (j_out && new_size > 0) {
        (*env)->SetByteArrayRegion(env, j_out, 0, (jsize)new_size, (const jbyte *)new_buf);
    }
    xeon_free(new_buf);
    return j_out;
}

JNIEXPORT jint JNICALL
Java_com_yzq_bsdiff_core_JniBridge_nativeInspectBytes(
    JNIEnv *env,
    jobject thiz,
    jbyteArray j_patch_bytes,
    jlongArray out_longs,
    jobjectArray out_strings
) {
    (void)thiz;
    if (!j_patch_bytes) {
        set_str_slot(env, out_strings, 2, "null patch bytes");
        return (jint)XEON_ERR_INVALID_ARG;
    }
    jsize patch_len = (*env)->GetArrayLength(env, j_patch_bytes);
    jbyte *patch_ptr = patch_len > 0 ? (*env)->GetByteArrayElements(env, j_patch_bytes, NULL) : NULL;

    xeon_patch_info_t info;
    xeon_error_detail_t err;
    memset(&info, 0, sizeof(info));
    memset(&err, 0, sizeof(err));

    xeon_status_t st = xeon_inspect_memory((const uint8_t *)patch_ptr, (size_t)patch_len, &info, &err);
    if (patch_ptr) (*env)->ReleaseByteArrayElements(env, j_patch_bytes, patch_ptr, JNI_ABORT);

    fill_inspect_outputs(env, st, &info, &err, out_longs, out_strings);
    return (jint)st;
}

JNIEXPORT jstring JNICALL
Java_com_yzq_bsdiff_core_JniBridge_nativeSha256Bytes(
    JNIEnv *env,
    jobject thiz,
    jbyteArray j_bytes
) {
    (void)thiz;
    jsize len = j_bytes ? (*env)->GetArrayLength(env, j_bytes) : 0;
    jbyte *ptr = (j_bytes && len > 0) ? (*env)->GetByteArrayElements(env, j_bytes, NULL) : NULL;
    char hex[65] = {0};
    xeon_sha256_memory((const uint8_t *)ptr, (size_t)len, hex);
    if (ptr) (*env)->ReleaseByteArrayElements(env, j_bytes, ptr, JNI_ABORT);
    return (*env)->NewStringUTF(env, hex);
}

JNIEXPORT jint JNICALL
Java_com_yzq_bsdiff_core_JniBridge_nativeDiffFd(
    JNIEnv *env,
    jobject thiz,
    jint old_fd,
    jint new_fd,
    jint patch_fd,
    jint format,
    jint codec,
    jint level,
    jobject callback,
    jlongArray out_longs,
    jobjectArray out_strings
) {
    (void)thiz;
    xeon_diff_options_t opts;
    xeon_diff_options_init(&opts);
    opts.format = (xeon_patch_format_t)format;
    opts.codec = (xeon_codec_type_t)codec;
    opts.compression_level = (int)level;

    jni_callback_ctx_t cb_ctx;
    init_jni_callback(env, callback, &cb_ctx);
    if (callback) {
        opts.progress_cb = jni_progress_trampoline;
        opts.cancel_cb = jni_cancel_trampoline;
        opts.user_data = &cb_ctx;
    }

    xeon_diff_result_t res;
    xeon_error_detail_t err;
    memset(&res, 0, sizeof(res));
    memset(&err, 0, sizeof(err));

    xeon_status_t st = xeon_diff_fd((int)old_fd, (int)new_fd, (int)patch_fd, &opts, &res, &err);
    fill_diff_outputs(env, st, &res, &err, out_longs, out_strings);
    return (jint)st;
}

JNIEXPORT jint JNICALL
Java_com_yzq_bsdiff_core_JniBridge_nativePatchFd(
    JNIEnv *env,
    jobject thiz,
    jint old_fd,
    jint patch_fd,
    jint out_fd,
    jboolean verify_embedded,
    jstring j_expected_old_sha,
    jstring j_expected_new_sha,
    jobject callback,
    jlongArray out_longs,
    jobjectArray out_strings
) {
    (void)thiz;
    const char *exp_old = j_expected_old_sha ? (*env)->GetStringUTFChars(env, j_expected_old_sha, NULL) : NULL;
    const char *exp_new = j_expected_new_sha ? (*env)->GetStringUTFChars(env, j_expected_new_sha, NULL) : NULL;

    xeon_patch_options_t opts;
    xeon_patch_options_init(&opts);
    opts.verify_embedded_checksum = verify_embedded == JNI_TRUE ? 1 : 0;
    opts.expected_old_sha256_hex = exp_old;
    opts.expected_new_sha256_hex = exp_new;

    jni_callback_ctx_t cb_ctx;
    init_jni_callback(env, callback, &cb_ctx);
    if (callback) {
        opts.progress_cb = jni_progress_trampoline;
        opts.cancel_cb = jni_cancel_trampoline;
        opts.user_data = &cb_ctx;
    }

    xeon_patch_result_t res;
    xeon_error_detail_t err;
    memset(&res, 0, sizeof(res));
    memset(&err, 0, sizeof(err));

    xeon_status_t st = xeon_patch_fd((int)old_fd, (int)patch_fd, (int)out_fd, &opts, &res, &err);
    if (exp_old) (*env)->ReleaseStringUTFChars(env, j_expected_old_sha, exp_old);
    if (exp_new) (*env)->ReleaseStringUTFChars(env, j_expected_new_sha, exp_new);

    fill_patch_outputs(env, st, &res, &err, out_longs, out_strings);
    return (jint)st;
}

JNIEXPORT jint JNICALL
Java_com_yzq_bsdiff_core_JniBridge_nativeInspectFd(
    JNIEnv *env,
    jobject thiz,
    jint patch_fd,
    jlongArray out_longs,
    jobjectArray out_strings
) {
    (void)thiz;
    xeon_patch_info_t info;
    xeon_error_detail_t err;
    memset(&info, 0, sizeof(info));
    memset(&err, 0, sizeof(err));

    xeon_status_t st = xeon_inspect_fd((int)patch_fd, &info, &err);
    fill_inspect_outputs(env, st, &info, &err, out_longs, out_strings);
    return (jint)st;
}
