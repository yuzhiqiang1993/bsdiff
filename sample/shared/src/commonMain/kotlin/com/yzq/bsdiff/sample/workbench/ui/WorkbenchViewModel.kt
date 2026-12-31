package com.yzq.bsdiff.sample.workbench.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.yzq.bsdiff.BsDiff
import com.yzq.bsdiff.BsDiffPhase
import com.yzq.bsdiff.BsDiffResult
import com.yzq.bsdiff.PatchFormat
import com.yzq.bsdiff.PatchOptions
import com.yzq.bsdiff.sample.common.data.PickedFile
import com.yzq.bsdiff.sample.common.data.SampleFileBridge
import com.yzq.bsdiff.sample.common.data.SampleLogEntry
import com.yzq.bsdiff.sample.common.data.SamplePreset
import com.yzq.bsdiff.sample.common.data.formatByteSize
import com.yzq.bsdiff.sample.common.data.toDisplayLine
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.time.TimeSource

/**
 * 差分与合并工作台业务 ViewModel（严格 MVI 单向流 + Channel 副作用分离）。
 */
class WorkbenchViewModel(
    private val fileBridge: SampleFileBridge,
) : ViewModel() {

    private val _uiState = MutableStateFlow(WorkbenchUiState())
    val uiState: StateFlow<WorkbenchUiState> = _uiState.asStateFlow()

    private val _effect = Channel<WorkbenchEffect>(Channel.BUFFERED)
    val effect: Flow<WorkbenchEffect> = _effect.receiveAsFlow()

    private var activeJob: Job? = null

    init {
        preparePreset(SamplePreset.ASSET_BUNDLE)
    }

    fun dispatch(intent: WorkbenchIntent) {
        when (intent) {
            is WorkbenchIntent.SelectPreset -> preparePreset(intent.preset)
            WorkbenchIntent.PickOldFile -> pickFileForSlot(FileSlot.OLD)
            WorkbenchIntent.PickNewFile -> pickFileForSlot(FileSlot.NEW)
            WorkbenchIntent.PickPatchFile -> pickFileForSlot(FileSlot.PATCH)
            is WorkbenchIntent.SelectProfile -> {
                _uiState.update { state -> state.copy(selectedProfile = intent.profile, lastError = null) }
            }
            is WorkbenchIntent.ToggleVerifyChecksum -> {
                _uiState.update { state -> state.copy(verifyChecksumOnPatch = intent.enabled) }
            }
            WorkbenchIntent.RunFullPipeline -> runFullPipeline()
            WorkbenchIntent.RunDiffOnly -> runDiffOnly()
            WorkbenchIntent.RunPatchOnly -> runPatchOnly()
            WorkbenchIntent.CancelOperation -> activeJob?.cancel()
            WorkbenchIntent.OpenCurrentPatchInInspector -> openCurrentPatch()
            is WorkbenchIntent.CopyText -> copyToClipboard(intent.label, intent.value)
        }
    }

    private fun preparePreset(preset: SamplePreset) {
        if (_uiState.value.running != null) {
            return
        }
        viewModelScope.launch {
            try {
                _uiState.update { state ->
                    state.copy(selectedPreset = preset, isCustomFiles = false, lastError = null)
                }
                val pair = fileBridge.generateSamplePair(preset)
                _uiState.update { state ->
                    state.copy(
                        oldFile = pair.oldFile,
                        newFile = pair.newFile,
                        patchFile = null,
                        lastRunMode = WorkbenchUiState.RunMode.IDLE,
                        lastDiff = null,
                        lastPatch = null,
                    )
                }
                emitLog(SampleLogEntry.Level.INFO, "样本 ${preset.shortToken} · ${formatByteSize(pair.oldFile.sizeBytes)}")
            } catch (e: CancellationException) {
                throw e
            } catch (error: Throwable) {
                val msg = "生成样本失败：${error.message ?: error::class.simpleName}"
                _uiState.update { state -> state.copy(lastError = msg) }
                emitLog(SampleLogEntry.Level.ERROR, msg)
            }
        }
    }

    private fun pickFileForSlot(slot: FileSlot) {
        val title = when (slot) {
            FileSlot.OLD -> "选择旧文件"
            FileSlot.NEW -> "选择新文件"
            FileSlot.PATCH -> "选择补丁文件"
        }
        viewModelScope.launch {
            val picked = fileBridge.pickFile(title) ?: return@launch
            when (slot) {
                FileSlot.OLD -> updateCustomSource(old = picked, new = _uiState.value.newFile)
                FileSlot.NEW -> updateCustomSource(old = _uiState.value.oldFile, new = picked)
                FileSlot.PATCH -> {
                    _uiState.update { state -> state.copy(patchFile = picked, lastError = null) }
                    _effect.send(WorkbenchEffect.PatchProduced(picked.path))
                }
            }
            emitLog(SampleLogEntry.Level.INFO, "${slot.name} ${picked.displayName}")
        }
    }

    private fun updateCustomSource(old: PickedFile?, new: PickedFile?) {
        _uiState.update { state ->
            state.copy(
                oldFile = old,
                newFile = new,
                isCustomFiles = true,
                lastRunMode = WorkbenchUiState.RunMode.IDLE,
                lastDiff = null,
                lastPatch = null,
                lastError = null,
            )
        }
    }

    private fun runFullPipeline() {
        val state = _uiState.value
        val oldFile = state.oldFile
        val newFile = state.newFile
        if (oldFile == null || newFile == null) {
            _uiState.update { cur -> cur.copy(lastError = "请先准备旧文件与新文件") }
            return
        }
        val patchPath = buildPatchOutputPath()
        val outputPath = "${fileBridge.workspaceDirectory()}/workbench_rebuilt.bin"

        activeJob?.cancel()
        activeJob = viewModelScope.launch {
            startRunState(WorkbenchUiState.RunMode.FULL_VERIFY, "生成补丁并合并", BsDiffPhase.READING)
            try {
                val diffSummary = executeDiffStep(
                    oldPath = oldFile.path,
                    newPath = newFile.path,
                    patchPath = patchPath,
                    mode = WorkbenchUiState.RunMode.FULL_VERIFY,
                ) ?: return@launch

                executePatchStep(
                    oldPath = oldFile.path,
                    patchPath = diffSummary.patchPath,
                    outputPath = outputPath,
                    expectedNewSha = diffSummary.stats.newSha256,
                    mode = WorkbenchUiState.RunMode.FULL_VERIFY,
                    diffElapsedMs = diffSummary.elapsedMs,
                )
            } catch (e: CancellationException) {
                handleCancelled("已中止，临时文件已清理")
                throw e
            }
        }
    }

    private fun runDiffOnly() {
        val state = _uiState.value
        val oldFile = state.oldFile
        val newFile = state.newFile
        if (oldFile == null || newFile == null) {
            _uiState.update { cur -> cur.copy(lastError = "请先准备旧文件与新文件") }
            return
        }
        val patchPath = buildPatchOutputPath()

        activeJob?.cancel()
        activeJob = viewModelScope.launch {
            startRunState(WorkbenchUiState.RunMode.DIFF_ONLY, "生成补丁", BsDiffPhase.READING)
            try {
                val summary = executeDiffStep(
                    oldPath = oldFile.path,
                    newPath = newFile.path,
                    patchPath = patchPath,
                    mode = WorkbenchUiState.RunMode.DIFF_ONLY,
                )
                if (summary != null) {
                    _uiState.update { cur -> cur.copy(running = null) }
                    emitLog(SampleLogEntry.Level.SUCCESS, "Diff ${summary.elapsedMs}ms · ${formatByteSize(summary.stats.patchSize)}")
                }
            } catch (e: CancellationException) {
                handleCancelled("已取消差分任务")
                throw e
            }
        }
    }

    private fun runPatchOnly() {
        val state = _uiState.value
        val oldFile = state.oldFile
        val patchFile = state.patchFile
        if (oldFile == null || patchFile == null) {
            _uiState.update { cur -> cur.copy(lastError = "请先准备旧文件与补丁文件") }
            return
        }
        val outputPath = "${fileBridge.workspaceDirectory()}/workbench_rebuilt.bin"
        val expectedSha = state.lastDiff?.takeIf { diff -> diff.patchPath == patchFile.path }?.stats?.newSha256

        activeJob?.cancel()
        activeJob = viewModelScope.launch {
            startRunState(WorkbenchUiState.RunMode.PATCH_ONLY, "合并补丁", BsDiffPhase.VERIFYING)
            try {
                executePatchStep(
                    oldPath = oldFile.path,
                    patchPath = patchFile.path,
                    outputPath = outputPath,
                    expectedNewSha = expectedSha,
                    mode = WorkbenchUiState.RunMode.PATCH_ONLY,
                    diffElapsedMs = null,
                )
            } catch (e: CancellationException) {
                handleCancelled("已取消合并任务")
                throw e
            }
        }
    }

    private suspend fun executeDiffStep(
        oldPath: String,
        newPath: String,
        patchPath: String,
        mode: WorkbenchUiState.RunMode,
    ): WorkbenchUiState.DiffSummary? {
        val profile = _uiState.value.selectedProfile
        val mark = TimeSource.Monotonic.markNow()
        val result = BsDiff.diff(
            oldPath = oldPath,
            newPath = newPath,
            patchPath = patchPath,
            options = profile.toDiffOptions(),
        ) { progress ->
            val fraction = mapDiffFraction(mode, progress.phase, progress.fraction)
            updateRunningProgress(mode, progress.phase, fraction)
        }
        val elapsed = mark.elapsedNow().inWholeMilliseconds

        return when (result) {
            is BsDiffResult.Success -> {
                val stats = result.value
                val summary = WorkbenchUiState.DiffSummary(patchPath, elapsed, stats)
                val pickedPatch = PickedFile(
                    displayName = patchPath.substringAfterLast('/'),
                    path = patchPath,
                    sizeBytes = stats.patchSize,
                )
                _uiState.update { cur ->
                    cur.copy(patchFile = pickedPatch, lastDiff = summary, lastError = null)
                }
                _effect.send(WorkbenchEffect.PatchProduced(patchPath))
                summary
            }

            is BsDiffResult.Failure -> {
                val msg = result.error.toDisplayLine()
                _uiState.update { cur -> cur.copy(running = null, lastError = msg) }
                emitLog(SampleLogEntry.Level.ERROR, msg)
                null
            }
        }
    }

    private suspend fun executePatchStep(
        oldPath: String,
        patchPath: String,
        outputPath: String,
        expectedNewSha: String?,
        mode: WorkbenchUiState.RunMode,
        diffElapsedMs: Long?,
    ) {
        val verify = _uiState.value.verifyChecksumOnPatch
        val expectedForCheck = if (verify) {
            expectedNewSha
        } else {
            null
        }
        val mark = TimeSource.Monotonic.markNow()
        val result = BsDiff.patch(
            oldPath = oldPath,
            patchPath = patchPath,
            outputPath = outputPath,
            options = PatchOptions(
                verifyEmbeddedChecksum = verify,
                expectedNewSha256 = expectedForCheck,
                atomicWrite = true,
            ),
        ) { progress ->
            val fraction = mapPatchFraction(mode, progress.phase, progress.fraction)
            updateRunningProgress(mode, progress.phase, fraction)
        }
        val elapsed = mark.elapsedNow().inWholeMilliseconds
        val memMb = fileBridge.currentMemoryMb()

        when (result) {
            is BsDiffResult.Success -> {
                val stats = result.value
                val matchesNew = expectedNewSha?.equals(stats.newSha256, ignoreCase = true)
                _uiState.update { cur ->
                    cur.copy(
                        running = null,
                        lastRunMode = mode,
                        lastPatch = WorkbenchUiState.PatchSummary(
                            outputPath = outputPath,
                            elapsedMs = elapsed,
                            stats = stats,
                            peakMemoryMb = memMb,
                            matchesExpectedNew = matchesNew,
                        ),
                        lastError = null,
                    )
                }
                val logText = if (diffElapsedMs != null) {
                    "${formatByteSize(stats.patchSize)} · ${diffElapsedMs}/${elapsed}ms"
                } else {
                    "Patch ${elapsed}ms · ${formatByteSize(stats.newSize)}"
                }
                emitLog(SampleLogEntry.Level.SUCCESS, logText)
            }

            is BsDiffResult.Failure -> {
                val msg = result.error.toDisplayLine()
                _uiState.update { cur -> cur.copy(running = null, lastError = msg) }
                emitLog(SampleLogEntry.Level.ERROR, msg)
            }
        }
    }

    private fun startRunState(
        mode: WorkbenchUiState.RunMode,
        title: String,
        initialPhase: BsDiffPhase,
    ) {
        _uiState.update { cur ->
            val clearDiff = mode == WorkbenchUiState.RunMode.FULL_VERIFY
            val clearPatch = mode != WorkbenchUiState.RunMode.PATCH_ONLY
            cur.copy(
                lastError = null,
                lastRunMode = mode,
                lastDiff = if (clearDiff) {
                    null
                } else {
                    cur.lastDiff
                },
                lastPatch = if (clearPatch) {
                    null
                } else {
                    cur.lastPatch
                },
                running = WorkbenchUiState.RunningState(
                    mode = mode,
                    actionTitle = title,
                    phase = initialPhase,
                    normalizedFraction = 0.02f,
                ),
            )
        }
    }

    private fun updateRunningProgress(
        mode: WorkbenchUiState.RunMode,
        phase: BsDiffPhase,
        fraction: Float,
    ) {
        _uiState.update { cur ->
            val currentTitle = cur.running?.actionTitle ?: ""
            cur.copy(
                running = WorkbenchUiState.RunningState(
                    mode = mode,
                    actionTitle = currentTitle,
                    phase = phase,
                    normalizedFraction = fraction,
                )
            )
        }
    }

    private fun mapDiffFraction(
        mode: WorkbenchUiState.RunMode,
        phase: BsDiffPhase,
        raw: Float,
    ): Float {
        if (mode != WorkbenchUiState.RunMode.FULL_VERIFY) {
            return raw.coerceIn(0f, 1f)
        }
        val base = when (phase) {
            BsDiffPhase.READING -> 0.00f
            BsDiffPhase.INDEXING -> 0.12f
            BsDiffPhase.DIFFING -> 0.25f
            BsDiffPhase.COMPRESSING -> 0.52f
            else -> 0.60f
        }
        val span = when (phase) {
            BsDiffPhase.READING -> 0.12f
            BsDiffPhase.INDEXING -> 0.13f
            BsDiffPhase.DIFFING -> 0.27f
            BsDiffPhase.COMPRESSING -> 0.13f
            else -> 0.05f
        }
        return (base + raw * span).coerceIn(0f, 0.65f)
    }

    private fun mapPatchFraction(
        mode: WorkbenchUiState.RunMode,
        phase: BsDiffPhase,
        raw: Float,
    ): Float {
        if (mode != WorkbenchUiState.RunMode.FULL_VERIFY) {
            return raw.coerceIn(0f, 1f)
        }
        return if (phase == BsDiffPhase.VERIFYING) {
            (0.65f + raw * 0.08f).coerceIn(0.65f, 0.73f)
        } else {
            (0.73f + raw * 0.27f).coerceIn(0.73f, 1.0f)
        }
    }

    private fun buildPatchOutputPath(): String {
        val profile = _uiState.value.selectedProfile
        val ext = if (profile.format == PatchFormat.BSDIFF40) {
            "bsdiff40"
        } else {
            "xbsdif20"
        }
        return "${fileBridge.workspaceDirectory()}/workbench_${profile.codec.name.lowercase()}.$ext"
    }

    private fun openCurrentPatch() {
        val patchPath = _uiState.value.patchFile?.path ?: return
        viewModelScope.launch {
            _effect.send(WorkbenchEffect.OpenInspector(patchPath))
        }
    }

    private fun copyToClipboard(label: String, value: String) {
        val copied = fileBridge.copyToClipboard(value)
        viewModelScope.launch {
            val toast = if (copied) {
                "已复制$label"
            } else {
                "复制失败，请重试"
            }
            _effect.send(WorkbenchEffect.ShowToast(toast))
        }
    }

    private suspend fun handleCancelled(toast: String) {
        _uiState.update { cur -> cur.copy(running = null) }
        _effect.send(WorkbenchEffect.ShowToast(toast))
        emitLog(SampleLogEntry.Level.WARN, "任务已中止")
    }

    private suspend fun emitLog(level: SampleLogEntry.Level, message: String) {
        _effect.send(WorkbenchEffect.AppendLog(level, message))
    }

    private enum class FileSlot {
        OLD,
        NEW,
        PATCH,
    }
}
