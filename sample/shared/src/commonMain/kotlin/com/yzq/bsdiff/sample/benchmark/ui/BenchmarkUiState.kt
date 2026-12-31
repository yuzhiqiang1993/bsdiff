package com.yzq.bsdiff.sample.benchmark.ui

import androidx.compose.runtime.Immutable
import com.yzq.bsdiff.CompressionCodec
import com.yzq.bsdiff.PatchFormat
import com.yzq.bsdiff.sample.common.data.SampleLogEntry
import com.yzq.bsdiff.sample.common.data.SamplePreset

/**
 * 多算法横向基准单向状态机（Slim MVI：UiState / Intent / Effect）。
 */
@Immutable
data class BenchmarkUiState(
    val selectedPreset: SamplePreset = SamplePreset.ASSET_BUNDLE,
    val isRunning: Boolean = false,
    val stepLabel: String = "",
    val rows: List<RowItem> = emptyList(),
) {
    @Immutable
    data class RowItem(
        val label: String,
        val shortLabel: String,
        val format: PatchFormat,
        val codec: CompressionCodec,
        val diffMs: Long,
        val patchMs: Long,
        val patchSize: Long,
        val newSize: Long,
        val ctrlLen: Long,
        val diffLen: Long,
        val extraLen: Long,
    ) {
        val isExpanded: Boolean
            get() = newSize > 0L && patchSize >= newSize

        val savedPercent: Double
            get() = if (newSize <= 0L) {
                0.0
            } else {
                (1.0 - patchSize.toDouble() / newSize.toDouble()) * 100.0
            }

        val patchRatioPercent: Double
            get() = if (newSize <= 0L) {
                0.0
            } else {
                (patchSize.toDouble() / newSize.toDouble()) * 100.0
            }
    }

    @Immutable
    data class MatrixSummary(
        val minCompressedSize: Long,
        val maxCompressedSize: Long,
        val hasCompressedSizeWinner: Boolean,
        val minDiffMs: Long,
        val hasDiffWinner: Boolean,
        val minPatchMs: Long,
        val hasPatchWinner: Boolean,
    )

    fun computeMatrixSummary(): MatrixSummary {
        val compressed = rows.filter { row -> row.codec != CompressionCodec.NONE }
        val minComp = compressed.minOfOrNull { row -> row.patchSize } ?: Long.MAX_VALUE
        val maxComp = compressed.maxOfOrNull { row -> row.patchSize }?.coerceAtLeast(1L) ?: 1L
        val minDiff = rows.minOfOrNull { row -> row.diffMs } ?: 0L
        val maxDiff = rows.maxOfOrNull { row -> row.diffMs } ?: 0L
        val minPatch = rows.minOfOrNull { row -> row.patchMs } ?: 0L
        val maxPatch = rows.maxOfOrNull { row -> row.patchMs } ?: 0L
        return MatrixSummary(
            minCompressedSize = minComp,
            maxCompressedSize = maxComp,
            hasCompressedSizeWinner = compressed.size > 1 && maxComp > minComp,
            minDiffMs = minDiff,
            hasDiffWinner = maxDiff > minDiff,
            minPatchMs = minPatch,
            hasPatchWinner = maxPatch > minPatch,
        )
    }
}

sealed interface BenchmarkIntent {
    data class SelectPreset(val preset: SamplePreset) : BenchmarkIntent
    data object RunSuite : BenchmarkIntent
    data object CancelSuite : BenchmarkIntent
}

sealed interface BenchmarkEffect {
    data class AppendLog(val level: SampleLogEntry.Level, val message: String) : BenchmarkEffect
}
