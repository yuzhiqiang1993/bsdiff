package com.yzq.bsdiff.sample.common.data

import com.yzq.bsdiff.CompressionCodec
import com.yzq.bsdiff.DiffOptions
import com.yzq.bsdiff.PatchFormat

/**
 * 补丁格式与压缩算法组合。
 */
enum class DiffProfile(
    val label: String,
    val compactLabel: String,
    val badge: String,
    val format: PatchFormat,
    val codec: CompressionCodec,
    val defaultLevel: Int,
) {
    XBSDIF_ZSTD(
        label = "XBSDIF20 + Zstd",
        compactLabel = "Zstd",
        badge = "默认，速度快且自带 SHA-256",
        format = PatchFormat.XBSDIF20,
        codec = CompressionCodec.ZSTD,
        defaultLevel = 3,
    ),
    BSDIFF40_BZIP2(
        label = "BSDIFF40 + BZip2",
        compactLabel = "BZip2(40)",
        badge = "兼容系统自带 bsdiff / bspatch",
        format = PatchFormat.BSDIFF40,
        codec = CompressionCodec.BZIP2,
        defaultLevel = 9,
    ),
    XBSDIF_BZIP2(
        label = "XBSDIF20 + BZip2",
        compactLabel = "BZip2(20)",
        badge = "体积更小，自带 SHA-256",
        format = PatchFormat.XBSDIF20,
        codec = CompressionCodec.BZIP2,
        defaultLevel = 9,
    ),
    XBSDIF_NONE(
        label = "XBSDIF20 + 不压缩",
        compactLabel = "不压缩",
        badge = "不做压缩，合并开销最低",
        format = PatchFormat.XBSDIF20,
        codec = CompressionCodec.NONE,
        defaultLevel = 0,
    );

    fun toDiffOptions(atomicWrite: Boolean = true): DiffOptions = DiffOptions(
        format = format,
        codec = codec,
        compressionLevel = defaultLevel,
        atomicWrite = atomicWrite,
    )
}
