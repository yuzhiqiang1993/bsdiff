package com.yzq.bsdiff.sample.benchmark.widget

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yzq.bsdiff.CompressionCodec
import com.yzq.bsdiff.sample.benchmark.ui.BenchmarkUiState
import com.yzq.bsdiff.sample.common.data.formatByteSize
import com.yzq.bsdiff.sample.common.data.formatOneDecimal
import com.yzq.bsdiff.sample.common.theme.ScaleColors
import com.yzq.bsdiff.sample.common.widget.ScaleHairline
import com.yzq.bsdiff.sample.common.widget.ScaleTag

/**
 * 算法横向对比列表：每种算法一行体积对比条和实测耗时，去掉纯装饰刻度线。
 */
@Composable
fun BenchmarkScaleMatrix(
    rows: List<BenchmarkUiState.RowItem>,
    summary: BenchmarkUiState.MatrixSummary,
    isWide: Boolean,
    modifier: Modifier = Modifier,
) {
    val targetBytes = rows.firstOrNull()?.newSize ?: 0L
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            text = "新文件大小 ${formatByteSize(targetBytes)}，横条长度按补丁实际占比绘制",
            fontSize = 12.sp,
            color = ScaleColors.InkTick,
            modifier = Modifier.padding(bottom = 8.dp),
        )
        ScaleHairline()

        rows.forEachIndexed { idx, row ->
            if (idx > 0) {
                ScaleHairline()
            }
            BenchmarkScaleRow(row = row, summary = summary, isWide = isWide)
        }
    }
}

@Composable
private fun BenchmarkScaleRow(
    row: BenchmarkUiState.RowItem,
    summary: BenchmarkUiState.MatrixSummary,
    isWide: Boolean,
) {
    val isSmallest = row.codec != CompressionCodec.NONE &&
        summary.hasCompressedSizeWinner &&
        row.patchSize == summary.minCompressedSize
    val isFastestDiff = summary.hasDiffWinner && row.diffMs == summary.minDiffMs
    val isFastestPatch = summary.hasPatchWinner && row.patchMs == summary.minPatchMs

    val ratioText = if (row.isExpanded) {
        "多 ${formatOneDecimal(row.patchRatioPercent - 100.0)}%"
    } else {
        "省 ${formatOneDecimal(row.savedPercent)}%"
    }
    val ratioColor = if (row.isExpanded) {
        ScaleColors.InkSecondary
    } else {
        ScaleColors.GreenText
    }
    val sizeColor = if (isSmallest) {
        ScaleColors.GreenText
    } else {
        ScaleColors.InkPrimary
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f),
            ) {
                Text(
                    text = row.label,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Medium,
                    color = ScaleColors.InkPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (isSmallest) {
                    ScaleTag("最小", ScaleColors.GreenSoft, ScaleColors.GreenText)
                }
                if (row.isExpanded) {
                    ScaleTag("未压缩", ScaleColors.AmberFill, ScaleColors.InkPrimary)
                }
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = formatByteSize(row.patchSize),
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = sizeColor,
                )
                Text(
                    text = ratioText,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    color = ratioColor,
                )
            }
        }

        TrueRatioScaleBar(row = row, isSmallest = isSmallest)

        BenchmarkTelemetryFooter(
            row = row,
            isFastestDiff = isFastestDiff,
            isFastestPatch = isFastestPatch,
            isWide = isWide,
        )
    }
}

@Composable
private fun TrueRatioScaleBar(
    row: BenchmarkUiState.RowItem,
    isSmallest: Boolean,
) {
    val barColor = when {
        row.isExpanded -> ScaleColors.InkTick.copy(alpha = 0.55f)
        isSmallest -> ScaleColors.GreenFill
        else -> ScaleColors.Cobalt
    }
    val baselineRatio = 0.94f

    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(10.dp),
    ) {
        val w = size.width
        val h = size.height
        val corner = 4.dp.toPx()
        val barPath = Path().apply {
            addRoundRect(
                RoundRect(
                    left = 0f,
                    top = 0f,
                    right = w,
                    bottom = h,
                    cornerRadius = CornerRadius(corner, corner),
                )
            )
        }

        clipPath(barPath) {
            drawRect(ScaleColors.Trough, Offset.Zero, Size(w, h))

            val baseW = w * baselineRatio
            if (row.isExpanded) {
                drawRect(barColor, Offset.Zero, Size(baseW, h))
                val maxOverW = w - baseW
                val overRatio = ((row.patchSize - row.newSize).toFloat() / row.newSize.coerceAtLeast(1L).toFloat())
                    .coerceIn(0f, 1f)
                val overW = (maxOverW * (overRatio / 0.25f).coerceIn(0f, 1f))
                    .coerceAtLeast(4.dp.toPx())
                    .coerceAtMost(maxOverW)
                drawRect(ScaleColors.AmberFill, Offset(baseW, 0f), Size(overW, h))
            } else {
                val rawFrac = (row.patchSize.toFloat() / row.newSize.coerceAtLeast(1L).toFloat())
                    .coerceIn(0.01f, 1f)
                val solidW = (baseW * rawFrac).coerceAtLeast(12.dp.toPx()).coerceAtMost(baseW)
                drawRect(barColor, Offset.Zero, Size(solidW, h))
            }
        }
    }
}

@Composable
private fun BenchmarkTelemetryFooter(
    row: BenchmarkUiState.RowItem,
    isFastestDiff: Boolean,
    isFastestPatch: Boolean,
    isWide: Boolean,
) {
    val diffColor = if (isFastestDiff) {
        ScaleColors.Cobalt
    } else {
        ScaleColors.InkSecondary
    }
    val patchColor = if (isFastestPatch) {
        ScaleColors.Cobalt
    } else {
        ScaleColors.InkSecondary
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Text(
                    text = "差分 ${row.diffMs} ms",
                    fontSize = 12.sp,
                    fontWeight = if (isFastestDiff) {
                        FontWeight.Medium
                    } else {
                        FontWeight.Normal
                    },
                    color = diffColor,
                )
                if (isFastestDiff) {
                    ScaleTag("最快", ScaleColors.CobaltSoft, ScaleColors.CobaltOnSoft)
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Text(
                    text = "合并 ${row.patchMs} ms",
                    fontSize = 12.sp,
                    fontWeight = if (isFastestPatch) {
                        FontWeight.Medium
                    } else {
                        FontWeight.Normal
                    },
                    color = patchColor,
                )
                if (isFastestPatch) {
                    ScaleTag("最快", ScaleColors.CobaltSoft, ScaleColors.CobaltOnSoft)
                }
            }
        }

        if (isWide) {
            Text(
                text = "控制 ${formatByteSize(row.ctrlLen)} · 差异 ${formatByteSize(row.diffLen)} · 新增 ${formatByteSize(row.extraLen)}",
                fontSize = 11.5.sp,
                color = ScaleColors.InkTick,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
