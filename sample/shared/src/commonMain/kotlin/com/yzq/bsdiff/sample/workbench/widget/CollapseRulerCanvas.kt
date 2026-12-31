package com.yzq.bsdiff.sample.workbench.widget

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.unit.dp
import com.yzq.bsdiff.DiffStats
import com.yzq.bsdiff.sample.common.theme.ScaleColors
import com.yzq.bsdiff.sample.workbench.ui.WorkbenchUiState

/**
 * 体积对比横条：简洁表达原文件与补丁的体积占比，不加纯装饰性的假刻度线。
 */
@Composable
internal fun CollapseRulerCanvas(
    state: WorkbenchUiState,
    barFraction: Float,
    isExpanded: Boolean,
    modifier: Modifier = Modifier,
) {
    val stats = state.lastDiff?.stats
    val hasResult = stats != null
    val isRunning = state.running != null

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(20.dp),
    ) {
        val widthPx = size.width
        val barH = size.height
        val cornerPx = 6.dp.toPx()
        val barPath = Path().apply {
            addRoundRect(
                RoundRect(
                    left = 0f,
                    top = 0f,
                    right = widthPx,
                    bottom = barH,
                    cornerRadius = CornerRadius(cornerPx, cornerPx),
                )
            )
        }

        clipPath(barPath) {
            drawRect(ScaleColors.Trough, Offset.Zero, Size(widthPx, barH))

            if (!hasResult && !isRunning) {
                drawRect(ScaleColors.Hairline, Offset.Zero, Size(widthPx, barH))
                return@clipPath
            }

            if (isExpanded && stats != null) {
                drawExpandedBar(stats = stats, widthPx = widthPx, barH = barH)
                return@clipPath
            }

            val minSolidPx = 22.dp.toPx().coerceAtMost(widthPx * 0.3f)
            val solidW = (widthPx * barFraction).coerceIn(minSolidPx, widthPx)

            if (stats == null) {
                drawRect(ScaleColors.Cobalt, Offset.Zero, Size(solidW, barH))
                return@clipPath
            }

            drawThreeBlockSegments(stats = stats, solidW = solidW, barH = barH)
        }

        if (isExpanded && stats != null) {
            val anchorX = widthPx * EXPANDED_BASELINE_RATIO
            drawLine(
                color = ScaleColors.InkPrimary,
                start = Offset(anchorX, -2.dp.toPx()),
                end = Offset(anchorX, barH + 2.dp.toPx()),
                strokeWidth = 1.5.dp.toPx(),
            )
        }
    }
}

private fun DrawScope.drawExpandedBar(
    stats: DiffStats,
    widthPx: Float,
    barH: Float,
) {
    val baseW = widthPx * EXPANDED_BASELINE_RATIO
    drawThreeBlockSegments(stats = stats, solidW = baseW, barH = barH)

    val maxOverflowW = widthPx - baseW
    val overRatio = ((stats.patchSize - stats.newSize).toFloat() / stats.newSize.coerceAtLeast(1L).toFloat())
        .coerceIn(0f, 1f)
    val overflowW = (maxOverflowW * (overRatio / 0.25f).coerceIn(0f, 1f))
        .coerceAtLeast(4.dp.toPx())
        .coerceAtMost(maxOverflowW)
    drawRect(
        color = ScaleColors.AmberFill,
        topLeft = Offset(baseW, 0f),
        size = Size(overflowW, barH),
    )
}

private fun DrawScope.drawThreeBlockSegments(
    stats: DiffStats,
    solidW: Float,
    barH: Float,
) {
    val ctrlLen = stats.controlBlockSize
    val diffLen = stats.diffBlockSize
    val extraLen = stats.extraBlockSize
    val segTotal = (ctrlLen + diffLen + extraLen).coerceAtLeast(1L).toFloat()
    val minSeg = (solidW * 0.1f).coerceAtMost(5.dp.toPx())
    val rawCtrl = computeSegmentWidth(ctrlLen, segTotal, solidW, minSeg)
    val rawDiff = computeSegmentWidth(diffLen, segTotal, solidW, minSeg)
    val rawExtra = computeSegmentWidth(extraLen, segTotal, solidW, minSeg)
    val sum = (rawCtrl + rawDiff + rawExtra).coerceAtLeast(1f)
    val cw = solidW * (rawCtrl / sum)
    val dw = solidW * (rawDiff / sum)
    val ew = solidW - cw - dw

    var cursor = 0f
    if (cw > 0f) {
        drawRect(ScaleColors.Cobalt, Offset(cursor, 0f), Size(cw, barH))
        cursor += cw
    }
    if (dw > 0f) {
        drawRect(ScaleColors.GreenFill, Offset(cursor, 0f), Size(dw, barH))
        cursor += dw
    }
    if (ew > 0f) {
        drawRect(ScaleColors.AmberFill, Offset(cursor, 0f), Size(ew, barH))
    }
}

private fun computeSegmentWidth(length: Long, total: Float, solidWidth: Float, minWidth: Float): Float {
    if (length <= 0L) {
        return 0f
    }
    return (solidWidth * (length / total)).coerceAtLeast(minWidth)
}

private const val EXPANDED_BASELINE_RATIO = 0.92f
