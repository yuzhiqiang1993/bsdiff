package com.yzq.bsdiff.sample.benchmark.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yzq.bsdiff.sample.benchmark.widget.BenchmarkScaleMatrix
import com.yzq.bsdiff.sample.common.data.SamplePreset
import com.yzq.bsdiff.sample.common.theme.ScaleColors
import com.yzq.bsdiff.sample.common.widget.ScaleHairline

/**
 * 不同格式与压缩算法耗时和体积对比页。
 */
@Composable
fun BenchmarkScreen(
    state: BenchmarkUiState,
    onIntent: (BenchmarkIntent) -> Unit,
    isWide: Boolean,
    modifier: Modifier = Modifier,
) {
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

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .navigationBarsPadding()
            .padding(horizontal = hPad, vertical = vPad),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        BenchmarkToolbar(state = state, onIntent = onIntent)

        if (state.stepLabel.isNotBlank()) {
            Text(
                text = state.stepLabel,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Medium,
                color = ScaleColors.CobaltOnSoft,
            )
        }

        if (state.rows.isEmpty()) {
            ScaleHairline()
            Text(
                text = "用同一组测试文件依次跑 BZip2、Zstd (Lv.3 / Lv.9) 和不压缩，对比补丁大小和耗时。",
                fontSize = 13.sp,
                color = ScaleColors.InkSecondary,
            )
            return@Column
        }

        val summary = state.computeMatrixSummary()
        BenchmarkScaleMatrix(rows = state.rows, summary = summary, isWide = isWide)
    }
}

@Composable
private fun BenchmarkToolbar(
    state: BenchmarkUiState,
    onIntent: (BenchmarkIntent) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .background(ScaleColors.Trough)
                .padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            SamplePreset.entries.forEach { preset ->
                val selected = state.selectedPreset == preset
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
                        .clip(RoundedCornerShape(6.dp))
                        .background(bg)
                        .pointerHoverIcon(PointerIcon.Hand)
                        .clickable(enabled = !state.isRunning) {
                            onIntent(BenchmarkIntent.SelectPreset(preset))
                        }
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                ) {
                    Text(
                        text = preset.shortToken,
                        fontSize = 13.sp,
                        fontWeight = weight,
                        color = fg,
                    )
                }
            }
        }

        val btnColor = if (state.isRunning) {
            ScaleColors.Red
        } else {
            ScaleColors.Cobalt
        }
        val btnText = if (state.isRunning) {
            "停止"
        } else {
            "开始对比"
        }
        Button(
            onClick = {
                if (state.isRunning) {
                    onIntent(BenchmarkIntent.CancelSuite)
                } else {
                    onIntent(BenchmarkIntent.RunSuite)
                }
            },
            shape = RoundedCornerShape(8.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = btnColor,
                contentColor = Color.White,
            ),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 0.dp),
            modifier = Modifier
                .height(38.dp)
                .pointerHoverIcon(PointerIcon.Hand),
        ) {
            Text(text = btnText, fontSize = 13.5.sp, fontWeight = FontWeight.Medium)
        }
    }
}
