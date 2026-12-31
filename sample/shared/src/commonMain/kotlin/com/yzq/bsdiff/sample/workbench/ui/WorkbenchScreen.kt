package com.yzq.bsdiff.sample.workbench.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.yzq.bsdiff.sample.common.theme.ScaleColors
import com.yzq.bsdiff.sample.common.widget.ScaleErrorStrip
import com.yzq.bsdiff.sample.common.widget.ScaleHairline
import com.yzq.bsdiff.sample.workbench.widget.CollapseScaleHero
import com.yzq.bsdiff.sample.workbench.widget.DesktopControlRail
import com.yzq.bsdiff.sample.workbench.widget.DesktopDetailsTable
import com.yzq.bsdiff.sample.workbench.widget.FilesBottomSheet
import com.yzq.bsdiff.sample.workbench.widget.MobileBottomActionDock
import com.yzq.bsdiff.sample.workbench.widget.MobileSampleRow
import com.yzq.bsdiff.sample.workbench.widget.MobileSchemeRow
import com.yzq.bsdiff.sample.workbench.widget.ProfileBottomSheet

/**
 * 差分与合并工作台纯 UI 视图（严格 MVI，参数仅 4 个，零业务逻辑）。
 */
@Composable
fun WorkbenchScreen(
    state: WorkbenchUiState,
    onIntent: (WorkbenchIntent) -> Unit,
    isWide: Boolean,
    rightRailWidth: Dp,
    modifier: Modifier = Modifier,
) {
    if (isWide) {
        DesktopWorkbenchLayout(
            state = state,
            onIntent = onIntent,
            rightRailWidth = rightRailWidth,
            modifier = modifier,
        )
    } else {
        MobileWorkbenchLayout(
            state = state,
            onIntent = onIntent,
            modifier = modifier,
        )
    }
}

@Composable
private fun DesktopWorkbenchLayout(
    state: WorkbenchUiState,
    onIntent: (WorkbenchIntent) -> Unit,
    rightRailWidth: Dp,
    modifier: Modifier = Modifier,
) {
    Row(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 28.dp, vertical = 22.dp),
            verticalArrangement = Arrangement.spacedBy(24.dp),
        ) {
            CollapseScaleHero(
                state = state,
                onCopySha = { label, value ->
                    onIntent(WorkbenchIntent.CopyText(label, value))
                },
                showShaRow = false,
                showMobileTelemetry = false,
            )
            ScaleHairline()
            DesktopDetailsTable(state = state, onIntent = onIntent)
        }

        Box(
            modifier = Modifier
                .width(1.dp)
                .fillMaxHeight()
                .background(ScaleColors.Hairline)
        )

        DesktopControlRail(
            state = state,
            onIntent = onIntent,
            width = rightRailWidth,
        )
    }
}

@Composable
private fun MobileWorkbenchLayout(
    state: WorkbenchUiState,
    onIntent: (WorkbenchIntent) -> Unit,
    modifier: Modifier = Modifier,
) {
    var showProfileSheet by remember { mutableStateOf(false) }
    var showFilesSheet by remember { mutableStateOf(false) }
    val busy = state.running != null

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(ScaleColors.Canvas),
    ) {
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 20.dp),
        ) {
            CollapseScaleHero(
                state = state,
                onCopySha = { label, value ->
                    onIntent(WorkbenchIntent.CopyText(label, value))
                },
                showShaRow = true,
                showMobileTelemetry = true,
            )
        }

        state.lastError?.let { errorMsg ->
            ScaleHairline()
            ScaleErrorStrip(message = errorMsg)
        }

        ScaleHairline()
        MobileSampleRow(
            state = state,
            busy = busy,
            onSelectPreset = { preset -> onIntent(WorkbenchIntent.SelectPreset(preset)) },
            onOpenFiles = { showFilesSheet = true },
        )
        ScaleHairline(modifier = Modifier.padding(horizontal = 18.dp))
        MobileSchemeRow(
            state = state,
            busy = busy,
            onOpenSheet = { showProfileSheet = true },
        )
        ScaleHairline()
        MobileBottomActionDock(state = state, onIntent = onIntent)
    }

    if (showProfileSheet) {
        ProfileBottomSheet(
            state = state,
            onIntent = onIntent,
            onDismiss = { showProfileSheet = false },
        )
    }
    if (showFilesSheet) {
        FilesBottomSheet(
            state = state,
            onIntent = onIntent,
            onDismiss = { showFilesSheet = false },
        )
    }
}
