package com.yzq.bsdiff.core

/**
 * Android 与 JVM 共用的原生 JNI 方法静态绑定桥。
 */
internal object JniBridge {
    external fun nativeDiffFile(
        oldPath: String,
        newPath: String,
        patchPath: String,
        format: Int,
        codec: Int,
        level: Int,
        callback: JniNativeCallback?,
        outLongs: LongArray,
        outStrings: Array<String?>,
    ): Int

    external fun nativePatchFile(
        oldPath: String,
        patchPath: String,
        outPath: String,
        verifyEmbedded: Boolean,
        expectedOldSha: String?,
        expectedNewSha: String?,
        callback: JniNativeCallback?,
        outLongs: LongArray,
        outStrings: Array<String?>,
    ): Int

    external fun nativeInspectFile(
        patchPath: String,
        outLongs: LongArray,
        outStrings: Array<String?>,
    ): Int

    external fun nativeSha256File(
        filePath: String,
        outStrings: Array<String?>,
    ): Int

    external fun nativeDiffBytes(
        oldBytes: ByteArray,
        newBytes: ByteArray,
        format: Int,
        codec: Int,
        level: Int,
        callback: JniNativeCallback?,
        outStatus: IntArray,
        outLongs: LongArray,
        outStrings: Array<String?>,
    ): ByteArray?

    external fun nativePatchBytes(
        oldBytes: ByteArray,
        patchBytes: ByteArray,
        verifyEmbedded: Boolean,
        expectedOldSha: String?,
        expectedNewSha: String?,
        callback: JniNativeCallback?,
        outStatus: IntArray,
        outLongs: LongArray,
        outStrings: Array<String?>,
    ): ByteArray?

    external fun nativeInspectBytes(
        patchBytes: ByteArray,
        outLongs: LongArray,
        outStrings: Array<String?>,
    ): Int

    external fun nativeSha256Bytes(bytes: ByteArray): String

    external fun nativeDiffFd(
        oldFd: Int,
        newFd: Int,
        patchFd: Int,
        format: Int,
        codec: Int,
        level: Int,
        callback: JniNativeCallback?,
        outLongs: LongArray,
        outStrings: Array<String?>,
    ): Int

    external fun nativePatchFd(
        oldFd: Int,
        patchFd: Int,
        outFd: Int,
        verifyEmbedded: Boolean,
        expectedOldSha: String?,
        expectedNewSha: String?,
        callback: JniNativeCallback?,
        outLongs: LongArray,
        outStrings: Array<String?>,
    ): Int

    external fun nativeInspectFd(
        patchFd: Int,
        outLongs: LongArray,
        outStrings: Array<String?>,
    ): Int
}
