package com.yzq.bsdiff.sample.workbench.ui

import androidx.compose.runtime.Immutable
import com.yzq.bsdiff.BsDiffPhase
import com.yzq.bsdiff.DiffStats
import com.yzq.bsdiff.PatchStats
import com.yzq.bsdiff.sample.common.data.DiffProfile
import com.yzq.bsdiff.sample.common.data.PickedFile
import com.yzq.bsdiff.sample.common.data.SampleLogEntry
import com.yzq.bsdiff.sample.common.data.SamplePreset

/**
 * 工作台单向状态机（Slim MVI：UiState / Intent / Effect 物理内聚）。
 */
@Immutable
data class WorkbenchUiState(
    val selectedPreset: SamplePreset = SamplePreset.ASSET_BUNDLE,
    val isCustomFiles: Boolean = false,
    val selectedProfile: DiffProfile = DiffProfile.XBSDIF_ZSTD,
    val verifyChecksumOnPatch: Boolean = true,
    val oldFile: PickedFile? = null,
    val newFile: PickedFile? = null,
    val patchFile: PickedFile? = null,
    val lastRunMode: RunMode = RunMode.IDLE,
    val running: RunningState? = null,
    val lastDiff: DiffSummary? = null,
    val lastPatch: PatchSummary? = null,
    val lastError: String? = null,
) {
    enum class RunMode {
        IDLE,
        FULL_VERIFY,
        DIFF_ONLY,
        PATCH_ONLY,
    }

    @Immutable
    data class RunningState(
        val mode: RunMode,
        val actionTitle: String,
        val phase: BsDiffPhase,
        val normalizedFraction: Float,
    )

    @Immutable
    data class DiffSummary(
        val patchPath: String,
        val elapsedMs: Long,
        val stats: DiffStats,
    )

    @Immutable
    data class PatchSummary(
        val outputPath: String,
        val elapsedMs: Long,
        val stats: PatchStats,
        val peakMemoryMb: Double?,
        val matchesExpectedNew: Boolean?,
    )
}

/**
 * 工作台用户交互意图。
 */
sealed interface WorkbenchIntent {
    data class SelectPreset(val preset: SamplePreset) : WorkbenchIntent
    data object PickOldFile : WorkbenchIntent
    data object PickNewFile : WorkbenchIntent
    data object PickPatchFile : WorkbenchIntent
    data class SelectProfile(val profile: DiffProfile) : WorkbenchIntent
    data class ToggleVerifyChecksum(val enabled: Boolean) : WorkbenchIntent
    data object RunFullPipeline : WorkbenchIntent
    data object RunDiffOnly : WorkbenchIntent
    data object RunPatchOnly : WorkbenchIntent
    data object CancelOperation : WorkbenchIntent
    data object OpenCurrentPatchInInspector : WorkbenchIntent
    data class CopyText(val label: String, val value: String) : WorkbenchIntent
}

/**
 * 工作台一次性副作用事件（经 Channel 发射，不污染 UiState）。
 */
sealed interface WorkbenchEffect {
    data class ShowToast(val message: String) : WorkbenchEffect
    data class PatchProduced(val patchPath: String) : WorkbenchEffect
    data class OpenInspector(val patchPath: String) : WorkbenchEffect
    data class AppendLog(val level: SampleLogEntry.Level, val message: String) : WorkbenchEffect
}
