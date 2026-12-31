package com.yzq.bsdiff.sample.common.data

import androidx.compose.runtime.Immutable

/**
 * 桌面侧栏单行执行记录项。
 */
@Immutable
data class SampleLogEntry(
    val id: Long,
    val level: Level,
    val message: String,
) {
    enum class Level {
        INFO,
        SUCCESS,
        WARN,
        ERROR,
    }
}
