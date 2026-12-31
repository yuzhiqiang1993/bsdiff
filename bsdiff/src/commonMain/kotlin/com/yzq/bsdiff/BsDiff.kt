package com.yzq.bsdiff

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Job
import kotlinx.coroutines.withContext
import kotlin.coroutines.coroutineContext

/**
 * XeonBsDiff 2.0 跨平台统一入口。
 *
 * 协程挂起方法会自动切换到平台后台 IO 调度器，并将协程取消状态实时透传给原生引擎；
 * 同步阻塞方法适用于非协程环境或纯 Java 服务端调用。参数顺序统一为 `old` 居首。
 */
public object BsDiff {

    private val engine: BsDiffEngine by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        createDefaultBsDiffEngine()
    }

    /** 获取当前平台默认引擎实例，便于接入依赖注入容器。 */
    public fun defaultEngine(): BsDiffEngine = engine

    /** 返回当前运行平台标识（如 `Android API 35` / `JVM · macOS arm64` / `iOS (Kotlin/Native)`）。 */
    public fun platformName(): String = currentPlatformName()

    /** 协程挂起生成补丁文件。 */
    public suspend fun diff(
        oldPath: String,
        newPath: String,
        patchPath: String,
        options: DiffOptions = DiffOptions(),
        dispatcher: CoroutineDispatcher = platformIoDispatcher(),
        onProgress: ((BsDiffProgress) -> Unit)? = null,
    ): BsDiffResult<DiffStats> = runCancellable(dispatcher) { signal ->
        engine.diffFileBlocking(
            oldPath = oldPath,
            newPath = newPath,
            patchPath = patchPath,
            options = options,
            cancellation = signal,
            onProgress = onProgress,
        )
    }

    /** 协程挂起流式合并补丁文件（常量低内存占用，支持大文件与 SHA-256 校验）。 */
    public suspend fun patch(
        oldPath: String,
        patchPath: String,
        outputPath: String,
        options: PatchOptions = PatchOptions(),
        dispatcher: CoroutineDispatcher = platformIoDispatcher(),
        onProgress: ((BsDiffProgress) -> Unit)? = null,
    ): BsDiffResult<PatchStats> = runCancellable(dispatcher) { signal ->
        engine.patchFileBlocking(
            oldPath = oldPath,
            patchPath = patchPath,
            outputPath = outputPath,
            options = options,
            cancellation = signal,
            onProgress = onProgress,
        )
    }

    /** 协程挂起解析补丁文件头元数据（不解压正文）。 */
    public suspend fun inspect(
        patchPath: String,
        dispatcher: CoroutineDispatcher = platformIoDispatcher(),
    ): BsDiffResult<PatchInfo> = withContext(dispatcher) {
        engine.inspectFileBlocking(patchPath)
    }

    /** 协程挂起流式计算文件 SHA-256（64 位小写十六进制）。 */
    public suspend fun sha256(
        filePath: String,
        dispatcher: CoroutineDispatcher = platformIoDispatcher(),
    ): BsDiffResult<String> = withContext(dispatcher) {
        engine.sha256FileBlocking(filePath)
    }

    /** 协程挂起内存字节数组差分（零磁盘落盘）。 */
    public suspend fun diffBytes(
        oldBytes: ByteArray,
        newBytes: ByteArray,
        options: DiffOptions = DiffOptions(),
        dispatcher: CoroutineDispatcher = platformIoDispatcher(),
        onProgress: ((BsDiffProgress) -> Unit)? = null,
    ): BsDiffResult<BytesDiffOutput> = runCancellable(dispatcher) { signal ->
        engine.diffBytesBlocking(
            oldBytes = oldBytes,
            newBytes = newBytes,
            options = options,
            cancellation = signal,
            onProgress = onProgress,
        )
    }

    /** 协程挂起内存字节数组合并（零磁盘落盘）。 */
    public suspend fun patchBytes(
        oldBytes: ByteArray,
        patchBytes: ByteArray,
        options: PatchOptions = PatchOptions(),
        dispatcher: CoroutineDispatcher = platformIoDispatcher(),
        onProgress: ((BsDiffProgress) -> Unit)? = null,
    ): BsDiffResult<BytesPatchOutput> = runCancellable(dispatcher) { signal ->
        engine.patchBytesBlocking(
            oldBytes = oldBytes,
            patchBytes = patchBytes,
            options = options,
            cancellation = signal,
            onProgress = onProgress,
        )
    }

    /** 解析内存补丁字节数组的头元数据。 */
    public fun inspectBytes(patchBytes: ByteArray): BsDiffResult<PatchInfo> =
        engine.inspectBytesBlocking(patchBytes)

    /** 计算内存字节数组 SHA-256（64 位小写十六进制）。 */
    public fun sha256Bytes(bytes: ByteArray): String = engine.sha256Bytes(bytes)

    /** 同步阻塞生成补丁文件。 */
    public fun diffBlocking(
        oldPath: String,
        newPath: String,
        patchPath: String,
        options: DiffOptions = DiffOptions(),
        cancellation: CancellationSignal? = null,
        onProgress: ((BsDiffProgress) -> Unit)? = null,
    ): BsDiffResult<DiffStats> = engine.diffFileBlocking(
        oldPath = oldPath,
        newPath = newPath,
        patchPath = patchPath,
        options = options,
        cancellation = cancellation,
        onProgress = onProgress,
    )

    /** 同步阻塞合并补丁文件。 */
    public fun patchBlocking(
        oldPath: String,
        patchPath: String,
        outputPath: String,
        options: PatchOptions = PatchOptions(),
        cancellation: CancellationSignal? = null,
        onProgress: ((BsDiffProgress) -> Unit)? = null,
    ): BsDiffResult<PatchStats> = engine.patchFileBlocking(
        oldPath = oldPath,
        patchPath = patchPath,
        outputPath = outputPath,
        options = options,
        cancellation = cancellation,
        onProgress = onProgress,
    )

    /** 同步阻塞读取补丁文件头元数据。 */
    public fun inspectBlocking(patchPath: String): BsDiffResult<PatchInfo> =
        engine.inspectFileBlocking(patchPath)

    /** 同步阻塞计算文件 SHA-256。 */
    public fun sha256Blocking(filePath: String): BsDiffResult<String> =
        engine.sha256FileBlocking(filePath)

    private suspend inline fun <T> runCancellable(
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
                throw CancellationException("BsDiff coroutine was cancelled")
            }
            result
        } finally {
            handle?.dispose()
        }
    }
}
