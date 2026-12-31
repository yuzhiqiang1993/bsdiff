package com.yzq.bsdiff

/**
 * 生成补丁的配置项。
 *
 * @property format 补丁容器格式，默认 [PatchFormat.XBSDIF20]。
 * @property codec 压缩算法，默认 [CompressionCodec.ZSTD]；当 [format] 为 [PatchFormat.BSDIFF40] 时须使用 [CompressionCodec.BZIP2]。
 * @property compressionLevel 压缩级别；`0` 表示采用算法默认值（BZIP2=9，ZSTD=3）。
 * @property atomicWrite 是否先写临时文件并在完成后原子替换目标路径，避免失败残留半成品。
 */
public data class DiffOptions(
    public val format: PatchFormat = PatchFormat.XBSDIF20,
    public val codec: CompressionCodec = CompressionCodec.ZSTD,
    public val compressionLevel: Int = 0,
    public val atomicWrite: Boolean = true,
) {
    public companion object {
        /** 经典兼容预设：生成 100% 互通标准系统的 `BSDIFF40` + `BZIP2` 补丁。 */
        public val StandardBsdiff40: DiffOptions = DiffOptions(
            format = PatchFormat.BSDIFF40,
            codec = CompressionCodec.BZIP2,
            compressionLevel = 9,
            atomicWrite = true,
        )

        /** 现代高速预设：`XBSDIF20` + `ZSTD`（带内嵌 SHA-256 与旧包指纹校验）。 */
        public val FastZstd: DiffOptions = DiffOptions(
            format = PatchFormat.XBSDIF20,
            codec = CompressionCodec.ZSTD,
            compressionLevel = 3,
            atomicWrite = true,
        )

        /** 无压缩预设：`XBSDIF20` + `NONE`（外层已压缩或零解压 CPU 场景）。 */
        public val Uncompressed: DiffOptions = DiffOptions(
            format = PatchFormat.XBSDIF20,
            codec = CompressionCodec.NONE,
            compressionLevel = 0,
            atomicWrite = true,
        )
    }
}
