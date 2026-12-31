package com.yzq.bsdiff

/**
 * 补丁分段压缩算法。
 */
public enum class CompressionCodec(internal val nativeValue: Int) {
    /** 经典 BZip2 压缩（标准 BSDIFF40 唯一支持的算法）。 */
    BZIP2(1),

    /** Zstandard 现代高速压缩（仅 XBSDIF20 格式支持，解压吞吐显著高于 BZip2）。 */
    ZSTD(2),

    /** 不压缩（仅 XBSDIF20 格式支持，适用于外层已整体压缩或低 CPU 占用场景）。 */
    NONE(3);

    internal companion object {
        fun fromNative(value: Int): CompressionCodec = when (value) {
            1 -> BZIP2
            2 -> ZSTD
            3 -> NONE
            else -> BZIP2
        }
    }
}
