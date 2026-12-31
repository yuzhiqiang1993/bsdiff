package com.yzq.bsdiff.sample.safety.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yzq.bsdiff.sample.common.theme.ScaleColors
import com.yzq.bsdiff.sample.common.widget.ScaleHairline
import com.yzq.bsdiff.sample.common.widget.ScaleTag

/**
 * 异常与容错测试页：简洁列表呈现 5 个常见异常用例，去掉纯装饰彩条。
 */
@Composable
fun SafetyScreen(
    state: SafetyUiState,
    onIntent: (SafetyIntent) -> Unit,
    isWide: Boolean,
    modifier: Modifier = Modifier,
) {
    val passedCount = state.cases.count { item -> item.status == SafetyUiState.Status.PASSED }
    val hPad = if (isWide) {
        28.dp
    } else {
        18.dp
    }
    val vPad = if (isWide) {
        22.dp
    } else {
        14.dp
    }
    val subtitleText = if (passedCount > 0) {
        "$passedCount / ${state.cases.size} 项已通过"
    } else {
        "验证坏补丁、旧包错配、篡改、取消和 SAF 零拷贝"
    }
    val subtitleColor = if (passedCount == state.cases.size) {
        ScaleColors.GreenText
    } else {
        ScaleColors.InkSecondary
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .navigationBarsPadding()
            .padding(horizontal = hPad, vertical = vPad),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 12.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = "异常场景测试",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = ScaleColors.InkPrimary,
                )
                Text(
                    text = subtitleText,
                    fontSize = 12.5.sp,
                    color = subtitleColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Button(
                onClick = { onIntent(SafetyIntent.RunAllCases) },
                enabled = !state.isRunning,
                shape = RoundedCornerShape(8.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = ScaleColors.Cobalt,
                    contentColor = Color.White,
                ),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 0.dp),
                modifier = Modifier
                    .height(38.dp)
                    .pointerHoverIcon(PointerIcon.Hand),
            ) {
                if (state.isRunning) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(14.dp),
                        strokeWidth = 2.dp,
                        color = Color.White,
                    )
                    Spacer(Modifier.width(8.dp))
                    Text("测试中", fontSize = 13.5.sp, fontWeight = FontWeight.Medium)
                } else {
                    Text("全部运行", fontSize = 13.5.sp, fontWeight = FontWeight.Medium)
                }
            }
        }

        ScaleHairline()

        Column(modifier = Modifier.fillMaxWidth()) {
            state.cases.forEachIndexed { idx, item ->
                if (idx > 0) {
                    ScaleHairline()
                }
                if (isWide) {
                    DesktopSafetyRow(item = item)
                } else {
                    MobileSafetyRow(item = item)
                }
            }
        }
    }
}

@Composable
private fun DesktopSafetyRow(item: SafetyUiState.CaseItem) {
    val (tagBg, tagFg) = resolveCaseTagColors(item)
    val tagText = resolveCaseTagText(item)
    val detailColor = if (item.status == SafetyUiState.Status.FAILED) {
        ScaleColors.Red
    } else {
        ScaleColors.InkPrimary
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Column(
            modifier = Modifier.weight(1.05f),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Text(
                text = item.title,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                color = ScaleColors.InkPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = item.scenario,
                fontSize = 12.5.sp,
                color = ScaleColors.InkSecondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }

        val detailText = item.actualDetail.ifBlank { "预期返回 ${item.expectedOutcome}" }
        Text(
            text = detailText,
            fontSize = 12.sp,
            fontFamily = if (item.actualDetail.isNotBlank()) {
                FontFamily.Monospace
            } else {
                FontFamily.Default
            },
            color = if (item.actualDetail.isBlank()) {
                ScaleColors.InkTick
            } else {
                detailColor
            },
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1.25f),
        )

        Row(
            modifier = Modifier.width(116.dp),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            item.elapsedMs?.let { ms ->
                Text(
                    text = "${ms} ms",
                    fontSize = 12.sp,
                    color = ScaleColors.InkTick,
                    modifier = Modifier.padding(end = 8.dp),
                )
            }
            ScaleTag(tagText, tagBg, tagFg)
        }
    }
}

@Composable
private fun MobileSafetyRow(item: SafetyUiState.CaseItem) {
    val (tagBg, tagFg) = resolveCaseTagColors(item)
    val tagText = resolveCaseTagText(item)
    val detailColor = if (item.status == SafetyUiState.Status.FAILED) {
        ScaleColors.Red
    } else {
        ScaleColors.InkPrimary
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 13.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = item.title,
                fontSize = 14.5.sp,
                fontWeight = FontWeight.Medium,
                color = ScaleColors.InkPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                item.elapsedMs?.let { ms ->
                    Text(
                        text = "${ms} ms",
                        fontSize = 12.sp,
                        color = ScaleColors.InkTick,
                    )
                }
                ScaleTag(tagText, tagBg, tagFg)
            }
        }

        Text(text = item.scenario, fontSize = 12.5.sp, color = ScaleColors.InkSecondary)

        if (item.actualDetail.isNotBlank()) {
            Text(
                text = item.actualDetail,
                fontSize = 11.5.sp,
                fontFamily = FontFamily.Monospace,
                color = detailColor,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

private fun resolveCaseTagColors(item: SafetyUiState.CaseItem): Pair<Color, Color> = when {
    item.status == SafetyUiState.Status.IDLE -> ScaleColors.Trough to ScaleColors.InkSecondary
    item.status == SafetyUiState.Status.RUNNING -> ScaleColors.CobaltSoft to ScaleColors.CobaltOnSoft
    item.status == SafetyUiState.Status.FAILED -> ScaleColors.RedSoft to ScaleColors.Red
    item.id == "cancel_midway" -> ScaleColors.CobaltSoft to ScaleColors.CobaltOnSoft
    else -> ScaleColors.GreenSoft to ScaleColors.GreenText
}

private fun resolveCaseTagText(item: SafetyUiState.CaseItem): String = when (item.status) {
    SafetyUiState.Status.IDLE -> "未测"
    SafetyUiState.Status.RUNNING -> "运行中"
    SafetyUiState.Status.PASSED -> item.passedLabel
    SafetyUiState.Status.FAILED -> "未通过"
}
