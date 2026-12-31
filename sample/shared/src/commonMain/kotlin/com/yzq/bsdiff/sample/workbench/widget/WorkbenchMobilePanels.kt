package com.yzq.bsdiff.sample.workbench.widget

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yzq.bsdiff.sample.common.data.DiffProfile
import com.yzq.bsdiff.sample.common.data.SamplePreset
import com.yzq.bsdiff.sample.common.theme.ScaleColors
import com.yzq.bsdiff.sample.common.widget.ScaleHairline
import com.yzq.bsdiff.sample.common.widget.ScaleOutlineButton
import com.yzq.bsdiff.sample.workbench.ui.WorkbenchIntent
import com.yzq.bsdiff.sample.workbench.ui.WorkbenchUiState

/**
 * 移动端底部单屏配置行、操作栏与参数抽屉。
 */
@Composable
internal fun MobileSampleRow(
    state: WorkbenchUiState,
    busy: Boolean,
    onSelectPreset: (SamplePreset) -> Unit,
    onOpenFiles: () -> Unit,
) {
    val fileLabel = if (state.isCustomFiles) {
        "已选文件"
    } else {
        "选本机文件"
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(50.dp)
            .padding(horizontal = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = "样本",
            fontSize = 13.sp,
            color = ScaleColors.InkSecondary,
            modifier = Modifier.width(42.dp),
        )
        Row(
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SamplePreset.entries.forEach { preset ->
                val selected = !state.isCustomFiles && state.selectedPreset == preset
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
                    FontWeight.Normal
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(bg)
                        .clickable(enabled = !busy) { onSelectPreset(preset) }
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                ) {
                    Text(
                        text = preset.shortToken,
                        fontSize = 13.sp,
                        fontWeight = weight,
                        color = fg,
                    )
                }
            }
        }
        TextButton(
            onClick = onOpenFiles,
            enabled = !busy,
            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
        ) {
            Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(15.dp))
            Spacer(Modifier.width(4.dp))
            Text(text = fileLabel, fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
        }
    }
}

@Composable
internal fun MobileSchemeRow(
    state: WorkbenchUiState,
    busy: Boolean,
    onOpenSheet: () -> Unit,
) {
    val verifyText = if (state.verifyChecksumOnPatch) {
        "开启校验"
    } else {
        "不校验"
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(50.dp)
            .clickable(enabled = !busy, onClick = onOpenSheet)
            .padding(horizontal = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = "格式",
            fontSize = 13.sp,
            color = ScaleColors.InkSecondary,
            modifier = Modifier.width(42.dp),
        )
        Text(
            text = "${state.selectedProfile.label}（$verifyText）",
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            color = ScaleColors.InkPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Icon(
            imageVector = Icons.Rounded.ChevronRight,
            contentDescription = "选择格式",
            tint = ScaleColors.InkTick,
            modifier = Modifier.size(18.dp),
        )
    }
}

@Composable
internal fun MobileBottomActionDock(
    state: WorkbenchUiState,
    onIntent: (WorkbenchIntent) -> Unit,
) {
    var showStepMenu by remember { mutableStateOf(false) }
    val busy = state.running != null
    val mergeLabel = if (state.patchFile != null) {
        "只合并当前补丁"
    } else {
        "选择补丁并合并"
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(ScaleColors.Surface)
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ScalePrimaryActionButton(
            idleText = "生成补丁并合并",
            running = state.running,
            enabled = state.oldFile != null && state.newFile != null,
            onRun = { onIntent(WorkbenchIntent.RunFullPipeline) },
            onCancel = { onIntent(WorkbenchIntent.CancelOperation) },
            height = 46.dp,
            modifier = Modifier.weight(1f),
        )

        Box {
            ScaleOutlineButton(
                text = "更多 ▾",
                enabled = !busy,
                height = 46.dp,
                onClick = { showStepMenu = true },
            )
            DropdownMenu(
                expanded = showStepMenu,
                onDismissRequest = { showStepMenu = false },
                containerColor = ScaleColors.Surface,
            ) {
                DropdownMenuItem(
                    text = { Text("只生成补丁", fontSize = 13.5.sp) },
                    enabled = state.oldFile != null && state.newFile != null,
                    onClick = {
                        showStepMenu = false
                        onIntent(WorkbenchIntent.RunDiffOnly)
                    },
                )
                DropdownMenuItem(
                    text = { Text(mergeLabel, fontSize = 13.5.sp) },
                    enabled = state.oldFile != null,
                    onClick = {
                        showStepMenu = false
                        if (state.patchFile != null) {
                            onIntent(WorkbenchIntent.RunPatchOnly)
                        } else {
                            onIntent(WorkbenchIntent.PickPatchFile)
                        }
                    },
                )
                DropdownMenuItem(
                    text = { Text("查看当前补丁头", fontSize = 13.5.sp) },
                    enabled = state.patchFile != null,
                    onClick = {
                        showStepMenu = false
                        onIntent(WorkbenchIntent.OpenCurrentPatchInInspector)
                    },
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ProfileBottomSheet(
    state: WorkbenchUiState,
    onIntent: (WorkbenchIntent) -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = ScaleColors.Surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = "补丁格式与压缩",
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                color = ScaleColors.InkPrimary,
                modifier = Modifier.padding(bottom = 8.dp),
            )
            DiffProfile.entries.forEachIndexed { idx, profile ->
                if (idx > 0) {
                    ScaleHairline()
                }
                val selected = state.selectedProfile == profile
                val titleColor = if (selected) {
                    ScaleColors.Cobalt
                } else {
                    ScaleColors.InkPrimary
                }
                val titleWeight = if (selected) {
                    FontWeight.SemiBold
                } else {
                    FontWeight.Medium
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            onIntent(WorkbenchIntent.SelectProfile(profile))
                            onDismiss()
                        }
                        .padding(vertical = 13.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = profile.label,
                            fontSize = 14.5.sp,
                            fontWeight = titleWeight,
                            color = titleColor,
                        )
                        Text(text = profile.badge, fontSize = 12.sp, color = ScaleColors.InkSecondary)
                    }
                    if (selected) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = null,
                            tint = ScaleColors.Cobalt,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }

            ScaleHairline(modifier = Modifier.padding(vertical = 6.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("合并后校验 SHA-256", fontSize = 14.5.sp, fontWeight = FontWeight.Medium)
                    Text("先写临时文件，校验一致再替换目标文件", fontSize = 12.sp, color = ScaleColors.InkSecondary)
                }
                Switch(
                    checked = state.verifyChecksumOnPatch,
                    onCheckedChange = { enabled ->
                        onIntent(WorkbenchIntent.ToggleVerifyChecksum(enabled))
                    },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.White,
                        checkedTrackColor = ScaleColors.Cobalt,
                    ),
                )
            }
            Spacer(Modifier.height(10.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FilesBottomSheet(
    state: WorkbenchUiState,
    onIntent: (WorkbenchIntent) -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = ScaleColors.Surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = "选择本机文件",
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                color = ScaleColors.InkPrimary,
                modifier = Modifier.padding(bottom = 8.dp),
            )
            WorkbenchFilePickerLine(tag = "旧文件", file = state.oldFile, onPick = {
                onDismiss()
                onIntent(WorkbenchIntent.PickOldFile)
            })
            ScaleHairline()
            WorkbenchFilePickerLine(tag = "新文件", file = state.newFile, onPick = {
                onDismiss()
                onIntent(WorkbenchIntent.PickNewFile)
            })
            ScaleHairline()
            WorkbenchFilePickerLine(
                tag = "补丁",
                file = state.patchFile,
                placeholder = "未选择补丁文件",
                onPick = {
                    onDismiss()
                    onIntent(WorkbenchIntent.PickPatchFile)
                },
            )
            Spacer(Modifier.height(12.dp))
        }
    }
}
