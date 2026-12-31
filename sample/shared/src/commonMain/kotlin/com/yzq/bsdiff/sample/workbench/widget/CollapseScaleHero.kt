package com.yzq.bsdiff.sample.workbench.widget

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yzq.bsdiff.sample.common.data.displayLabel
import com.yzq.bsdiff.sample.common.data.formatByteSize
import com.yzq.bsdiff.sample.common.data.formatOneDecimal
import com.yzq.bsdiff.sample.common.theme.ScaleColors
import com.yzq.bsdiff.sample.common.widget.ScaleHairline
import com.yzq.bsdiff.sample.common.widget.ScaleTag
import com.yzq.bsdiff.sample.workbench.ui.WorkbenchUiState

/**
 * 差分结果主区域：文件对照、体积对比条、压缩结果数字、SHA-256 校验条与基础信息。
 */
@Composable
fun CollapseScaleHero(
    state: WorkbenchUiState,
    onCopySha: (String, String) -> Unit,
    modifier: Modifier = Modifier,
    showShaRow: Boolean = true,
    showMobileTelemetry: Boolean = false,
) {
    val stats = state.lastDiff?.stats
    val isExpanded = stats != null && stats.newSize > 0L && stats.patchSize >= stats.newSize
    val targetFraction = resolveTargetFraction(state, isExpanded)
    val animatedBarFraction by animateFloatAsState(
        targetValue = targetFraction,
        animationSpec = spring(dampingRatio = 0.82f, stiffness = 280f),
    )

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        SourceFileCompareSection(
            state = state,
            barFraction = animatedBarFraction,
            isExpanded = isExpanded,
        )

        HeroNumberSection(
            state = state,
            isExpanded = isExpanded,
        )

        WorkbenchPipelineFooter(
            state = state,
            showShaRow = showShaRow,
            onCopySha = onCopySha,
        )

        if (showMobileTelemetry) {
            MobileSummaryStrip(state = state)
        }
    }
}

private fun resolveTargetFraction(state: WorkbenchUiState, isExpanded: Boolean): Float {
    val running = state.running
    val stats = state.lastDiff?.stats
    return when {
        running != null -> (1f - running.normalizedFraction * 0.72f).coerceIn(0.12f, 1f)
        stats == null || stats.newSize <= 0L -> 1f
        isExpanded -> 1f
        else -> (stats.patchSize.toFloat() / stats.newSize.toFloat()).coerceIn(0.01f, 1f)
    }
}

@Composable
private fun SourceFileCompareSection(
    state: WorkbenchUiState,
    barFraction: Float,
    isExpanded: Boolean,
) {
    val oldFile = state.oldFile
    val newFile = state.newFile
    val patchFile = state.patchFile

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (oldFile != null && newFile != null) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                FileHeaderMetaRow(tag = "旧文件", name = oldFile.displayName, sizeBytes = oldFile.sizeBytes)
                FileHeaderMetaRow(tag = "新文件", name = newFile.displayName, sizeBytes = newFile.sizeBytes)
            }
        } else {
            Text(
                text = "正在准备测试样本…",
                fontSize = 13.sp,
                color = ScaleColors.InkSecondary,
            )
        }

        if (patchFile != null && state.lastDiff == null) {
            Text(
                text = "已选补丁：${patchFile.displayName}（${formatByteSize(patchFile.sizeBytes)}）",
                fontSize = 12.sp,
                color = ScaleColors.CobaltOnSoft,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        CollapseRulerCanvas(
            state = state,
            barFraction = barFraction,
            isExpanded = isExpanded,
        )
    }
}

@Composable
private fun FileHeaderMetaRow(
    tag: String,
    name: String,
    sizeBytes: Long,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = tag,
            fontSize = 12.sp,
            color = ScaleColors.InkSecondary,
            modifier = Modifier.width(42.dp),
        )
        Text(
            text = name,
            fontSize = 12.5.sp,
            color = ScaleColors.InkPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = formatByteSize(sizeBytes),
            fontSize = 12.5.sp,
            fontWeight = FontWeight.Medium,
            color = ScaleColors.InkPrimary,
        )
    }
}

@Composable
private fun HeroNumberSection(
    state: WorkbenchUiState,
    isExpanded: Boolean,
) {
    val running = state.running
    val diff = state.lastDiff
    val stats = diff?.stats
    val patch = state.lastPatch

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
    ) {
        val heroFontSize = (maxWidth.value * 0.135f).coerceIn(38f, 52f).sp
        val (mainText, mainColor) = resolveHeroHeadline(state, isExpanded)

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = mainText,
                    fontSize = heroFontSize,
                    lineHeight = heroFontSize,
                    fontWeight = FontWeight.Medium,
                    color = mainColor,
                    maxLines = 1,
                    overflow = TextOverflow.Clip,
                )
                if (stats != null && isExpanded) {
                    ScaleTag(
                        text = "比原文件略大",
                        bg = ScaleColors.AmberFill,
                        fg = ScaleColors.InkPrimary,
                        modifier = Modifier.padding(bottom = 6.dp),
                    )
                }
            }

            HeroSubMetricsRow(state = state, diff = diff, patch = patch, running = running)

            if (stats != null) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SegmentDotLabel("控制", stats.controlBlockSize, ScaleColors.Cobalt)
                    SegmentDotLabel("差异", stats.diffBlockSize, ScaleColors.GreenFill)
                    SegmentDotLabel("新增", stats.extraBlockSize, ScaleColors.AmberFill)
                }
            }
        }
    }
}

private fun resolveHeroHeadline(
    state: WorkbenchUiState,
    isExpanded: Boolean,
): Pair<String, Color> {
    val running = state.running
    val stats = state.lastDiff?.stats
    return when {
        running != null -> "${(running.normalizedFraction * 100f).toInt()}%" to ScaleColors.Cobalt
        stats != null && isExpanded -> {
            val overPct = ((stats.patchSize - stats.newSize).toDouble() / stats.newSize.toDouble()) * 100.0
            "+${formatOneDecimal(overPct)}%" to ScaleColors.InkPrimary
        }
        stats != null -> {
            val savedPct = (stats.trafficSavedRatio * 100.0).coerceAtLeast(0.0)
            "省 ${formatOneDecimal(savedPct)}%" to ScaleColors.GreenText
        }
        else -> {
            val fallback = state.newFile?.let { file -> formatByteSize(file.sizeBytes) } ?: "0 B"
            fallback to ScaleColors.InkPrimary
        }
    }
}

@Composable
private fun HeroSubMetricsRow(
    state: WorkbenchUiState,
    diff: WorkbenchUiState.DiffSummary?,
    patch: WorkbenchUiState.PatchSummary?,
    running: WorkbenchUiState.RunningState?,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        when {
            diff != null -> {
                Text(
                    text = "补丁 ${formatByteSize(diff.stats.patchSize)}",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = ScaleColors.InkPrimary,
                )
                val patchPart = patch?.let { summary -> "，合并 ${summary.elapsedMs} ms" }.orEmpty()
                Text(
                    text = "差分 ${diff.elapsedMs} ms$patchPart",
                    fontSize = 12.5.sp,
                    color = ScaleColors.InkSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            patch != null -> {
                Text(
                    text = "还原 ${formatByteSize(patch.stats.newSize)}",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = ScaleColors.InkPrimary,
                )
                Text(
                    text = "合并耗时 ${patch.elapsedMs} ms",
                    fontSize = 12.5.sp,
                    color = ScaleColors.InkSecondary,
                )
            }
            running != null -> {
                Text(
                    text = "${running.actionTitle}：正在${running.phase.displayLabel()}…",
                    fontSize = 13.sp,
                    color = ScaleColors.CobaltOnSoft,
                )
            }
            else -> {
                Text(
                    text = "点击下方按钮生成差分补丁并验证还原结果",
                    fontSize = 12.5.sp,
                    color = ScaleColors.InkSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun MobileSummaryStrip(state: WorkbenchUiState) {
    val diff = state.lastDiff
    val patch = state.lastPatch
    val formatValue = diff?.let { item -> "${item.stats.format.name} / ${item.stats.codec.name}" }
        ?: "${state.selectedProfile.format.name} / ${state.selectedProfile.codec.name}"
    val memValue = patch?.peakMemoryMb?.let { mb -> "${formatOneDecimal(mb)} MB" } ?: "—"
    val verifyValue = if (state.verifyChecksumOnPatch) {
        "SHA-256 开启"
    } else {
        "已关闭"
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        ScaleHairline()
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            SummaryCell(label = "格式", value = formatValue, modifier = Modifier.weight(1.3f))
            SummaryCell(label = "内存占用", value = memValue, modifier = Modifier.weight(0.8f))
            SummaryCell(label = "校验", value = verifyValue, modifier = Modifier.weight(0.95f))
        }
    }
}

@Composable
private fun SummaryCell(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(text = label, fontSize = 11.sp, color = ScaleColors.InkTick)
        Text(
            text = value,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            color = ScaleColors.InkPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun SegmentDotLabel(
    name: String,
    bytes: Long,
    dotColor: Color,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(dotColor)
        )
        Text(
            text = "$name ${formatByteSize(bytes)}",
            fontSize = 12.sp,
            color = ScaleColors.InkSecondary,
        )
    }
}
