package com.yzq.bsdiff.sample.common.data

/**
 * 内置样本规模预设。
 */
enum class SamplePreset(
    val label: String,
    val shortToken: String,
    val oldSizeBytes: Int,
    val modifiedBytes: Int,
    val appendedBytes: Int,
) {
    CONFIG_TEXT(
        label = "配置与脚本",
        shortToken = "128K",
        oldSizeBytes = 128 * 1024,
        modifiedBytes = 4 * 1024,
        appendedBytes = 2 * 1024,
    ),
    ASSET_BUNDLE(
        label = "资源包",
        shortToken = "3M",
        oldSizeBytes = 3 * 1024 * 1024,
        modifiedBytes = 96 * 1024,
        appendedBytes = 48 * 1024,
    ),
    LARGE_STREAM(
        label = "大文件压测",
        shortToken = "12M",
        oldSizeBytes = 12 * 1024 * 1024,
        modifiedBytes = 256 * 1024,
        appendedBytes = 128 * 1024,
    ),
}
