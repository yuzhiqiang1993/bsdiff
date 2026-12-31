@file:OptIn(ExperimentalForeignApi::class)

package com.yzq.bsdiff.core

import com.yzq.bsdiff.BsDiffEngine
import com.yzq.bsdiff.BsDiffError
import com.yzq.bsdiff.BsDiffPhase
import com.yzq.bsdiff.BsDiffProgress
import com.yzq.bsdiff.BsDiffResult
import com.yzq.bsdiff.BytesDiffOutput
import com.yzq.bsdiff.BytesPatchOutput
import com.yzq.bsdiff.CancellationSignal
import com.yzq.bsdiff.CompressionCodec
import com.yzq.bsdiff.DiffOptions
import com.yzq.bsdiff.DiffStats
import com.yzq.bsdiff.PatchFormat
import com.yzq.bsdiff.PatchInfo
import com.yzq.bsdiff.PatchOptions
import com.yzq.bsdiff.PatchStats
import com.yzq.bsdiff.cinterop.XEON_CODEC_BZIP2
import com.yzq.bsdiff.cinterop.XEON_CODEC_NONE
import com.yzq.bsdiff.cinterop.XEON_CODEC_ZSTD
import com.yzq.bsdiff.cinterop.XEON_FORMAT_BSDIFF40
import com.yzq.bsdiff.cinterop.XEON_FORMAT_XBSDIF20
import com.yzq.bsdiff.cinterop.XEON_OK
import com.yzq.bsdiff.cinterop.xeon_codec_type_t
import com.yzq.bsdiff.cinterop.xeon_diff_file
import com.yzq.bsdiff.cinterop.xeon_diff_memory
import com.yzq.bsdiff.cinterop.xeon_diff_options_init
import com.yzq.bsdiff.cinterop.xeon_diff_options_t
import com.yzq.bsdiff.cinterop.xeon_diff_result_t
import com.yzq.bsdiff.cinterop.xeon_error_detail_t
import com.yzq.bsdiff.cinterop.xeon_free
import com.yzq.bsdiff.cinterop.xeon_inspect_file
import com.yzq.bsdiff.cinterop.xeon_inspect_memory
import com.yzq.bsdiff.cinterop.xeon_patch_file
import com.yzq.bsdiff.cinterop.xeon_patch_format_t
import com.yzq.bsdiff.cinterop.xeon_patch_info_t
import com.yzq.bsdiff.cinterop.xeon_patch_memory
import com.yzq.bsdiff.cinterop.xeon_patch_options_init
import com.yzq.bsdiff.cinterop.xeon_patch_options_t
import com.yzq.bsdiff.cinterop.xeon_patch_result_t
import com.yzq.bsdiff.cinterop.xeon_sha256_file
import com.yzq.bsdiff.cinterop.xeon_sha256_memory
import com.yzq.bsdiff.nativeErrorFromCode
import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.CPointer
import kotlinx.cinterop.CPointerVar
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.StableRef
import kotlinx.cinterop.UByteVar
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.allocArray
import kotlinx.cinterop.asStableRef
import kotlinx.cinterop.cstr
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.readBytes
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.staticCFunction
import kotlinx.cinterop.toKString
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.value
import platform.posix.remove
import platform.posix.rename
import platform.posix.size_tVar
import kotlin.concurrent.AtomicLong

private val tmpFileSequence = AtomicLong(0L)

/**
 * 基于 Kotlin/Native `cinterop` 静态链接 C11 引擎的 Apple / Linux 实现。
 */
internal class NativeBsDiffEngine : BsDiffEngine {

    override fun diffFileBlocking(
        oldPath: String,
        newPath: String,
        patchPath: String,
        options: DiffOptions,
        cancellation: CancellationSignal?,
        onProgress: ((BsDiffProgress) -> Unit)?,
    ): BsDiffResult<DiffStats> = memScoped {
        val workingPath = resolveWorkingPath(patchPath, options.atomicWrite)
        val cOpts = alloc<xeon_diff_options_t>()
        val cRes = alloc<xeon_diff_result_t>()
        val cErr = alloc<xeon_error_detail_t>()

        val callbackRef = configureDiffOptions(cOpts, options, cancellation, onProgress)
        try {
            val status = xeon_diff_file(oldPath, newPath, workingPath, cOpts.ptr, cRes.ptr, cErr.ptr)
            finalizeNativeFileOp(status.toInt(), cErr.message.toKString(), options.atomicWrite, workingPath, patchPath) {
                cRes.toDiffStats()
            }
        } finally {
            callbackRef?.dispose()
        }
    }

    override fun patchFileBlocking(
        oldPath: String,
        patchPath: String,
        outputPath: String,
        options: PatchOptions,
        cancellation: CancellationSignal?,
        onProgress: ((BsDiffProgress) -> Unit)?,
    ): BsDiffResult<PatchStats> = memScoped {
        val workingPath = resolveWorkingPath(outputPath, options.atomicWrite)
        val cOpts = alloc<xeon_patch_options_t>()
        val cRes = alloc<xeon_patch_result_t>()
        val cErr = alloc<xeon_error_detail_t>()

        val callbackRef = configurePatchOptions(
            cOpts = cOpts,
            options = options,
            expectedOldPtr = options.expectedOldSha256?.cstr?.ptr,
            expectedNewPtr = options.expectedNewSha256?.cstr?.ptr,
            cancellation = cancellation,
            onProgress = onProgress,
        )
        try {
            val status = xeon_patch_file(oldPath, patchPath, workingPath, cOpts.ptr, cRes.ptr, cErr.ptr)
            finalizeNativeFileOp(status.toInt(), cErr.message.toKString(), options.atomicWrite, workingPath, outputPath) {
                cRes.toPatchStats()
            }
        } finally {
            callbackRef?.dispose()
        }
    }

    override fun inspectFileBlocking(patchPath: String): BsDiffResult<PatchInfo> = memScoped {
        val cInfo = alloc<xeon_patch_info_t>()
        val cErr = alloc<xeon_error_detail_t>()
        val status = xeon_inspect_file(patchPath, cInfo.ptr, cErr.ptr)
        if (status != XEON_OK) {
            return BsDiffResult.Failure(
                nativeErrorFromCode(status.toInt(), cErr.message.toKString())
            )
        }
        BsDiffResult.Success(cInfo.toPatchInfo())
    }

    override fun sha256FileBlocking(filePath: String): BsDiffResult<String> = memScoped {
        val hexBuf = allocArray<ByteVar>(65)
        val cErr = alloc<xeon_error_detail_t>()
        val status = xeon_sha256_file(filePath, hexBuf, cErr.ptr)
        if (status != XEON_OK) {
            return BsDiffResult.Failure(
                nativeErrorFromCode(status.toInt(), cErr.message.toKString())
            )
        }
        BsDiffResult.Success(hexBuf.toKString())
    }

    override fun diffBytesBlocking(
        oldBytes: ByteArray,
        newBytes: ByteArray,
        options: DiffOptions,
        cancellation: CancellationSignal?,
        onProgress: ((BsDiffProgress) -> Unit)?,
    ): BsDiffResult<BytesDiffOutput> = memScoped {
        val cOpts = alloc<xeon_diff_options_t>()
        val cRes = alloc<xeon_diff_result_t>()
        val cErr = alloc<xeon_error_detail_t>()
        val outDataPtr = alloc<CPointerVar<UByteVar>>()
        val outSizeVar = alloc<size_tVar>()

        val callbackRef = configureDiffOptions(cOpts, options, cancellation, onProgress)
        try {
            val status = withPinnedUBytes(oldBytes) { oldPtr, oldLen ->
                withPinnedUBytes(newBytes) { newPtr, newLen ->
                    xeon_diff_memory(
                        old_data = oldPtr,
                        old_size = oldLen,
                        new_data = newPtr,
                        new_size = newLen,
                        options = cOpts.ptr,
                        out_patch_data = outDataPtr.ptr,
                        out_patch_size = outSizeVar.ptr,
                        out_result = cRes.ptr,
                        out_error = cErr.ptr,
                    )
                }
            }
            copyAndFreeNativeOutput(status.toInt(), outDataPtr.value, outSizeVar.value.toInt(), cErr.message.toKString()) { bytes ->
                BytesDiffOutput(bytes, cRes.toDiffStats())
            }
        } finally {
            callbackRef?.dispose()
        }
    }

    override fun patchBytesBlocking(
        oldBytes: ByteArray,
        patchBytes: ByteArray,
        options: PatchOptions,
        cancellation: CancellationSignal?,
        onProgress: ((BsDiffProgress) -> Unit)?,
    ): BsDiffResult<BytesPatchOutput> = memScoped {
        val cOpts = alloc<xeon_patch_options_t>()
        val cRes = alloc<xeon_patch_result_t>()
        val cErr = alloc<xeon_error_detail_t>()
        val outDataPtr = alloc<CPointerVar<UByteVar>>()
        val outSizeVar = alloc<size_tVar>()

        val callbackRef = configurePatchOptions(
            cOpts = cOpts,
            options = options,
            expectedOldPtr = options.expectedOldSha256?.cstr?.ptr,
            expectedNewPtr = options.expectedNewSha256?.cstr?.ptr,
            cancellation = cancellation,
            onProgress = onProgress,
        )
        try {
            val status = withPinnedUBytes(oldBytes) { oldPtr, oldLen ->
                withPinnedUBytes(patchBytes) { patchPtr, patchLen ->
                    xeon_patch_memory(
                        old_data = oldPtr,
                        old_size = oldLen,
                        patch_data = patchPtr,
                        patch_size = patchLen,
                        options = cOpts.ptr,
                        out_new_data = outDataPtr.ptr,
                        out_new_size = outSizeVar.ptr,
                        out_result = cRes.ptr,
                        out_error = cErr.ptr,
                    )
                }
            }
            copyAndFreeNativeOutput(status.toInt(), outDataPtr.value, outSizeVar.value.toInt(), cErr.message.toKString()) { bytes ->
                BytesPatchOutput(bytes, cRes.toPatchStats())
            }
        } finally {
            callbackRef?.dispose()
        }
    }

    override fun inspectBytesBlocking(patchBytes: ByteArray): BsDiffResult<PatchInfo> = memScoped {
        val cInfo = alloc<xeon_patch_info_t>()
        val cErr = alloc<xeon_error_detail_t>()
        val status = withPinnedUBytes(patchBytes) { patchPtr, patchLen ->
            xeon_inspect_memory(patchPtr, patchLen, cInfo.ptr, cErr.ptr)
        }
        if (status != XEON_OK) {
            return BsDiffResult.Failure(
                nativeErrorFromCode(status.toInt(), cErr.message.toKString())
            )
        }
        BsDiffResult.Success(cInfo.toPatchInfo())
    }

    override fun sha256Bytes(bytes: ByteArray): String = memScoped {
        val hexBuf = allocArray<ByteVar>(65)
        withPinnedUBytes(bytes) { ptr, len ->
            xeon_sha256_memory(ptr, len, hexBuf)
        }
        hexBuf.toKString()
    }

    private fun resolveWorkingPath(targetPath: String, atomicWrite: Boolean): String = if (atomicWrite) {
        val seq = tmpFileSequence.addAndGet(1L)
        "$targetPath.xeon_tmp_$seq"
    } else {
        targetPath
    }

    private inline fun <T> finalizeNativeFileOp(
        status: Int,
        errorMessage: String,
        atomicWrite: Boolean,
        workingPath: String,
        targetPath: String,
        buildSuccess: () -> T,
    ): BsDiffResult<T> {
        if (status != 0) {
            if (atomicWrite) {
                remove(workingPath)
            }
            return BsDiffResult.Failure(nativeErrorFromCode(status, errorMessage))
        }
        if (atomicWrite && rename(workingPath, targetPath) != 0) {
            remove(workingPath)
            return BsDiffResult.Failure(
                BsDiffError.IoError("Failed to atomically move temporary file to $targetPath")
            )
        }
        return BsDiffResult.Success(buildSuccess())
    }

    private inline fun <T> copyAndFreeNativeOutput(
        status: Int,
        nativePtr: CPointer<UByteVar>?,
        sizeInt: Int,
        errorMessage: String,
        buildSuccess: (ByteArray) -> T,
    ): BsDiffResult<T> {
        try {
            if (status != 0) {
                return BsDiffResult.Failure(nativeErrorFromCode(status, errorMessage))
            }
            val bytes = if (sizeInt > 0 && nativePtr != null) {
                nativePtr.readBytes(sizeInt)
            } else {
                ByteArray(0)
            }
            return BsDiffResult.Success(buildSuccess(bytes))
        } finally {
            if (nativePtr != null) {
                xeon_free(nativePtr)
            }
        }
    }

    private fun configureDiffOptions(
        cOpts: xeon_diff_options_t,
        options: DiffOptions,
        cancellation: CancellationSignal?,
        onProgress: ((BsDiffProgress) -> Unit)?,
    ): StableRef<NativeCallbackHolder>? {
        xeon_diff_options_init(cOpts.ptr)
        cOpts.format = options.format.toNativeFormat()
        cOpts.codec = options.codec.toNativeCodec()
        cOpts.compression_level = options.compressionLevel
        if (cancellation == null && onProgress == null) {
            return null
        }
        val ref = StableRef.create(NativeCallbackHolder(cancellation, onProgress))
        cOpts.user_data = ref.asCPointer()
        cOpts.progress_cb = nativeProgressTrampoline
        cOpts.cancel_cb = nativeCancelTrampoline
        return ref
    }

    private fun configurePatchOptions(
        cOpts: xeon_patch_options_t,
        options: PatchOptions,
        expectedOldPtr: CPointer<ByteVar>?,
        expectedNewPtr: CPointer<ByteVar>?,
        cancellation: CancellationSignal?,
        onProgress: ((BsDiffProgress) -> Unit)?,
    ): StableRef<NativeCallbackHolder>? {
        xeon_patch_options_init(cOpts.ptr)
        cOpts.verify_embedded_checksum = if (options.verifyEmbeddedChecksum) {
            1
        } else {
            0
        }
        cOpts.expected_old_sha256_hex = expectedOldPtr
        cOpts.expected_new_sha256_hex = expectedNewPtr
        if (cancellation == null && onProgress == null) {
            return null
        }
        val ref = StableRef.create(NativeCallbackHolder(cancellation, onProgress))
        cOpts.user_data = ref.asCPointer()
        cOpts.progress_cb = nativeProgressTrampoline
        cOpts.cancel_cb = nativeCancelTrampoline
        return ref
    }

    private inline fun <R> withPinnedUBytes(
        bytes: ByteArray,
        block: (CPointer<UByteVar>?, ULong) -> R,
    ): R {
        if (bytes.isEmpty()) {
            return block(null, 0UL)
        }
        return bytes.usePinned { pinned ->
            block(pinned.addressOf(0).reinterpret(), bytes.size.toULong())
        }
    }

    private fun PatchFormat.toNativeFormat(): xeon_patch_format_t = when (this) {
        PatchFormat.BSDIFF40 -> XEON_FORMAT_BSDIFF40
        PatchFormat.XBSDIF20 -> XEON_FORMAT_XBSDIF20
    }

    private fun CompressionCodec.toNativeCodec(): xeon_codec_type_t = when (this) {
        CompressionCodec.BZIP2 -> XEON_CODEC_BZIP2
        CompressionCodec.ZSTD -> XEON_CODEC_ZSTD
        CompressionCodec.NONE -> XEON_CODEC_NONE
    }

    private fun xeon_diff_result_t.toDiffStats(): DiffStats = DiffStats(
        format = PatchFormat.fromNative(format.toInt()),
        codec = CompressionCodec.fromNative(codec.toInt()),
        oldSize = old_size,
        newSize = new_size,
        patchSize = patch_size,
        controlBlockSize = ctrl_len,
        diffBlockSize = diff_len,
        extraBlockSize = extra_len,
        oldSha256 = old_sha256_hex.toKString(),
        newSha256 = new_sha256_hex.toKString(),
        patchSha256 = patch_sha256_hex.toKString(),
    )

    private fun xeon_patch_result_t.toPatchStats(): PatchStats = PatchStats(
        format = PatchFormat.fromNative(format.toInt()),
        codec = CompressionCodec.fromNative(codec.toInt()),
        oldSize = old_size,
        patchSize = patch_size,
        newSize = new_size,
        checksumVerified = checksum_verified != 0,
        newSha256 = new_sha256_hex.toKString(),
    )

    private fun xeon_patch_info_t.toPatchInfo(): PatchInfo {
        val hasChecksums = has_checksums != 0
        val embeddedNew = if (hasChecksums) {
            new_sha256_hex.toKString().ifEmpty { null }
        } else {
            null
        }
        val embeddedOldPrefix = if (hasChecksums) {
            old_sha256_prefix_hex.toKString().ifEmpty { null }
        } else {
            null
        }
        return PatchInfo(
            format = PatchFormat.fromNative(format.toInt()),
            codec = CompressionCodec.fromNative(codec.toInt()),
            hasEmbeddedChecksums = hasChecksums,
            patchSize = patch_size,
            oldSize = old_size.takeIf { size -> size >= 0L },
            newSize = new_size,
            controlBlockSize = ctrl_len,
            diffBlockSize = diff_len,
            extraBlockSize = extra_len,
            embeddedNewSha256 = embeddedNew,
            embeddedOldSha256Prefix = embeddedOldPrefix,
        )
    }

    private companion object {
        val nativeProgressTrampoline = staticCFunction<
            kotlinx.cinterop.COpaquePointer?,
            com.yzq.bsdiff.cinterop.xeon_phase_t,
            Long,
            Long,
            Unit
            > { userData, phase, processed, total ->
            userData?.asStableRef<NativeCallbackHolder>()?.get()?.onProgress?.invoke(
                BsDiffProgress(
                    phase = BsDiffPhase.fromNative(phase.toInt()),
                    processedBytes = processed,
                    totalBytes = total,
                )
            )
        }

        val nativeCancelTrampoline = staticCFunction<kotlinx.cinterop.COpaquePointer?, Int> { userData ->
            val cancelled = userData?.asStableRef<NativeCallbackHolder>()?.get()?.cancellation?.isCancelled() == true
            if (cancelled) {
                1
            } else {
                0
            }
        }
    }
}
