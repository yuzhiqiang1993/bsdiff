package com.yzq.bsdiff

import android.content.ContentResolver
import android.net.Uri
import android.os.ParcelFileDescriptor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.withContext
import kotlin.coroutines.coroutineContext

/**
 * Android 10+ Scoped Storage / SAF `Uri` 零拷贝差分扩展。
 */
public suspend fun BsDiff.diffUri(
    contentResolver: ContentResolver,
    oldUri: Uri,
    newUri: Uri,
    patchUri: Uri,
    options: DiffOptions = DiffOptions(),
    dispatcher: CoroutineDispatcher = Dispatchers.IO,
    onProgress: ((BsDiffProgress) -> Unit)? = null,
): BsDiffResult<DiffStats> = runUriOperation(dispatcher) { signal ->
    openReadWriteFds(contentResolver, oldUri, newUri, patchUri) { oldFd, newFd, patchFd ->
        androidJniEngine.diffFdBlocking(
            oldFd = oldFd,
            newFd = newFd,
            patchFd = patchFd,
            options = options,
            cancellation = signal,
            onProgress = onProgress,
        )
    }
}

/**
 * Android 10+ Scoped Storage / SAF `Uri` 零拷贝流式合并扩展。
 */
public suspend fun BsDiff.patchUri(
    contentResolver: ContentResolver,
    oldUri: Uri,
    patchUri: Uri,
    outputUri: Uri,
    options: PatchOptions = PatchOptions(),
    dispatcher: CoroutineDispatcher = Dispatchers.IO,
    onProgress: ((BsDiffProgress) -> Unit)? = null,
): BsDiffResult<PatchStats> = runUriOperation(dispatcher) { signal ->
    openReadWriteFds(contentResolver, oldUri, patchUri, outputUri) { oldFd, patchFd, outFd ->
        androidJniEngine.patchFdBlocking(
            oldFd = oldFd,
            patchFd = patchFd,
            outFd = outFd,
            options = options,
            cancellation = signal,
            onProgress = onProgress,
        )
    }
}

/**
 * 读取 SAF `Uri` 指向补丁文件的头元数据。
 */
public suspend fun BsDiff.inspectUri(
    contentResolver: ContentResolver,
    patchUri: Uri,
    dispatcher: CoroutineDispatcher = Dispatchers.IO,
): BsDiffResult<PatchInfo> = withContext(dispatcher) {
    try {
        val pfd = contentResolver.openFileDescriptor(patchUri, "r")
            ?: return@withContext BsDiffResult.Failure(BsDiffError.IoError("Unable to open patchUri: $patchUri"))
        pfd.use { descriptor ->
            androidJniEngine.inspectFdBlocking(descriptor.fd)
        }
    } catch (e: CancellationException) {
        throw e
    } catch (error: Throwable) {
        BsDiffResult.Failure(BsDiffError.IoError(error.message ?: "Uri inspect I/O failed"))
    }
}

private suspend inline fun <T> runUriOperation(
    dispatcher: CoroutineDispatcher,
    crossinline block: (CancellationSignal) -> BsDiffResult<T>,
): BsDiffResult<T> = withContext(dispatcher) {
    val signal = CancellationSignal()
    val job = coroutineContext[Job]
    val handle = job?.invokeOnCompletion { cause ->
        if (cause != null) {
            signal.cancel()
        }
    }
    try {
        val result = block(signal)
        if (job?.isCancelled == true) {
            throw CancellationException("BsDiff Uri operation cancelled")
        }
        result
    } catch (e: CancellationException) {
        throw e
    } catch (error: Throwable) {
        BsDiffResult.Failure(BsDiffError.IoError(error.message ?: "Uri I/O failed"))
    } finally {
        handle?.dispose()
    }
}

private inline fun <T> openReadWriteFds(
    contentResolver: ContentResolver,
    firstReadUri: Uri,
    secondReadUri: Uri,
    writeUri: Uri,
    action: (Int, Int, Int) -> BsDiffResult<T>,
): BsDiffResult<T> {
    val firstPfd = contentResolver.openFileDescriptor(firstReadUri, "r")
        ?: return BsDiffResult.Failure(BsDiffError.IoError("Unable to open Uri: $firstReadUri"))
    return firstPfd.use { first ->
        val secondPfd = contentResolver.openFileDescriptor(secondReadUri, "r")
            ?: return@use BsDiffResult.Failure(BsDiffError.IoError("Unable to open Uri: $secondReadUri"))
        secondPfd.use { second ->
            val writePfd = openWritableDescriptor(contentResolver, writeUri)
                ?: return@use BsDiffResult.Failure(BsDiffError.IoError("Unable to open output Uri: $writeUri"))
            writePfd.use { out ->
                action(first.fd, second.fd, out.fd)
            }
        }
    }
}

private fun openWritableDescriptor(
    contentResolver: ContentResolver,
    uri: Uri,
): ParcelFileDescriptor? =
    contentResolver.openFileDescriptor(uri, "rw")
        ?: contentResolver.openFileDescriptor(uri, "w")
