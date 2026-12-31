package com.yzq.bsdiff

/**
 * 跨平台差分/合并底层引擎接口契约。
 *
 * 业务层可通过依赖注入持有此接口并在单元测试中替换或打桩。
 */
public interface BsDiffEngine {
    public fun diffFileBlocking(
        oldPath: String,
        newPath: String,
        patchPath: String,
        options: DiffOptions = DiffOptions(),
        cancellation: CancellationSignal? = null,
        onProgress: ((BsDiffProgress) -> Unit)? = null,
    ): BsDiffResult<DiffStats>

    public fun patchFileBlocking(
        oldPath: String,
        patchPath: String,
        outputPath: String,
        options: PatchOptions = PatchOptions(),
        cancellation: CancellationSignal? = null,
        onProgress: ((BsDiffProgress) -> Unit)? = null,
    ): BsDiffResult<PatchStats>

    public fun inspectFileBlocking(patchPath: String): BsDiffResult<PatchInfo>

    public fun sha256FileBlocking(filePath: String): BsDiffResult<String>

    public fun diffBytesBlocking(
        oldBytes: ByteArray,
        newBytes: ByteArray,
        options: DiffOptions = DiffOptions(),
        cancellation: CancellationSignal? = null,
        onProgress: ((BsDiffProgress) -> Unit)? = null,
    ): BsDiffResult<BytesDiffOutput>

    public fun patchBytesBlocking(
        oldBytes: ByteArray,
        patchBytes: ByteArray,
        options: PatchOptions = PatchOptions(),
        cancellation: CancellationSignal? = null,
        onProgress: ((BsDiffProgress) -> Unit)? = null,
    ): BsDiffResult<BytesPatchOutput>

    public fun inspectBytesBlocking(patchBytes: ByteArray): BsDiffResult<PatchInfo>

    public fun sha256Bytes(bytes: ByteArray): String
}
