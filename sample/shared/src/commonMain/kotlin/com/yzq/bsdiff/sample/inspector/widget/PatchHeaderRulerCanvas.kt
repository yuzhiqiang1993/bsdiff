package com.yzq.bsdiff.sample.inspector.widget

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yzq.bsdiff.PatchFormat
import com.yzq.bsdiff.PatchInfo
import com.yzq.bsdiff.sample.common.theme.ScaleColors

/**
 * 补丁头字节分布条：按真实字段字节长度比例绘制，配简明中文图例。
 */
@Composable
fun PatchHeaderRulerCanvas(
    info: PatchInfo?,
    modifier: Modifier = Modifier,
) {
    if (info == null) {
        Box(
            modifier = modifier
                .fillMaxWidth()
                .height(60.dp)
                .border(1.dp, ScaleColors.Hairline, RoundedCornerShape(8.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = "先在「差分」页生成补丁，或点右上角选一个本地补丁文件",
                fontSize = 12.5.sp,
                color = ScaleColors.InkTick,
            )
        }
        return
    }

    val fields = buildHeaderFields(info.format)
    val totalBytes = fields.sumOf { field -> field.bytes }
    val checksumText = if (info.hasEmbeddedChecksums) {
        "带 SHA-256 校验"
    } else {
        "无内嵌校验"
    }
    val checksumColor = if (info.hasEmbeddedChecksums) {
        ScaleColors.GreenText
    } else {
        ScaleColors.InkSecondary
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "文件头共 $totalBytes 字节",
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Medium,
                color = ScaleColors.InkPrimary,
            )
            Text(
                text = checksumText,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                color = checksumColor,
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(14.dp)
                .clip(RoundedCornerShape(5.dp))
                .border(1.dp, ScaleColors.Hairline, RoundedCornerShape(5.dp)),
        ) {
            fields.forEachIndexed { idx, field ->
                val weight = field.bytes.toFloat() / totalBytes.toFloat()
                if (idx > 0) {
                    Box(
                        modifier = Modifier
                            .width(1.dp)
                            .fillMaxHeight()
                            .background(ScaleColors.Hairline)
                    )
                }
                Box(
                    modifier = Modifier
                        .weight(weight)
                        .fillMaxHeight()
                        .background(field.color.copy(alpha = 0.3f)),
                )
            }
        }

        HeaderFieldsCompactLegend(fields = fields)
    }
}

@Composable
private fun HeaderFieldsCompactLegend(fields: List<HeaderFieldSpec>) {
    val rows = fields.chunked(3)
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        rows.forEach { line ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                line.forEach { field ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(RoundedCornerShape(2.dp))
                                .background(field.color)
                        )
                        Text(
                            text = "${field.name} ${field.bytes}B",
                            fontSize = 11.5.sp,
                            color = ScaleColors.InkSecondary,
                            maxLines = 1,
                        )
                    }
                }
                repeat(3 - line.size) {
                    Box(modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

private fun buildHeaderFields(format: PatchFormat): List<HeaderFieldSpec> = when (format) {
    PatchFormat.XBSDIF20 -> listOf(
        HeaderFieldSpec("0x00", "魔数", 8, ScaleColors.Cobalt),
        HeaderFieldSpec("0x08", "算法", 8, ScaleColors.InkSecondary),
        HeaderFieldSpec("0x10", "段长度", 40, ScaleColors.GreenFill),
        HeaderFieldSpec("0x38", "目标校验", 32, ScaleColors.Cobalt),
        HeaderFieldSpec("0x58", "旧包指纹", 8, ScaleColors.AmberFill),
    )

    PatchFormat.BSDIFF40 -> listOf(
        HeaderFieldSpec("0x00", "魔数", 8, ScaleColors.Cobalt),
        HeaderFieldSpec("0x08", "控制段长", 8, ScaleColors.InkSecondary),
        HeaderFieldSpec("0x10", "差异段长", 8, ScaleColors.GreenFill),
        HeaderFieldSpec("0x18", "目标大小", 8, ScaleColors.AmberFill),
    )
}
