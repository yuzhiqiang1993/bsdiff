package com.yzq.bsdiff.sample.safety.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.yzq.bsdiff.BsDiff
import com.yzq.bsdiff.BsDiffError
import com.yzq.bsdiff.BsDiffResult
import com.yzq.bsdiff.CancellationSignal
import com.yzq.bsdiff.DiffOptions
import com.yzq.bsdiff.PatchOptions
import com.yzq.bsdiff.sample.common.data.SampleFileBridge
import com.yzq.bsdiff.sample.common.data.SampleLogEntry
import kotlinx.coroutines.CancellationException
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
 * 原生零崩溃与安全容错演练业务 ViewModel。
 */
class SafetyViewModel(
    private val fileBridge: SampleFileBridge,
) : ViewModel() {

    private val _uiState = MutableStateFlow(SafetyUiState())
    val uiState: StateFlow<SafetyUiState> = _uiState.asStateFlow()

    private val _effect = Channel<SafetyEffect>(Channel.BUFFERED)
    val effect: Flow<SafetyEffect> = _effect.receiveAsFlow()

    fun dispatch(intent: SafetyIntent) {
        when (intent) {
            SafetyIntent.RunAllCases -> runSuite()
        }
    }

    private fun runSuite() {
        if (_uiState.value.isRunning) {
            return
        }
        viewModelScope.launch {
            _uiState.update { state ->
                state.copy(isRunning = true, cases = SafetyUiState.defaultCases())
            }
            val seedOld = ByteArray(64 * 1024) { index -> ((index * 37) and 0xFF).toByte() }
            val seedNew = seedOld.copyOf().also { copy ->
                for (index in 1024 until 2048) {
                    copy[index] = (copy[index].toInt() xor 0x5A).toByte()
                }
            }
            val validDiff = BsDiff.diffBytes(seedOld, seedNew, DiffOptions.FastZstd)
            val validPatch = (validDiff as? BsDiffResult.Success)?.value?.patchBytes ?: ByteArray(0)

            runCase("corrupt_patch") { checkCorruptPatch(seedOld, validPatch) }
            runCase("old_mismatch") { checkOldMismatch(seedOld.size, validPatch) }
            runCase("checksum_tamper") { checkTamperedChecksum(seedOld, validPatch) }
            runCase("atomic_rollback") { checkAtomicRollback(seedOld) }
            runCase("cancel_midway") { checkCancellation() }
            runCase("saf_uri_fd") { checkAndroidUriZeroCopy() }

            _uiState.update { state -> state.copy(isRunning = false) }
            val passed = _uiState.value.cases.count { item -> item.status == SafetyUiState.Status.PASSED }
            _effect.send(SafetyEffect.AppendLog(SampleLogEntry.Level.SUCCESS, "容错测试 $passed/${_uiState.value.cases.size} 通过"))
        }
    }

    private suspend fun checkCorruptPatch(seedOld: ByteArray, validPatch: ByteArray): Pair<Boolean, String> {
        val truncated = validPatch.copyOf(16.coerceAtMost(validPatch.size))
        val result = BsDiff.patchBytes(seedOld, truncated)
        val error = (result as? BsDiffResult.Failure)?.error
        return if (error is BsDiffError.CorruptPatch) {
            true to "CorruptPatch · ${error.message}"
        } else {
            false to "预期 CorruptPatch，实际：$result"
        }
    }

    private suspend fun checkOldMismatch(size: Int, validPatch: ByteArray): Pair<Boolean, String> {
        val wrongOld = ByteArray(size) { index -> ((index * 13 + 7) and 0xFF).toByte() }
        val result = BsDiff.patchBytes(wrongOld, validPatch)
        val error = (result as? BsDiffResult.Failure)?.error
        return if (error is BsDiffError.OldFileMismatch) {
            true to "OldFileMismatch · ${error.message}"
        } else {
            false to "预期 OldFileMismatch，实际：$result"
        }
    }

    private suspend fun checkTamperedChecksum(seedOld: ByteArray, validPatch: ByteArray): Pair<Boolean, String> {
        val tampered = validPatch.copyOf()
        if (tampered.size > 64) {
            tampered[60] = (tampered[60].toInt() xor 0x01).toByte()
        }
        val result = BsDiff.patchBytes(seedOld, tampered)
        val error = (result as? BsDiffResult.Failure)?.error
        return if (error is BsDiffError.ChecksumMismatch) {
            true to "ChecksumMismatch · ${error.message}"
        } else {
            false to "预期 ChecksumMismatch，实际：$result"
        }
    }

    private suspend fun checkAtomicRollback(seedOld: ByteArray): Pair<Boolean, String> {
        val workspace = fileBridge.workspaceDirectory()
        val oldPath = "$workspace/safety_old.bin"
        val badPatchPath = "$workspace/safety_bad.patch"
        val targetPath = "$workspace/safety_protected.bin"
        val sentinel = "PRODUCTION_APP_DATA_SAFE_V1".encodeToByteArray()

        fileBridge.writeBytes(oldPath, seedOld)
        fileBridge.writeBytes(badPatchPath, byteArrayOf(0x00, 0x01, 0x02, 0x03))
        fileBridge.writeBytes(targetPath, sentinel)

        val result = BsDiff.patch(oldPath, badPatchPath, targetPath, PatchOptions(atomicWrite = true))
        val afterBytes = fileBridge.readBytes(targetPath)
        val tempRemains = fileBridge.findFilesContaining(workspace, ".xeon_tmp_")

        val passed = result is BsDiffResult.Failure && afterBytes.contentEquals(sentinel) && tempRemains.isEmpty()
        val detail = if (passed) {
            "原目标文件内容未变，无临时文件残留"
        } else {
            "结果异常：$result，残留临时文件 ${tempRemains.size} 个"
        }
        return passed to detail
    }

    private fun checkCancellation(): Pair<Boolean, String> {
        val bigA = ByteArray(4 * 1024 * 1024) { index -> ((index * 17) and 0xFF).toByte() }
        val bigB = ByteArray(4 * 1024 * 1024) { index -> ((index * 29 + 3) and 0xFF).toByte() }
        val signal = CancellationSignal()
        val result = BsDiff.defaultEngine().diffBytesBlocking(
            oldBytes = bigA,
            newBytes = bigB,
            options = DiffOptions.FastZstd,
            cancellation = signal,
            onProgress = { progressEvent ->
                if (progressEvent.processedBytes >= 0L) {
                    signal.cancel()
                }
            },
        )
        val error = (result as? BsDiffResult.Failure)?.error
        return if (error is BsDiffError.Cancelled) {
            true to "Cancelled · ${error.message}"
        } else {
            false to "预期 Cancelled，实际：$result"
        }
    }

    private suspend fun checkAndroidUriZeroCopy(): Pair<Boolean, String> {
        val result = fileBridge.verifyUriZeroCopy()
        return result ?: (true to "仅 Android 适用，当前平台自动跳过")
    }

    private suspend fun runCase(
        id: String,
        block: suspend () -> Pair<Boolean, String>,
    ) {
        updateCase(id) { item -> item.copy(status = SafetyUiState.Status.RUNNING) }
        val mark = TimeSource.Monotonic.markNow()
        val (passed, detail) = try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (error: Throwable) {
            false to "意外异常：${error.message ?: error::class.simpleName}"
        }
        val elapsed = mark.elapsedNow().inWholeMilliseconds
        val nextStatus = if (passed) {
            SafetyUiState.Status.PASSED
        } else {
            SafetyUiState.Status.FAILED
        }
        updateCase(id) { item ->
            item.copy(status = nextStatus, actualDetail = detail, elapsedMs = elapsed)
        }
    }

    private fun updateCase(id: String, transform: (SafetyUiState.CaseItem) -> SafetyUiState.CaseItem) {
        _uiState.update { state ->
            state.copy(
                cases = state.cases.map { item ->
                    if (item.id == id) {
                        transform(item)
                    } else {
                        item
                    }
                }
            )
        }
    }
}
