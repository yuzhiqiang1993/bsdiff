package com.yzq.bsdiff

/**
 * 合并结果统计信息。
 */
public data class PatchStats(
    public val format: PatchFormat,
    public val codec: CompressionCodec,
    public val oldSize: Long,
    public val patchSize: Long,
    public val newSize: Long,
    public val checksumVerified: Boolean,
    public val newSha256: String,
)
