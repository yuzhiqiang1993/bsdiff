package com.yzq.bsdiff.sample.workbench.widget

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yzq.bsdiff.sample.common.data.abbreviateMiddle
import com.yzq.bsdiff.sample.common.theme.ScaleColors
import com.yzq.bsdiff.sample.workbench.ui.WorkbenchUiState

/**
 * 完成后展示的 SHA-256 校验结果条（点击可复制完整摘要，待机时不占位）。
 */
@Composable
internal fun WorkbenchPipelineFooter(
    state: WorkbenchUiState,
    onCopySha: (String, String) -> Unit,
    modifier: Modifier = Modifier,
    showShaRow: Boolean = true,
) {
    if (!showShaRow) {
        return
    }
    val shaTarget = state.lastPatch?.stats?.newSha256 ?: state.lastDiff?.stats?.newSha256 ?: return
    val lastPatch = state.lastPatch
    val verified = lastPatch?.stats?.checksumVerified == true && lastPatch.matchesExpectedNew != false
    val shaLabel = when {
        verified -> "校验通过"
        lastPatch != null -> "还原摘要"
        else -> "目标摘要"
    }
    val bgColor = if (verified) {
        ScaleColors.GreenSoft
    } else {
        ScaleColors.Trough
    }
    val labelColor = if (verified) {
        ScaleColors.GreenText
    } else {
        ScaleColors.InkSecondary
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(bgColor)
            .pointerHoverIcon(PointerIcon.Hand)
            .clickable { onCopySha("SHA-256", shaTarget) }
            .padding(horizontal = 12.dp, vertical = 9.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.weight(1f),
        ) {
            if (verified) {
                Icon(
                    imageVector = Icons.Rounded.CheckCircle,
                    contentDescription = null,
                    tint = ScaleColors.GreenFill,
                    modifier = Modifier.size(15.dp),
                )
            }
            Text(
                text = shaLabel,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                color = labelColor,
            )
            Text(
                text = abbreviateMiddle(shaTarget, head = 8, tail = 8),
                fontSize = 11.5.sp,
                fontFamily = FontFamily.Monospace,
                color = ScaleColors.InkPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Icon(
            imageVector = Icons.Rounded.ContentCopy,
            contentDescription = "复制 SHA-256",
            tint = ScaleColors.InkSecondary,
            modifier = Modifier.size(14.dp),
        )
    }
}
