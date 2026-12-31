package com.yzq.bsdiff

/**
 * 差分/合并操作的结构化错误模型。
 *
 * 原生引擎绝不会调用 `exit()` 终止宿主进程，所有底层异常均转化为明确的密封错误类型返回。
 */
public sealed interface BsDiffError {
    public val message: String

    /** 入参为空、格式与压缩算法组合非法等。 */
    public data class InvalidArgument(override val message: String) : BsDiffError

    /** 文件不存在、无权限、磁盘满或流读写失败。 */
    public data class IoError(override val message: String) : BsDiffError

    /** 内存分配失败。 */
    public data class OutOfMemory(override val message: String) : BsDiffError

    /** 补丁损坏、截断或包含非法负值/越界控制数据。 */
    public data class CorruptPatch(override val message: String) : BsDiffError

    /** 无法识别的补丁魔数或不受支持的压缩格式。 */
    public data class UnsupportedFormat(override val message: String) : BsDiffError

    /** 底层压缩/解压器报错。 */
    public data class CodecError(override val message: String) : BsDiffError

    /** 调用方通过协程取消或取消令牌主动终止。 */
    public data class Cancelled(override val message: String) : BsDiffError

    /** 合成产物 SHA-256 与内嵌或预期哈希不一致。 */
    public data class ChecksumMismatch(override val message: String) : BsDiffError

    /** 旧文件大小或 SHA-256 指纹与补丁要求不匹配。 */
    public data class OldFileMismatch(override val message: String) : BsDiffError

    /** 输入文件超出当前引擎上限（diff 索引单文件上限 2 GiB）。 */
    public data class FileTooLarge(override val message: String) : BsDiffError

    /** 原生动态库加载失败（JVM / Android）。 */
    public data class NativeLibraryLoadError(
        override val message: String,
        public val cause: Throwable? = null,
    ) : BsDiffError

    /** 未分类错误。 */
    public data class Unknown(
        public val code: Int,
        override val message: String,
    ) : BsDiffError
}

internal fun nativeErrorFromCode(code: Int, detail: String): BsDiffError {
    val safeMessage = detail.ifBlank { "Native error code: $code" }
    return when (code) {
        -1 -> BsDiffError.InvalidArgument(safeMessage)
        -2 -> BsDiffError.IoError(safeMessage)
        -3 -> BsDiffError.OutOfMemory(safeMessage)
        -4 -> BsDiffError.CorruptPatch(safeMessage)
        -5 -> BsDiffError.UnsupportedFormat(safeMessage)
        -6 -> BsDiffError.CodecError(safeMessage)
        -7 -> BsDiffError.Cancelled(safeMessage)
        -8 -> BsDiffError.ChecksumMismatch(safeMessage)
        -9 -> BsDiffError.OldFileMismatch(safeMessage)
        -10 -> BsDiffError.FileTooLarge(safeMessage)
        else -> BsDiffError.Unknown(code, safeMessage)
    }
}
