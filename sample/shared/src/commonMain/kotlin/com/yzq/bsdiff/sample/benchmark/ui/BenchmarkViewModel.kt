package com.yzq.bsdiff.sample.benchmark.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.yzq.bsdiff.BsDiff
import com.yzq.bsdiff.BsDiffResult
import com.yzq.bsdiff.CompressionCodec
import com.yzq.bsdiff.DiffOptions
import com.yzq.bsdiff.PatchFormat
import com.yzq.bsdiff.PatchOptions
import com.yzq.bsdiff.sample.common.data.SampleFileBridge
import com.yzq.bsdiff.sample.common.data.SampleLogEntry
import com.yzq.bsdiff.sample.common.data.SamplePreset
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
 * 多算法横向基准业务 ViewModel。
 */
class BenchmarkViewModel(
    private val fileBridge: SampleFileBridge,
) : ViewModel() {

    private val _uiState = MutableStateFlow(BenchmarkUiState())
    val uiState: StateFlow<BenchmarkUiState> = _uiState.asStateFlow()

    private val _effect = Channel<BenchmarkEffect>(Channel.BUFFERED)
    val effect: Flow<BenchmarkEffect> = _effect.receiveAsFlow()

    private var activeJob: Job? = null

    fun dispatch(intent: BenchmarkIntent) {
        when (intent) {
            is BenchmarkIntent.SelectPreset -> {
                if (!_uiState.value.isRunning) {
                    _uiState.update { state -> state.copy(selectedPreset = intent.preset) }
                }
            }
            BenchmarkIntent.RunSuite -> runSuite()
            BenchmarkIntent.CancelSuite -> activeJob?.cancel()
        }
    }

    private fun runSuite() {
        if (_uiState.value.isRunning) {
            return
        }
        val preset = _uiState.value.selectedPreset
        activeJob?.cancel()
        activeJob = viewModelScope.launch {
            _uiState.update { state ->
                state.copy(
                    isRunning = true,
                    stepLabel = "生成 ${preset.shortToken} 基准样本…",
                    rows = emptyList(),
                )
            }
            try {
                val collected = executeBenchmarkMatrix(preset)
                _uiState.update { state ->
                    state.copy(
                        isRunning = false,
                        stepLabel = "已完成 ${collected.size} 组对比（${preset.shortToken}）",
                    )
                }
                _effect.send(BenchmarkEffect.AppendLog(SampleLogEntry.Level.SUCCESS, "对比 ${preset.shortToken} 完成"))
            } catch (e: CancellationException) {
                _uiState.update { state -> state.copy(isRunning = false, stepLabel = "基准测试已中止") }
                _effect.send(BenchmarkEffect.AppendLog(SampleLogEntry.Level.WARN, "基准已中止"))
                throw e
            } catch (error: Throwable) {
                val detail = error.message ?: error::class.simpleName
                _uiState.update { state -> state.copy(isRunning = false, stepLabel = "失败：$detail") }
                _effect.send(BenchmarkEffect.AppendLog(SampleLogEntry.Level.ERROR, "基准失败：$detail"))
            }
        }
    }

    private suspend fun executeBenchmarkMatrix(preset: SamplePreset): List<BenchmarkUiState.RowItem> {
        val pair = fileBridge.generateSamplePair(preset)
        val workspace = fileBridge.workspaceDirectory()
        val cases = buildBenchmarkCases()
        val collected = mutableListOf<BenchmarkUiState.RowItem>()

        for ((index, caseDef) in cases.withIndex()) {
            _uiState.update { state ->
                state.copy(stepLabel = "${index + 1}/${cases.size} ${caseDef.label}")
            }
            val row = runSingleCase(
                oldPath = pair.oldFile.path,
                newPath = pair.newFile.path,
                workspace = workspace,
                index = index,
                caseDef = caseDef,
            )
            if (row != null) {
                collected.add(row)
                _uiState.update { state -> state.copy(rows = collected.toList()) }
            }
        }
        return collected
    }

    private suspend fun runSingleCase(
        oldPath: String,
        newPath: String,
        workspace: String,
        index: Int,
        caseDef: CaseDef,
    ): BenchmarkUiState.RowItem? {
        val patchPath = "$workspace/bench_$index.patch"
        val outPath = "$workspace/bench_$index.out"

        val diffMark = TimeSource.Monotonic.markNow()
        val diffRes = BsDiff.diff(oldPath, newPath, patchPath, caseDef.options)
        val diffMs = diffMark.elapsedNow().inWholeMilliseconds

        if (diffRes !is BsDiffResult.Success) {
            val error = (diffRes as BsDiffResult.Failure).error
            _effect.send(BenchmarkEffect.AppendLog(SampleLogEntry.Level.ERROR, "${caseDef.shortLabel}: ${error.toDisplayLine()}"))
            return null
        }

        val patchMark = TimeSource.Monotonic.markNow()
        val patchRes = BsDiff.patch(
            oldPath = oldPath,
            patchPath = patchPath,
            outputPath = outPath,
            options = PatchOptions(expectedNewSha256 = diffRes.value.newSha256),
        )
        val patchMs = patchMark.elapsedNow().inWholeMilliseconds

        if (patchRes !is BsDiffResult.Success) {
            val error = (patchRes as BsDiffResult.Failure).error
            _effect.send(BenchmarkEffect.AppendLog(SampleLogEntry.Level.ERROR, "${caseDef.shortLabel}: ${error.toDisplayLine()}"))
            return null
        }

        val stats = diffRes.value
        return BenchmarkUiState.RowItem(
            label = caseDef.label,
            shortLabel = caseDef.shortLabel,
            format = stats.format,
            codec = stats.codec,
            diffMs = diffMs,
            patchMs = patchMs,
            patchSize = stats.patchSize,
            newSize = stats.newSize,
            ctrlLen = stats.controlBlockSize,
            diffLen = stats.diffBlockSize,
            extraLen = stats.extraBlockSize,
        )
    }

    private fun buildBenchmarkCases(): List<CaseDef> = listOf(
        CaseDef("BSDIFF40 + BZip2 (Lv.9)", "BZip2 Lv.9", DiffOptions.StandardBsdiff40),
        CaseDef("XBSDIF20 + Zstd (Lv.3)", "Zstd Lv.3", DiffOptions(PatchFormat.XBSDIF20, CompressionCodec.ZSTD, 3)),
        CaseDef("XBSDIF20 + Zstd (Lv.9)", "Zstd Lv.9", DiffOptions(PatchFormat.XBSDIF20, CompressionCodec.ZSTD, 9)),
        CaseDef("XBSDIF20 + 不压缩", "不压缩", DiffOptions.Uncompressed),
    )

    private data class CaseDef(
        val label: String,
        val shortLabel: String,
        val options: DiffOptions,
    )
}
