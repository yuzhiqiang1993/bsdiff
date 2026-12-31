package com.yzq.bsdiff.sample.inspector.widget

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yzq.bsdiff.sample.common.data.DiffProfile
import com.yzq.bsdiff.sample.common.theme.ScaleColors
import com.yzq.bsdiff.sample.common.widget.ScaleErrorStrip
import com.yzq.bsdiff.sample.inspector.ui.InspectorIntent
import com.yzq.bsdiff.sample.inspector.ui.InspectorUiState

/**
 * 内存 ByteArray 差分与还原演示面板（不读写磁盘）。
 */
@Composable
internal fun MemorySandboxPanel(
    state: InspectorUiState,
    onIntent: (InspectorIntent) -> Unit,
    isWide: Boolean,
    modifier: Modifier = Modifier,
) {
    var mobileEditorSlot by remember { mutableIntStateOf(0) }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 10.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = "内存字节差分",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = ScaleColors.InkPrimary,
                )
                Text(
                    text = "直接用 ByteArray 差分并还原，不写文件",
                    fontSize = 12.sp,
                    color = ScaleColors.InkSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Button(
                onClick = { onIntent(InspectorIntent.RunMemorySandbox) },
                shape = RoundedCornerShape(8.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = ScaleColors.Cobalt,
                    contentColor = Color.White,
                ),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 0.dp),
                modifier = Modifier
                    .height(36.dp)
                    .pointerHoverIcon(PointerIcon.Hand),
            ) {
                Text("运行", fontSize = 13.5.sp, fontWeight = FontWeight.Medium)
            }
        }

        MemoryProfileBar(
            selectedProfile = state.memoryProfile,
            onSelect = { profile -> onIntent(InspectorIntent.SelectMemoryProfile(profile)) },
        )

        if (isWide) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                MonoCodeBox(
                    label = "旧内容",
                    value = state.memoryOldText,
                    onValueChange = { text -> onIntent(InspectorIntent.UpdateOldText(text)) },
                    boxHeight = 152.dp,
                    modifier = Modifier.fillMaxWidth(),
                )
                MonoCodeBox(
                    label = "新内容",
                    value = state.memoryNewText,
                    onValueChange = { text -> onIntent(InspectorIntent.UpdateNewText(text)) },
                    boxHeight = 152.dp,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        } else {
            MobileMemoryEditor(
                selectedSlot = mobileEditorSlot,
                onSelectSlot = { slot -> mobileEditorSlot = slot },
                oldText = state.memoryOldText,
                newText = state.memoryNewText,
                onIntent = onIntent,
            )
        }

        state.memoryError?.let { errorMsg ->
            ScaleErrorStrip(message = errorMsg)
        }

        state.memoryResult?.let { result ->
            MemoryResultBar(result = result, isWide = isWide, onIntent = onIntent)
        }
    }
}

@Composable
private fun MemoryProfileBar(
    selectedProfile: DiffProfile,
    onSelect: (DiffProfile) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(ScaleColors.Trough)
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        DiffProfile.entries.forEach { profile ->
            val selected = selectedProfile == profile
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
                    .clickable { onSelect(profile) }
                    .padding(vertical = 6.dp, horizontal = 4.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = profile.compactLabel,
                    fontSize = 12.sp,
                    fontWeight = weight,
                    color = fg,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun MobileMemoryEditor(
    selectedSlot: Int,
    onSelectSlot: (Int) -> Unit,
    oldText: String,
    newText: String,
    onIntent: (InspectorIntent) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        listOf("旧内容", "新内容").forEachIndexed { idx, label ->
            val active = selectedSlot == idx
            val textColor = if (active) {
                ScaleColors.Cobalt
            } else {
                ScaleColors.InkSecondary
            }
            val textWeight = if (active) {
                FontWeight.SemiBold
            } else {
                FontWeight.Normal
            }
            Column(
                modifier = Modifier
                    .clickable { onSelectSlot(idx) }
                    .padding(vertical = 2.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(text = label, fontSize = 13.sp, fontWeight = textWeight, color = textColor)
                if (active) {
                    Box(
                        modifier = Modifier
                            .height(2.dp)
                            .fillMaxWidth(0.24f)
                            .background(ScaleColors.Cobalt)
                    )
                }
            }
        }
    }

    if (selectedSlot == 0) {
        MonoCodeBox(
            label = null,
            value = oldText,
            onValueChange = { text -> onIntent(InspectorIntent.UpdateOldText(text)) },
            modifier = Modifier.fillMaxWidth(),
        )
    } else {
        MonoCodeBox(
            label = null,
            value = newText,
            onValueChange = { text -> onIntent(InspectorIntent.UpdateNewText(text)) },
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun MemoryResultBar(
    result: InspectorUiState.MemoryResult,
    isWide: Boolean,
    onIntent: (InspectorIntent) -> Unit,
) {
    val bgColor = if (result.roundTripMatched) {
        ScaleColors.GreenSoft
    } else {
        ScaleColors.RedSoft
    }
    val statusColor = if (result.roundTripMatched) {
        ScaleColors.GreenText
    } else {
        ScaleColors.Red
    }
    val statusText = if (result.roundTripMatched) {
        "还原一致"
    } else {
        "还原不一致"
    }
    val containerMod = Modifier
        .fillMaxWidth()
        .clip(RoundedCornerShape(8.dp))
        .background(bgColor)
        .pointerHoverIcon(PointerIcon.Hand)
        .clickable { onIntent(InspectorIntent.CopyText("SHA-256", result.newSha256)) }
        .padding(horizontal = 12.dp, vertical = 10.dp)

    if (isWide) {
        Row(
            modifier = containerMod,
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "${result.oldBytesCount} B → ${result.newBytesCount} B，补丁 ${result.patchBytesCount} B（差分 ${result.diffMs} ms，合并 ${result.patchMs} ms）",
                fontSize = 12.sp,
                color = ScaleColors.InkPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = statusText,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = statusColor,
            )
        }
    } else {
        Column(
            modifier = containerMod,
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "${result.oldBytesCount} B → ${result.newBytesCount} B，补丁 ${result.patchBytesCount} B",
                    fontSize = 12.5.sp,
                    color = ScaleColors.InkPrimary,
                    maxLines = 1,
                )
                Text(
                    text = statusText,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = statusColor,
                )
            }
            Text(
                text = "差分 ${result.diffMs} ms，合并 ${result.patchMs} ms",
                fontSize = 12.sp,
                color = ScaleColors.InkSecondary,
            )
        }
    }
}

@Composable
private fun MonoCodeBox(
    label: String?,
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    boxHeight: Dp = 172.dp,
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(5.dp)) {
        if (label != null) {
            Text(
                text = label,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                color = ScaleColors.InkSecondary,
            )
        }
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            minLines = 7,
            maxLines = 8,
            textStyle = TextStyle(
                fontFamily = FontFamily.Monospace,
                fontSize = 12.sp,
                lineHeight = 16.5.sp,
                color = ScaleColors.InkPrimary,
            ),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = ScaleColors.Cobalt,
                unfocusedBorderColor = ScaleColors.Hairline,
                focusedContainerColor = ScaleColors.Surface,
                unfocusedContainerColor = ScaleColors.Surface,
            ),
            shape = RoundedCornerShape(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(boxHeight),
        )
    }
}
