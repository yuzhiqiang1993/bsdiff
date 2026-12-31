package com.yzq.bsdiff.sample.inspector.widget

import androidx.compose.ui.graphics.Color

/**
 * 补丁头协议字段在标尺上的布局定义。
 */
internal data class HeaderFieldSpec(
    val offset: String,
    val name: String,
    val bytes: Int,
    val color: Color,
)
