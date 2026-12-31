package com.yzq.bsdiff.sample.inspector.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material3.Icon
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yzq.bsdiff.CompressionCodec
import com.yzq.bsdiff.PatchFormat
import com.yzq.bsdiff.PatchInfo
import com.yzq.bsdiff.sample.common.data.abbreviateMiddle
import com.yzq.bsdiff.sample.common.data.abbreviatePath
import com.yzq.bsdiff.sample.common.data.formatByteSize
import com.yzq.bsdiff.sample.common.theme.ScaleColors
import com.yzq.bsdiff.sample.common.widget.ScaleErrorStrip
import com.yzq.bsdiff.sample.common.widget.ScaleHairline
import com.yzq.bsdiff.sample.common.widget.ScaleOutlineButton
import com.yzq.bsdiff.sample.inspector.widget.MemorySandboxPanel
import com.yzq.bsdiff.sample.inspector.widget.PatchHeaderRulerCanvas

/**
 * 常用辅助能力页：读取补丁头信息（BsDiff.inspect）与纯内存 ByteArray 差分。
 */
@Composable
fun InspectorScreen(
    state: InspectorUiState,
    onIntent: (InspectorIntent) -> Unit,
    isWide: Boolean,
    modifier: Modifier = Modifier,
) {
    if (isWide) {
        DesktopInspectorLayout(state = state, onIntent = onIntent, modifier = modifier)
    } else {
        MobileInspectorLayout(state = state, onIntent = onIntent, modifier = modifier)
    }
}

@Composable
private fun DesktopInspectorLayout(
    state: InspectorUiState,
    onIntent: (InspectorIntent) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 28.dp, vertical = 22.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            PatchInfoPanel(state = state, onIntent = onIntent)
        }

        Box(
            modifier = Modifier
                .width(1.dp)
                .fillMaxHeight()
                .background(ScaleColors.Hairline)
        )

        Column(
            modifier = Modifier
                .weight(1.1f)
                .fillMaxHeight()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 28.dp, vertical = 22.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            MemorySandboxPanel(state = state, onIntent = onIntent, isWide = true)
        }
    }
}

@Composable
private fun MobileInspectorLayout(
    state: InspectorUiState,
    onIntent: (InspectorIntent) -> Unit,
    modifier: Modifier = Modifier,
) {
    var activeSection by remember { mutableIntStateOf(0) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .navigationBarsPadding()
            .imePadding()
            .padding(horizontal = 18.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .background(ScaleColors.Trough)
                .padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            listOf("读补丁头", "内存差分").forEachIndexed { idx, title ->
                val selected = activeSection == idx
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
                        .clickable { activeSection = idx }
                        .padding(vertical = 7.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(text = title, fontSize = 13.5.sp, fontWeight = weight, color = fg)
                }
            }
        }

        if (activeSection == 0) {
            PatchInfoPanel(state = state, onIntent = onIntent)
        } else {
            MemorySandboxPanel(state = state, onIntent = onIntent, isWide = false)
        }
    }
}

@Composable
private fun PatchInfoPanel(
    state: InspectorUiState,
    onIntent: (InspectorIntent) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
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
                    text = "读取补丁头",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = ScaleColors.InkPrimary,
                )
                Text(
                    text = state.inspectedPatchPath?.let { path -> abbreviatePath(path) }
                        ?: "不解压补丁正文，直接读出格式、大小和校验值",
                    fontSize = 12.sp,
                    color = ScaleColors.InkSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            ScaleOutlineButton(
                text = "选文件",
                height = 36.dp,
                onClick = { onIntent(InspectorIntent.PickPatchFile) },
            )
        }

        if (state.inspectError != null) {
            ScaleErrorStrip(message = state.inspectError)
            return
        }

        PatchHeaderRulerCanvas(info = state.inspectedPatchInfo)

        state.inspectedPatchInfo?.let { info ->
            ScaleHairline()
            PatchMetadataTable(info = info, onIntent = onIntent)
        }
    }
}

@Composable
private fun PatchMetadataTable(
    info: PatchInfo,
    onIntent: (InspectorIntent) -> Unit,
) {
    val formatDesc = when (info.format) {
        PatchFormat.XBSDIF20 -> "XBSDIF20（2.0 格式）"
        PatchFormat.BSDIFF40 -> "BSDIFF40（兼容原版）"
    }
    val codecDesc = when (info.codec) {
        CompressionCodec.ZSTD -> "Zstd"
        CompressionCodec.BZIP2 -> "BZip2"
        CompressionCodec.NONE -> "不压缩"
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        MetaRow(label = "格式", value = formatDesc)
        ScaleHairline()
        MetaRow(label = "压缩", value = codecDesc)
        ScaleHairline()
        MetaRow(label = "旧文件", value = info.oldSize?.let(::formatByteSize) ?: "原版格式不记录")
        ScaleHairline()
        MetaRow(label = "目标文件", value = formatByteSize(info.newSize))
        ScaleHairline()
        MetaRow(label = "补丁大小", value = formatByteSize(info.patchSize))
        ScaleHairline()
        MetaRow(
            label = "分段大小",
            value = "控制 ${formatByteSize(info.controlBlockSize)} · 差异 ${formatByteSize(info.diffBlockSize)} · 新增 ${formatByteSize(info.extraBlockSize)}",
            maxLines = 2,
        )
        info.embeddedOldSha256Prefix?.let { prefix ->
            ScaleHairline()
            MetaRow(
                label = "旧包指纹",
                value = prefix,
                mono = true,
                onCopy = { onIntent(InspectorIntent.CopyText("旧包指纹", prefix)) },
            )
        }
        info.embeddedNewSha256?.let { sha ->
            ScaleHairline()
            MetaRow(
                label = "目标校验",
                value = abbreviateMiddle(sha, head = 10, tail = 10),
                mono = true,
                accent = ScaleColors.GreenText,
                onCopy = { onIntent(InspectorIntent.CopyText("目标 SHA-256", sha)) },
            )
        }
    }
}

@Composable
private fun MetaRow(
    label: String,
    value: String,
    mono: Boolean = false,
    accent: Color = ScaleColors.InkPrimary,
    maxLines: Int = 1,
    onCopy: (() -> Unit)? = null,
) {
    val clickMod = if (onCopy != null) {
        Modifier
            .pointerHoverIcon(PointerIcon.Hand)
            .clickable(onClick = onCopy)
    } else {
        Modifier
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(clickMod)
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = label,
            fontSize = 13.sp,
            color = ScaleColors.InkSecondary,
            modifier = Modifier.width(68.dp),
        )
        Text(
            text = value,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            fontFamily = if (mono) {
                FontFamily.Monospace
            } else {
                FontFamily.Default
            },
            color = accent,
            maxLines = maxLines,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (onCopy != null) {
            Icon(
                imageVector = Icons.Rounded.ContentCopy,
                contentDescription = "复制",
                tint = ScaleColors.InkTick,
                modifier = Modifier.size(14.dp),
            )
        }
    }
}
