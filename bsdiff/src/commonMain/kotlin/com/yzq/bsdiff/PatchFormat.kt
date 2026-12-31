package com.yzq.bsdiff

/**
 * 补丁容器格式。
 */
public enum class PatchFormat(internal val nativeValue: Int) {
    /**
     * 经典标准 `BSDIFF40` 格式（仅搭配 [CompressionCodec.BZIP2]），
     * 与 FreeBSD / Linux / macOS 系统自带的 `bsdiff` / `bspatch` 100% 互通。
     */
    BSDIFF40(1),

    /**
     * 现代扩展 `XBSDIF20` 格式，支持 [CompressionCodec.ZSTD] / [CompressionCodec.BZIP2] / [CompressionCodec.NONE]，
     * 并在 96 字节文件头中内嵌旧文件指纹与目标文件完整 SHA-256 校验值。
     */
    XBSDIF20(2);

    internal companion object {
        fun fromNative(value: Int): PatchFormat = when (value) {
            1 -> BSDIFF40
            2 -> XBSDIF20
            else -> XBSDIF20
        }
    }
}
