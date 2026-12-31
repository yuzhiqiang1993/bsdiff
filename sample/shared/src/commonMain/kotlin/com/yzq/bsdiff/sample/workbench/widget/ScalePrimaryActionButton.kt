package com.yzq.bsdiff.sample.workbench.widget

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yzq.bsdiff.sample.common.data.displayLabel
import com.yzq.bsdiff.sample.common.theme.ScaleColors
import com.yzq.bsdiff.sample.workbench.ui.WorkbenchUiState

/**
 * 主动作按钮：待机态触发计算，运行中原地切为带实时进度的取消按钮。
 */
@Composable
fun ScalePrimaryActionButton(
    idleText: String,
    running: WorkbenchUiState.RunningState?,
    enabled: Boolean,
    onRun: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
    height: Dp = 46.dp,
) {
    val shape = RoundedCornerShape(8.dp)
    if (running == null) {
        Button(
            onClick = onRun,
            enabled = enabled,
            shape = shape,
            colors = ButtonDefaults.buttonColors(
                containerColor = ScaleColors.Cobalt,
                contentColor = Color.White,
                disabledContainerColor = ScaleColors.Trough,
                disabledContentColor = ScaleColors.InkTick,
            ),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 0.dp),
            modifier = modifier
                .height(height)
                .pointerHoverIcon(PointerIcon.Hand),
        ) {
            Text(
                text = idleText,
                fontSize = 14.5.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
            )
        }
        return
    }

    val animatedProgress by animateFloatAsState(
        targetValue = running.normalizedFraction.coerceIn(0.02f, 1f),
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
    )
    val pct = (animatedProgress * 100f).toInt().coerceIn(0, 100)
    Box(
        modifier = modifier
            .height(height)
            .clip(shape)
            .background(ScaleColors.RedSoft)
            .border(1.dp, ScaleColors.Red, shape)
            .pointerHoverIcon(PointerIcon.Hand)
            .clickable(onClick = onCancel),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .fillMaxWidth(animatedProgress)
                .fillMaxHeight()
                .background(ScaleColors.Red.copy(alpha = 0.16f))
        )
        Text(
            text = "取消（${running.phase.displayLabel()} $pct%）",
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium,
            color = ScaleColors.Red,
            maxLines = 1,
        )
    }
}
