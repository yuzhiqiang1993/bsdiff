package com.yzq.bsdiff.sample.workbench.widget

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yzq.bsdiff.sample.common.data.DiffProfile
import com.yzq.bsdiff.sample.common.data.SamplePreset
import com.yzq.bsdiff.sample.common.data.formatByteSize
import com.yzq.bsdiff.sample.common.data.formatOneDecimal
import com.yzq.bsdiff.sample.common.theme.ScaleColors
import com.yzq.bsdiff.sample.common.widget.ScaleErrorStrip
import com.yzq.bsdiff.sample.common.widget.ScaleHairline
import com.yzq.bsdiff.sample.common.widget.ScaleOutlineButton
import com.yzq.bsdiff.sample.workbench.ui.WorkbenchIntent
import com.yzq.bsdiff.sample.workbench.ui.WorkbenchUiState

/**
 * 桌面端差分详情表与右侧控制栏。
 */
@Composable
internal fun DesktopDetailsTable(
    state: WorkbenchUiState,
    onIntent: (WorkbenchIntent) -> Unit,
) {
    val diff = state.lastDiff
    val patch = state.lastPatch
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = "详细信息",
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = ScaleColors.InkSecondary,
        )

        if (diff == null && patch == null) {
            Text(
                text = "运行后会在这里列出分段大小、内存占用和完整 SHA-256。",
                fontSize = 13.sp,
                color = ScaleColors.InkTick,
            )
            return
        }

        Column {
            if (diff != null) {
                DetailRow("格式与压缩", "${diff.stats.format.name} / ${diff.stats.codec.name}")
                ScaleHairline()
                DetailRow(
                    "三段大小",
                    "控制 ${formatByteSize(diff.stats.controlBlockSize)} · 差异 ${formatByteSize(diff.stats.diffBlockSize)} · 新增 ${formatByteSize(diff.stats.extraBlockSize)}",
                )
                ScaleHairline()
                DetailRow(
                    label = "补丁 SHA-256",
                    value = diff.stats.patchSha256,
                    mono = true,
                    clickableCopy = { onIntent(WorkbenchIntent.CopyText("补丁 SHA-256", diff.stats.patchSha256)) },
                )
                ScaleHairline()
            }
            if (patch != null) {
                val memStr = patch.peakMemoryMb?.let { mb -> "${formatOneDecimal(mb)} MB" } ?: "—"
                val shaColor = if (patch.stats.checksumVerified) {
                    ScaleColors.GreenText
                } else {
                    ScaleColors.InkPrimary
                }
                DetailRow(
                    "还原文件",
                    "${patch.outputPath.substringAfterLast('/')}（${formatByteSize(patch.stats.newSize)}），内存 $memStr",
                )
                ScaleHairline()
                DetailRow(
                    label = "还原 SHA-256",
                    value = patch.stats.newSha256,
                    mono = true,
                    accent = shaColor,
                    clickableCopy = { onIntent(WorkbenchIntent.CopyText("还原 SHA-256", patch.stats.newSha256)) },
                )
            }
        }
    }
}

@Composable
internal fun DesktopControlRail(
    state: WorkbenchUiState,
    onIntent: (WorkbenchIntent) -> Unit,
    width: Dp,
) {
    val busy = state.running != null
    Column(
        modifier = Modifier
            .width(width)
            .fillMaxHeight()
            .background(ScaleColors.Surface),
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 18.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            DesktopSampleSection(state = state, busy = busy, onIntent = onIntent)
            ScaleHairline()
            DesktopProfileSection(state = state, busy = busy, onIntent = onIntent)
            ScaleHairline()
            DesktopVerifyRow(state = state, busy = busy, onIntent = onIntent)
            state.lastError?.let { errorMsg ->
                ScaleErrorStrip(message = errorMsg)
            }
        }

        ScaleHairline()
        DesktopRunFooter(state = state, busy = busy, onIntent = onIntent)
    }
}

@Composable
private fun DetailRow(
    label: String,
    value: String,
    mono: Boolean = false,
    accent: Color = ScaleColors.InkPrimary,
    clickableCopy: (() -> Unit)? = null,
) {
    val clickMod = if (clickableCopy != null) {
        Modifier
            .pointerHoverIcon(PointerIcon.Hand)
            .clickable(onClick = clickableCopy)
    } else {
        Modifier
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(clickMod)
            .padding(vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            fontSize = 12.5.sp,
            color = ScaleColors.InkSecondary,
            modifier = Modifier.width(104.dp),
        )
        Text(
            text = value,
            fontSize = 12.5.sp,
            fontFamily = if (mono) {
                FontFamily.Monospace
            } else {
                FontFamily.Default
            },
            color = accent,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun DesktopSampleSection(
    state: WorkbenchUiState,
    busy: Boolean,
    onIntent: (WorkbenchIntent) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("测试样本", fontSize = 12.5.sp, fontWeight = FontWeight.Medium, color = ScaleColors.InkSecondary)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .background(ScaleColors.Trough)
                .padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            SamplePreset.entries.forEach { preset ->
                val selected = !state.isCustomFiles && state.selectedPreset == preset
                val bg = if (selected) {
                    ScaleColors.Surface
                } else {
                    Color.Transparent
                }
                val fg = if (selected) {
                    ScaleColors.Cobalt
                } else {
                    ScaleColors.InkSecondary
                }
                val weight = if (selected) {
                    FontWeight.SemiBold
                } else {
                    FontWeight.Normal
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(6.dp))
                        .background(bg)
                        .pointerHoverIcon(PointerIcon.Hand)
                        .clickable(enabled = !busy) { onIntent(WorkbenchIntent.SelectPreset(preset)) }
                        .padding(vertical = 7.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = preset.shortToken,
                        fontSize = 12.5.sp,
                        fontWeight = weight,
                        color = fg,
                    )
                }
            }
        }
        Column {
            WorkbenchFilePickerLine("旧文件", state.oldFile, enabled = !busy, compact = true, onPick = {
                onIntent(WorkbenchIntent.PickOldFile)
            })
            ScaleHairline()
            WorkbenchFilePickerLine("新文件", state.newFile, enabled = !busy, compact = true, onPick = {
                onIntent(WorkbenchIntent.PickNewFile)
            })
            ScaleHairline()
            WorkbenchFilePickerLine(
                tag = "补丁",
                file = state.patchFile,
                enabled = !busy,
                compact = true,
                placeholder = "自动生成或选择",
                onPick = { onIntent(WorkbenchIntent.PickPatchFile) },
            )
        }
    }
}

@Composable
private fun DesktopProfileSection(
    state: WorkbenchUiState,
    busy: Boolean,
    onIntent: (WorkbenchIntent) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = "格式与压缩",
            fontSize = 12.5.sp,
            fontWeight = FontWeight.Medium,
            color = ScaleColors.InkSecondary,
            modifier = Modifier.padding(bottom = 4.dp),
        )
        DiffProfile.entries.forEach { profile ->
            val selected = state.selectedProfile == profile
            val bg = if (selected) {
                ScaleColors.CobaltSoft
            } else {
                Color.Transparent
            }
            val fg = if (selected) {
                ScaleColors.CobaltOnSoft
            } else {
                ScaleColors.InkPrimary
            }
            val weight = if (selected) {
                FontWeight.SemiBold
            } else {
                FontWeight.Medium
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(bg)
                    .pointerHoverIcon(PointerIcon.Hand)
                    .clickable(enabled = !busy) { onIntent(WorkbenchIntent.SelectProfile(profile)) }
                    .padding(horizontal = 10.dp, vertical = 9.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                    Text(
                        text = profile.label,
                        fontSize = 13.sp,
                        fontWeight = weight,
                        color = fg,
                    )
                    Text(text = profile.badge, fontSize = 11.5.sp, color = ScaleColors.InkSecondary)
                }
                if (selected) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = null,
                        tint = ScaleColors.Cobalt,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun DesktopVerifyRow(
    state: WorkbenchUiState,
    busy: Boolean,
    onIntent: (WorkbenchIntent) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text("合并后校验 SHA-256", fontSize = 13.sp, fontWeight = FontWeight.Medium)
            Text("先写临时文件，一致再替换", fontSize = 11.5.sp, color = ScaleColors.InkSecondary)
        }
        Switch(
            checked = state.verifyChecksumOnPatch,
            onCheckedChange = { enabled -> onIntent(WorkbenchIntent.ToggleVerifyChecksum(enabled)) },
            enabled = !busy,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = ScaleColors.Cobalt,
            ),
        )
    }
}

@Composable
private fun DesktopRunFooter(
    state: WorkbenchUiState,
    busy: Boolean,
    onIntent: (WorkbenchIntent) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        ScalePrimaryActionButton(
            idleText = "生成补丁并合并",
            running = state.running,
            enabled = state.oldFile != null && state.newFile != null,
            onRun = { onIntent(WorkbenchIntent.RunFullPipeline) },
            onCancel = { onIntent(WorkbenchIntent.CancelOperation) },
            height = 44.dp,
            modifier = Modifier.fillMaxWidth(),
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ScaleOutlineButton(
                text = "只生成补丁",
                enabled = !busy && state.oldFile != null && state.newFile != null,
                height = 36.dp,
                onClick = { onIntent(WorkbenchIntent.RunDiffOnly) },
                modifier = Modifier.weight(1f),
            )
            ScaleOutlineButton(
                text = "只合并补丁",
                enabled = !busy && state.oldFile != null && state.patchFile != null,
                height = 36.dp,
                onClick = { onIntent(WorkbenchIntent.RunPatchOnly) },
                modifier = Modifier.weight(1f),
            )
        }
    }
}
