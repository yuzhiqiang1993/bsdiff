package com.yzq.bsdiff.core

import com.yzq.bsdiff.BsDiffEngine
import com.yzq.bsdiff.BsDiffError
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
import com.yzq.bsdiff.nativeErrorFromCode
import java.io.File
import java.util.UUID

/**
 * 基于 JNI 调用 C11 引擎的 JVM / Android 共用实现。
 */
internal class JniBsDiffEngine(
    private val ensureLoaded: () -> Throwable?,
) : BsDiffEngine {

    override fun diffFileBlocking(
        oldPath: String,
        newPath: String,
        patchPath: String,
        options: DiffOptions,
        cancellation: CancellationSignal?,
        onProgress: ((BsDiffProgress) -> Unit)?,
    ): BsDiffResult<DiffStats> = withNativeLoaded {
        val targetFile = File(patchPath)
        val workingFile = prepareWorkingFile(targetFile, options.atomicWrite)
            ?: return@withNativeLoaded BsDiffResult.Failure(
                BsDiffError.IoError("Failed to create parent directory: ${targetFile.parentFile?.absolutePath}")
            )

        val outLongs = LongArray(8)
        val outStrings = arrayOfNulls<String>(4)
        val status = JniBridge.nativeDiffFile(
            oldPath = oldPath,
            newPath = newPath,
            patchPath = workingFile.absolutePath,
            format = options.format.nativeValue,
            codec = options.codec.nativeValue,
            level = options.compressionLevel,
            callback = createCallback(cancellation, onProgress),
            outLongs = outLongs,
            outStrings = outStrings,
        )

        finalizeFileOperation(
            status = status,
            errorDetail = outStrings[3].orEmpty(),
            atomicWrite = options.atomicWrite,
            workingFile = workingFile,
            targetFile = targetFile,
        ) {
            buildDiffStats(outLongs, outStrings)
        }
    }

    override fun patchFileBlocking(
        oldPath: String,
        patchPath: String,
        outputPath: String,
        options: PatchOptions,
        cancellation: CancellationSignal?,
        onProgress: ((BsDiffProgress) -> Unit)?,
    ): BsDiffResult<PatchStats> = withNativeLoaded {
        val targetFile = File(outputPath)
        val workingFile = prepareWorkingFile(targetFile, options.atomicWrite)
            ?: return@withNativeLoaded BsDiffResult.Failure(
                BsDiffError.IoError("Failed to create parent directory: ${targetFile.parentFile?.absolutePath}")
            )

        val outLongs = LongArray(6)
        val outStrings = arrayOfNulls<String>(2)
        val status = JniBridge.nativePatchFile(
            oldPath = oldPath,
            patchPath = patchPath,
            outPath = workingFile.absolutePath,
            verifyEmbedded = options.verifyEmbeddedChecksum,
            expectedOldSha = options.expectedOldSha256,
            expectedNewSha = options.expectedNewSha256,
            callback = createCallback(cancellation, onProgress),
            outLongs = outLongs,
            outStrings = outStrings,
        )

        finalizeFileOperation(
            status = status,
            errorDetail = outStrings[1].orEmpty(),
            atomicWrite = options.atomicWrite,
            workingFile = workingFile,
            targetFile = targetFile,
        ) {
            buildPatchStats(outLongs, outStrings)
        }
    }

    override fun inspectFileBlocking(patchPath: String): BsDiffResult<PatchInfo> = withNativeLoaded {
        val outLongs = LongArray(9)
        val outStrings = arrayOfNulls<String>(3)
        val status = JniBridge.nativeInspectFile(patchPath, outLongs, outStrings)
        if (status != 0) {
            return@withNativeLoaded BsDiffResult.Failure(
                nativeErrorFromCode(status, outStrings[2].orEmpty())
            )
        }
        BsDiffResult.Success(buildPatchInfo(outLongs, outStrings))
    }

    override fun sha256FileBlocking(filePath: String): BsDiffResult<String> = withNativeLoaded {
        val outStrings = arrayOfNulls<String>(2)
        val status = JniBridge.nativeSha256File(filePath, outStrings)
        if (status != 0) {
            return@withNativeLoaded BsDiffResult.Failure(
                nativeErrorFromCode(status, outStrings[1].orEmpty())
            )
        }
        BsDiffResult.Success(outStrings[0].orEmpty())
    }

    override fun diffBytesBlocking(
        oldBytes: ByteArray,
        newBytes: ByteArray,
        options: DiffOptions,
        cancellation: CancellationSignal?,
        onProgress: ((BsDiffProgress) -> Unit)?,
    ): BsDiffResult<BytesDiffOutput> = withNativeLoaded {
        val outStatus = IntArray(1)
        val outLongs = LongArray(8)
        val outStrings = arrayOfNulls<String>(4)
        val patchBytes = JniBridge.nativeDiffBytes(
            oldBytes = oldBytes,
            newBytes = newBytes,
            format = options.format.nativeValue,
            codec = options.codec.nativeValue,
            level = options.compressionLevel,
            callback = createCallback(cancellation, onProgress),
            outStatus = outStatus,
            outLongs = outLongs,
            outStrings = outStrings,
        )

        if (outStatus[0] != 0 || patchBytes == null) {
            return@withNativeLoaded BsDiffResult.Failure(
                nativeErrorFromCode(outStatus[0], outStrings[3].orEmpty())
            )
        }
        BsDiffResult.Success(BytesDiffOutput(patchBytes, buildDiffStats(outLongs, outStrings)))
    }

    override fun patchBytesBlocking(
        oldBytes: ByteArray,
        patchBytes: ByteArray,
        options: PatchOptions,
        cancellation: CancellationSignal?,
        onProgress: ((BsDiffProgress) -> Unit)?,
    ): BsDiffResult<BytesPatchOutput> = withNativeLoaded {
        val outStatus = IntArray(1)
        val outLongs = LongArray(6)
        val outStrings = arrayOfNulls<String>(2)
        val outputBytes = JniBridge.nativePatchBytes(
            oldBytes = oldBytes,
            patchBytes = patchBytes,
            verifyEmbedded = options.verifyEmbeddedChecksum,
            expectedOldSha = options.expectedOldSha256,
            expectedNewSha = options.expectedNewSha256,
            callback = createCallback(cancellation, onProgress),
            outStatus = outStatus,
            outLongs = outLongs,
            outStrings = outStrings,
        )

        if (outStatus[0] != 0 || outputBytes == null) {
            return@withNativeLoaded BsDiffResult.Failure(
                nativeErrorFromCode(outStatus[0], outStrings[1].orEmpty())
            )
        }
        BsDiffResult.Success(BytesPatchOutput(outputBytes, buildPatchStats(outLongs, outStrings)))
    }

    override fun inspectBytesBlocking(patchBytes: ByteArray): BsDiffResult<PatchInfo> = withNativeLoaded {
        val outLongs = LongArray(9)
        val outStrings = arrayOfNulls<String>(3)
        val status = JniBridge.nativeInspectBytes(patchBytes, outLongs, outStrings)
        if (status != 0) {
            return@withNativeLoaded BsDiffResult.Failure(
                nativeErrorFromCode(status, outStrings[2].orEmpty())
            )
        }
        BsDiffResult.Success(buildPatchInfo(outLongs, outStrings))
    }

    override fun sha256Bytes(bytes: ByteArray): String {
        val loadError = ensureLoaded()
        if (loadError != null) {
            throw IllegalStateException("Failed to load native library xeon_bsdiff", loadError)
        }
        return JniBridge.nativeSha256Bytes(bytes)
    }

    internal fun diffFdBlocking(
        oldFd: Int,
        newFd: Int,
        patchFd: Int,
        options: DiffOptions,
        cancellation: CancellationSignal?,
        onProgress: ((BsDiffProgress) -> Unit)?,
    ): BsDiffResult<DiffStats> = withNativeLoaded {
        val outLongs = LongArray(8)
        val outStrings = arrayOfNulls<String>(4)
        val status = JniBridge.nativeDiffFd(
            oldFd = oldFd,
            newFd = newFd,
            patchFd = patchFd,
            format = options.format.nativeValue,
            codec = options.codec.nativeValue,
            level = options.compressionLevel,
            callback = createCallback(cancellation, onProgress),
            outLongs = outLongs,
            outStrings = outStrings,
        )
        if (status != 0) {
            return@withNativeLoaded BsDiffResult.Failure(
                nativeErrorFromCode(status, outStrings[3].orEmpty())
            )
        }
        BsDiffResult.Success(buildDiffStats(outLongs, outStrings))
    }

    internal fun patchFdBlocking(
        oldFd: Int,
        patchFd: Int,
        outFd: Int,
        options: PatchOptions,
        cancellation: CancellationSignal?,
        onProgress: ((BsDiffProgress) -> Unit)?,
    ): BsDiffResult<PatchStats> = withNativeLoaded {
        val outLongs = LongArray(6)
        val outStrings = arrayOfNulls<String>(2)
        val status = JniBridge.nativePatchFd(
            oldFd = oldFd,
            patchFd = patchFd,
            outFd = outFd,
            verifyEmbedded = options.verifyEmbeddedChecksum,
            expectedOldSha = options.expectedOldSha256,
            expectedNewSha = options.expectedNewSha256,
            callback = createCallback(cancellation, onProgress),
            outLongs = outLongs,
            outStrings = outStrings,
        )
        if (status != 0) {
            return@withNativeLoaded BsDiffResult.Failure(
                nativeErrorFromCode(status, outStrings[1].orEmpty())
            )
        }
        BsDiffResult.Success(buildPatchStats(outLongs, outStrings))
    }

    internal fun inspectFdBlocking(patchFd: Int): BsDiffResult<PatchInfo> = withNativeLoaded {
        val outLongs = LongArray(9)
        val outStrings = arrayOfNulls<String>(3)
        val status = JniBridge.nativeInspectFd(patchFd, outLongs, outStrings)
        if (status != 0) {
            return@withNativeLoaded BsDiffResult.Failure(
                nativeErrorFromCode(status, outStrings[2].orEmpty())
            )
        }
        BsDiffResult.Success(buildPatchInfo(outLongs, outStrings))
    }

    private inline fun <T> withNativeLoaded(block: () -> BsDiffResult<T>): BsDiffResult<T> {
        val loadError = ensureLoaded()
        if (loadError != null) {
            return BsDiffResult.Failure(
                BsDiffError.NativeLibraryLoadError(
                    message = loadError.message ?: "Failed to load native library xeon_bsdiff",
                    cause = loadError,
                )
            )
        }
        return block()
    }

    private fun prepareWorkingFile(targetFile: File, atomicWrite: Boolean): File? {
        val parent = targetFile.parentFile
        if (parent != null && !parent.exists() && !parent.mkdirs()) {
            return null
        }
        return if (atomicWrite) {
            File(parent ?: File("."), ".${targetFile.name}.xeon_tmp_${UUID.randomUUID()}")
        } else {
            targetFile
        }
    }

    private inline fun <T> finalizeFileOperation(
        status: Int,
        errorDetail: String,
        atomicWrite: Boolean,
        workingFile: File,
        targetFile: File,
        buildSuccess: () -> T,
    ): BsDiffResult<T> {
        if (status != 0) {
            if (atomicWrite) {
                workingFile.delete()
            }
            return BsDiffResult.Failure(nativeErrorFromCode(status, errorDetail))
        }
        if (atomicWrite && !replaceAtomically(workingFile, targetFile)) {
            workingFile.delete()
            return BsDiffResult.Failure(
                BsDiffError.IoError("Failed to replace target file atomically: ${targetFile.absolutePath}")
            )
        }
        return BsDiffResult.Success(buildSuccess())
    }

    private fun createCallback(
        cancellation: CancellationSignal?,
        onProgress: ((BsDiffProgress) -> Unit)?,
    ): JniNativeCallback? {
        if (cancellation == null && onProgress == null) {
            return null
        }
        return JniNativeCallback(cancellation, onProgress)
    }

    private fun replaceAtomically(source: File, target: File): Boolean {
        if (source.renameTo(target)) {
            return true
        }
        if (target.exists() && target.delete() && source.renameTo(target)) {
            return true
        }
        return false
    }

    private fun buildDiffStats(longs: LongArray, strings: Array<String?>): DiffStats = DiffStats(
        format = PatchFormat.fromNative(longs[0].toInt()),
        codec = CompressionCodec.fromNative(longs[1].toInt()),
        oldSize = longs[2],
        newSize = longs[3],
        patchSize = longs[4],
        controlBlockSize = longs[5],
        diffBlockSize = longs[6],
        extraBlockSize = longs[7],
        oldSha256 = strings[0].orEmpty(),
        newSha256 = strings[1].orEmpty(),
        patchSha256 = strings[2].orEmpty(),
    )

    private fun buildPatchStats(longs: LongArray, strings: Array<String?>): PatchStats = PatchStats(
        format = PatchFormat.fromNative(longs[0].toInt()),
        codec = CompressionCodec.fromNative(longs[1].toInt()),
        oldSize = longs[2],
        patchSize = longs[3],
        newSize = longs[4],
        checksumVerified = longs[5] != 0L,
        newSha256 = strings[0].orEmpty(),
    )

    private fun buildPatchInfo(longs: LongArray, strings: Array<String?>): PatchInfo {
        val hasChecksums = longs[2] != 0L
        val embeddedNew = if (hasChecksums) {
            strings[0]?.takeIf { value -> value.isNotEmpty() }
        } else {
            null
        }
        val embeddedOldPrefix = if (hasChecksums) {
            strings[1]?.takeIf { value -> value.isNotEmpty() }
        } else {
            null
        }
        return PatchInfo(
            format = PatchFormat.fromNative(longs[0].toInt()),
            codec = CompressionCodec.fromNative(longs[1].toInt()),
            hasEmbeddedChecksums = hasChecksums,
            patchSize = longs[3],
            oldSize = longs[4].takeIf { size -> size >= 0L },
            newSize = longs[5],
            controlBlockSize = longs[6],
            diffBlockSize = longs[7],
            extraBlockSize = longs[8],
            embeddedNewSha256 = embeddedNew,
            embeddedOldSha256Prefix = embeddedOldPrefix,
        )
    }
}
