package com.yzq.bsdiff.sample.safety.ui

import androidx.compose.runtime.Immutable
import com.yzq.bsdiff.sample.common.data.SampleLogEntry

/**
 * 异常与容错测试状态机（Slim MVI：UiState / Intent / Effect）。
 */
@Immutable
data class SafetyUiState(
    val isRunning: Boolean = false,
    val cases: List<CaseItem> = defaultCases(),
) {
    enum class Status {
        IDLE,
        RUNNING,
        PASSED,
        FAILED,
    }

    @Immutable
    data class CaseItem(
        val id: String,
        val title: String,
        val scenario: String,
        val expectedOutcome: String,
        val passedLabel: String,
        val status: Status = Status.IDLE,
        val actualDetail: String = "",
        val elapsedMs: Long? = null,
    )

    companion object {
        fun defaultCases(): List<CaseItem> = listOf(
            CaseItem(
                id = "corrupt_patch",
                title = "损坏的补丁",
                scenario = "把补丁截断成 16 字节再合并，确认返回错误不闪退",
                expectedOutcome = "CorruptPatch",
                passedLabel = "已拦截",
            ),
            CaseItem(
                id = "old_mismatch",
                title = "旧文件不匹配",
                scenario = "用错误旧文件合并 XBSDIF20 补丁，确认前置指纹校验拦住",
                expectedOutcome = "OldFileMismatch",
                passedLabel = "已拦截",
            ),
            CaseItem(
                id = "checksum_tamper",
                title = "补丁内容被改动",
                scenario = "修改补丁头里的 SHA-256 字节，确认合并校验报错",
                expectedOutcome = "ChecksumMismatch",
                passedLabel = "已拦截",
            ),
            CaseItem(
                id = "atomic_rollback",
                title = "失败不破坏原文件",
                scenario = "合并失败时确认目标文件未被覆盖，也没有临时文件残留",
                expectedOutcome = "原文件无损，无残留",
                passedLabel = "无损",
            ),
            CaseItem(
                id = "cancel_midway",
                title = "中途取消任务",
                scenario = "差分 4 MB 数据并在首次进度回调取消，确认立刻中止",
                expectedOutcome = "Cancelled",
                passedLabel = "已取消",
            ),
            CaseItem(
                id = "saf_uri_fd",
                title = "SAF Uri 零拷贝（Android）",
                scenario = "直接用 content:// 文件描述符完成差分、读头与合并，不拷本地副本",
                expectedOutcome = "FD 还原一致",
                passedLabel = "通过",
            ),
        )
    }
}

sealed interface SafetyIntent {
    data object RunAllCases : SafetyIntent
}

sealed interface SafetyEffect {
    data class AppendLog(val level: SampleLogEntry.Level, val message: String) : SafetyEffect
}
