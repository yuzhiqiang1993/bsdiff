package com.yzq.bsdiff

/**
 * 补丁头只读元数据（无需解压正文即可快速解析）。
 */
public data class PatchInfo(
    public val format: PatchFormat,
    public val codec: CompressionCodec,
    public val hasEmbeddedChecksums: Boolean,
    public val patchSize: Long,
    /** 旧文件字节大小；标准 `BSDIFF40` 格式不记录该字段，返回 `null`。 */
    public val oldSize: Long?,
    public val newSize: Long,
    public val controlBlockSize: Long,
    public val diffBlockSize: Long,
    public val extraBlockSize: Long,
    public val embeddedNewSha256: String?,
    public val embeddedOldSha256Prefix: String?,
)
