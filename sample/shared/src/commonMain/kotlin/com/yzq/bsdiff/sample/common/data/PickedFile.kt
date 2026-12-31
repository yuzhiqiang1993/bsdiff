package com.yzq.bsdiff.sample.common.data

/**
 * 已选中的本机文件描述符（跨平台统一模型）。
 */
data class PickedFile(
    val displayName: String,
    val path: String,
    val sizeBytes: Long,
)
