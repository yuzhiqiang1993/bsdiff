package com.yzq.bsdiff.sample.inspector.ui

import androidx.compose.runtime.Immutable
import com.yzq.bsdiff.PatchInfo
import com.yzq.bsdiff.sample.common.data.DiffProfile

/**
 * 补丁头读取与内存字节差分状态机（Slim MVI：UiState / Intent / Effect）。
 */
@Immutable
data class InspectorUiState(
    val inspectedPatchPath: String? = null,
    val inspectedPatchInfo: PatchInfo? = null,
    val inspectError: String? = null,
    val memoryOldText: String = DEFAULT_OLD_JSON,
    val memoryNewText: String = DEFAULT_NEW_JSON,
    val memoryProfile: DiffProfile = DiffProfile.XBSDIF_ZSTD,
    val memoryResult: MemoryResult? = null,
    val memoryError: String? = null,
) {
    @Immutable
    data class MemoryResult(
        val oldBytesCount: Int,
        val newBytesCount: Int,
        val patchBytesCount: Int,
        val diffMs: Long,
        val patchMs: Long,
        val roundTripMatched: Boolean,
        val newSha256: String,
    )

    companion object {
        const val DEFAULT_OLD_JSON: String = """{
  "env": "prod",
  "apiHost": "api.example.com",
  "timeoutSec": 15,
  "retryCount": 2,
  "enableDarkTheme": false,
  "cdnList": ["cdn1.example.com"]
}"""

        const val DEFAULT_NEW_JSON: String = """{
  "env": "prod",
  "apiHost": "api-v2.example.com",
  "timeoutSec": 10,
  "retryCount": 3,
  "enableDarkTheme": true,
  "cdnList": ["cdn1.example.com", "cdn2.example.com"]
}"""
    }
}

sealed interface InspectorIntent {
    data object PickPatchFile : InspectorIntent
    data class InspectPath(val path: String) : InspectorIntent
    data class UpdateOldText(val text: String) : InspectorIntent
    data class UpdateNewText(val text: String) : InspectorIntent
    data class SelectMemoryProfile(val profile: DiffProfile) : InspectorIntent
    data object RunMemorySandbox : InspectorIntent
    data class CopyText(val label: String, val value: String) : InspectorIntent
}

sealed interface InspectorEffect {
    data class ShowToast(val message: String) : InspectorEffect
}
