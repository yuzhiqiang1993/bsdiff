package com.yzq.bsdiff.sample.workbench.widget

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yzq.bsdiff.sample.common.data.PickedFile
import com.yzq.bsdiff.sample.common.data.abbreviateMiddle
import com.yzq.bsdiff.sample.common.data.abbreviatePath
import com.yzq.bsdiff.sample.common.data.formatByteSize
import com.yzq.bsdiff.sample.common.theme.ScaleColors

/**
 * 桌面与移动端共用的单行文件选择器（旧文件 / 新文件 / 补丁）。
 */
@Composable
internal fun WorkbenchFilePickerLine(
    tag: String,
    file: PickedFile?,
    onPick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    compact: Boolean = false,
    placeholder: String = "未选择文件",
) {
    val verticalPad = if (compact) {
        8.dp
    } else {
        12.dp
    }
    val nameColor = if (file != null) {
        ScaleColors.InkPrimary
    } else {
        ScaleColors.InkTick
    }
    val nameWeight = if (file != null) {
        FontWeight.Medium
    } else {
        FontWeight.Normal
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .pointerHoverIcon(PointerIcon.Hand)
            .clickable(enabled = enabled, onClick = onPick)
            .padding(vertical = verticalPad),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = tag,
            fontSize = 12.sp,
            color = ScaleColors.InkSecondary,
            modifier = Modifier.width(44.dp),
        )
        Column(modifier = Modifier.weight(1f)) {
            val shownName = file?.displayName?.let { raw ->
                if (compact && raw.length > 22) {
                    abbreviateMiddle(raw, head = 9, tail = 9)
                } else {
                    raw
                }
            } ?: placeholder
            Text(
                text = shownName,
                fontSize = 13.sp,
                fontWeight = nameWeight,
                color = nameColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (file != null && !compact) {
                Text(
                    text = "${formatByteSize(file.sizeBytes)} · ${abbreviatePath(file.path)}",
                    fontSize = 11.5.sp,
                    color = ScaleColors.InkSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Text(
            text = file?.let { picked -> formatByteSize(picked.sizeBytes) } ?: "选择",
            fontSize = 12.sp,
            color = ScaleColors.Cobalt,
        )
    }
}
