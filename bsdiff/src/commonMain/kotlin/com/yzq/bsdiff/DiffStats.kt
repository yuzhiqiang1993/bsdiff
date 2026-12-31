package com.yzq.bsdiff

/**
 * 差分结果统计信息。
 */
public data class DiffStats(
    public val format: PatchFormat,
    public val codec: CompressionCodec,
    public val oldSize: Long,
    public val newSize: Long,
    public val patchSize: Long,
    public val controlBlockSize: Long,
    public val diffBlockSize: Long,
    public val extraBlockSize: Long,
    public val oldSha256: String,
    public val newSha256: String,
    public val patchSha256: String,
) {
    /** 补丁体积占新文件体积的比例（例如 `0.05` 表示补丁占新文件的 5%）。 */
    public val patchToNewRatio: Double
        get() = if (newSize <= 0L) {
            0.0
        } else {
            patchSize.toDouble() / newSize.toDouble()
        }

    /** 相比全量下载新文件节省的字节占比（可能为负，表示极小或无压缩文件略有膨胀）。 */
    public val trafficSavedRatio: Double
        get() = if (newSize <= 0L) {
            0.0
        } else {
            1.0 - patchToNewRatio
        }
}
