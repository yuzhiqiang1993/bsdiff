package com.yzq.bsdiff.sample.inspector.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.yzq.bsdiff.BsDiff
import com.yzq.bsdiff.BsDiffResult
import com.yzq.bsdiff.PatchOptions
import com.yzq.bsdiff.sample.common.data.SampleFileBridge
import com.yzq.bsdiff.sample.common.data.toDisplayLine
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
 * 补丁头透视镜与内存字节流沙盒业务 ViewModel。
 */
class InspectorViewModel(
    private val fileBridge: SampleFileBridge,
) : ViewModel() {

    private val _uiState = MutableStateFlow(InspectorUiState())
    val uiState: StateFlow<InspectorUiState> = _uiState.asStateFlow()

    private val _effect = Channel<InspectorEffect>(Channel.BUFFERED)
    val effect: Flow<InspectorEffect> = _effect.receiveAsFlow()

    init {
        // 先完成一次空字节哈希预热原生库加载，避免首次内存差分计时掺入动态库冷加载耗时
        BsDiff.inspectBytes(ByteArray(0))
        runMemorySandbox()
    }

    fun dispatch(intent: InspectorIntent) {
        when (intent) {
            InspectorIntent.PickPatchFile -> pickPatchAndInspect()
            is InspectorIntent.InspectPath -> inspectPath(intent.path)
            is InspectorIntent.UpdateOldText -> {
                _uiState.update { state -> state.copy(memoryOldText = intent.text) }
            }
            is InspectorIntent.UpdateNewText -> {
                _uiState.update { state -> state.copy(memoryNewText = intent.text) }
            }
            is InspectorIntent.SelectMemoryProfile -> {
                _uiState.update { state -> state.copy(memoryProfile = intent.profile) }
            }
            InspectorIntent.RunMemorySandbox -> runMemorySandbox()
            is InspectorIntent.CopyText -> copyToClipboard(intent.label, intent.value)
        }
    }

    private fun pickPatchAndInspect() {
        viewModelScope.launch {
            val picked = fileBridge.pickFile("选择要解析的补丁文件") ?: return@launch
            inspectPath(picked.path)
        }
    }

    private fun inspectPath(path: String) {
        viewModelScope.launch {
            when (val result = BsDiff.inspect(path)) {
                is BsDiffResult.Success -> {
                    _uiState.update { state ->
                        state.copy(
                            inspectedPatchPath = path,
                            inspectedPatchInfo = result.value,
                            inspectError = null,
                        )
                    }
                }

                is BsDiffResult.Failure -> {
                    _uiState.update { state ->
                        state.copy(
                            inspectedPatchPath = path,
                            inspectedPatchInfo = null,
                            inspectError = result.error.toDisplayLine(),
                        )
                    }
                }
            }
        }
    }

    private fun runMemorySandbox() {
        val state = _uiState.value
        viewModelScope.launch {
            val oldBytes = state.memoryOldText.encodeToByteArray()
            val newBytes = state.memoryNewText.encodeToByteArray()

            val diffMark = TimeSource.Monotonic.markNow()
            val diffRes = BsDiff.diffBytes(oldBytes, newBytes, state.memoryProfile.toDiffOptions())
            val diffMs = diffMark.elapsedNow().inWholeMilliseconds

            if (diffRes !is BsDiffResult.Success) {
                val error = (diffRes as BsDiffResult.Failure).error
                _uiState.update { cur -> cur.copy(memoryError = error.toDisplayLine()) }
                return@launch
            }

            val patchMark = TimeSource.Monotonic.markNow()
            val patchRes = BsDiff.patchBytes(
                oldBytes = oldBytes,
                patchBytes = diffRes.value.patchBytes,
                options = PatchOptions(expectedNewSha256 = diffRes.value.stats.newSha256),
            )
            val patchMs = patchMark.elapsedNow().inWholeMilliseconds

            when (patchRes) {
                is BsDiffResult.Success -> {
                    val restored = patchRes.value.outputBytes
                    _uiState.update { cur ->
                        cur.copy(
                            memoryError = null,
                            memoryResult = InspectorUiState.MemoryResult(
                                oldBytesCount = oldBytes.size,
                                newBytesCount = newBytes.size,
                                patchBytesCount = diffRes.value.patchBytes.size,
                                diffMs = diffMs,
                                patchMs = patchMs,
                                roundTripMatched = restored.contentEquals(newBytes),
                                newSha256 = patchRes.value.stats.newSha256,
                            ),
                        )
                    }
                }

                is BsDiffResult.Failure -> {
                    _uiState.update { cur -> cur.copy(memoryError = patchRes.error.toDisplayLine()) }
                }
            }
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
            _effect.send(InspectorEffect.ShowToast(toast))
        }
    }
}
