package com.yzq.bsdiff

/**
 * 实时流式进度快照。
 */
public data class BsDiffProgress(
    public val phase: BsDiffPhase,
    public val processedBytes: Long,
    public val totalBytes: Long,
) {
    /** 归一化进度 `[0f, 1f]`；当总字节数为 0 时返回 `1f`。 */
    public val fraction: Float
        get() = if (totalBytes <= 0L) {
            1f
        } else {
            (processedBytes.toDouble() / totalBytes.toDouble()).toFloat().coerceIn(0f, 1f)
        }
}
