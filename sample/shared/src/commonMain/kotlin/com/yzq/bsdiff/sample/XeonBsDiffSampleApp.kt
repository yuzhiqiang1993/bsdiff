package com.yzq.bsdiff.sample

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.yzq.bsdiff.sample.benchmark.ui.BenchmarkEffect
import com.yzq.bsdiff.sample.benchmark.ui.BenchmarkIntent
import com.yzq.bsdiff.sample.benchmark.ui.BenchmarkScreen
import com.yzq.bsdiff.sample.benchmark.ui.BenchmarkViewModel
import com.yzq.bsdiff.sample.common.data.SampleFileBridge
import com.yzq.bsdiff.sample.common.data.SampleLogEntry
import com.yzq.bsdiff.sample.common.data.WorkbenchTab
import com.yzq.bsdiff.sample.common.theme.ScaleColors
import com.yzq.bsdiff.sample.common.theme.WorkbenchTheme
import com.yzq.bsdiff.sample.common.widget.ScaleHairline
import com.yzq.bsdiff.sample.inspector.ui.InspectorEffect
import com.yzq.bsdiff.sample.inspector.ui.InspectorIntent
import com.yzq.bsdiff.sample.inspector.ui.InspectorScreen
import com.yzq.bsdiff.sample.inspector.ui.InspectorViewModel
import com.yzq.bsdiff.sample.safety.ui.SafetyEffect
import com.yzq.bsdiff.sample.safety.ui.SafetyIntent
import com.yzq.bsdiff.sample.safety.ui.SafetyScreen
import com.yzq.bsdiff.sample.safety.ui.SafetyViewModel
import com.yzq.bsdiff.sample.workbench.ui.WorkbenchEffect
import com.yzq.bsdiff.sample.workbench.ui.WorkbenchIntent
import com.yzq.bsdiff.sample.workbench.ui.WorkbenchScreen
import com.yzq.bsdiff.sample.workbench.ui.WorkbenchViewModel

/**
 * 跨平台共享根入口与协调器（平铺于根包，协调 4 个解耦的业务特性模块）。
 */
@Composable
fun XeonBsDiffSampleApp(
    fileBridge: SampleFileBridge,
    modifier: Modifier = Modifier,
    initialTab: WorkbenchTab = WorkbenchTab.WORKBENCH,
    externalWorkbenchVm: WorkbenchViewModel? = null,
    externalBenchmarkVm: BenchmarkViewModel? = null,
    externalSafetyVm: SafetyViewModel? = null,
    externalInspectorVm: InspectorViewModel? = null,
) {
    val workbenchVm = externalWorkbenchVm ?: viewModel(key = "vm_workbench") { WorkbenchViewModel(fileBridge) }
    val benchmarkVm = externalBenchmarkVm ?: viewModel(key = "vm_benchmark") { BenchmarkViewModel(fileBridge) }
    val safetyVm = externalSafetyVm ?: viewModel(key = "vm_safety") { SafetyViewModel(fileBridge) }
    val inspectorVm = externalInspectorVm ?: viewModel(key = "vm_inspector") { InspectorViewModel(fileBridge) }

    var activeTab by remember(initialTab) { mutableStateOf(initialTab) }
    val snackbarHostState = remember { SnackbarHostState() }
    val logs = remember { mutableStateListOf<SampleLogEntry>() }
    var logSeq by remember { mutableStateOf(0L) }

    fun pushLog(level: SampleLogEntry.Level, message: String) {
        logSeq += 1L
        logs.add(0, SampleLogEntry(id = logSeq, level = level, message = message))
        if (logs.size > 20) {
            logs.removeAt(logs.lastIndex)
        }
    }

    // 统一收集四个业务模块的一次性副作用 Channel，做到兄弟模块零直接耦合
    LaunchedEffect(workbenchVm) {
        workbenchVm.effect.collect { effect ->
            when (effect) {
                is WorkbenchEffect.ShowToast -> snackbarHostState.showSnackbar(effect.message)
                is WorkbenchEffect.PatchProduced -> inspectorVm.dispatch(InspectorIntent.InspectPath(effect.patchPath))
                is WorkbenchEffect.OpenInspector -> {
                    inspectorVm.dispatch(InspectorIntent.InspectPath(effect.patchPath))
                    activeTab = WorkbenchTab.INSPECTOR
                }
                is WorkbenchEffect.AppendLog -> pushLog(effect.level, effect.message)
            }
        }
    }
    LaunchedEffect(benchmarkVm) {
        benchmarkVm.effect.collect { effect ->
            when (effect) {
                is BenchmarkEffect.AppendLog -> pushLog(effect.level, effect.message)
            }
        }
    }
    LaunchedEffect(safetyVm) {
        safetyVm.effect.collect { effect ->
            when (effect) {
                is SafetyEffect.AppendLog -> pushLog(effect.level, effect.message)
            }
        }
    }
    LaunchedEffect(inspectorVm) {
        inspectorVm.effect.collect { effect ->
            when (effect) {
                is InspectorEffect.ShowToast -> snackbarHostState.showSnackbar(effect.message)
            }
        }
    }

    val workbenchState by workbenchVm.uiState.collectAsStateWithLifecycle()
    val benchmarkState by benchmarkVm.uiState.collectAsStateWithLifecycle()
    val safetyState by safetyVm.uiState.collectAsStateWithLifecycle()
    val inspectorState by inspectorVm.uiState.collectAsStateWithLifecycle()

    val shortcutModifier = modifier
        .fillMaxSize()
        .background(ScaleColors.Canvas)
        .onPreviewKeyEvent { event ->
            val isCmdOrCtrlR = event.type == KeyEventType.KeyDown &&
                (event.isMetaPressed || event.isCtrlPressed) &&
                event.key == Key.R
            if (isCmdOrCtrlR) {
                when (activeTab) {
                    WorkbenchTab.WORKBENCH -> workbenchVm.dispatch(WorkbenchIntent.RunFullPipeline)
                    WorkbenchTab.BENCHMARK -> benchmarkVm.dispatch(BenchmarkIntent.RunSuite)
                    WorkbenchTab.SAFETY -> safetyVm.dispatch(SafetyIntent.RunAllCases)
                    WorkbenchTab.INSPECTOR -> inspectorVm.dispatch(InspectorIntent.RunMemorySandbox)
                }
                true
            } else {
                false
            }
        }

    WorkbenchTheme {
        BoxWithConstraints(modifier = shortcutModifier) {
            val isWide = maxWidth >= 760.dp
            val leftRailWidth = if (maxWidth < 1000.dp) {
                136.dp
            } else {
                160.dp
            }
            val rightRailWidth = if (maxWidth < 1000.dp) {
                272.dp
            } else {
                316.dp
            }

            Scaffold(
                modifier = Modifier.fillMaxSize(),
                containerColor = ScaleColors.Canvas,
                snackbarHost = { SnackbarHost(snackbarHostState) },
                topBar = {
                    if (!isWide) {
                        MobileScaleTopTabs(
                            activeTab = activeTab,
                            onSelectTab = { nextTab -> activeTab = nextTab },
                        )
                    }
                },
            ) { innerPadding ->
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding),
                ) {
                    if (isWide) {
                        DesktopLeftRail(
                            width = leftRailWidth,
                            platformBadge = fileBridge.platformBadge(),
                            activeTab = activeTab,
                            logs = logs,
                            onSelectTab = { nextTab -> activeTab = nextTab },
                        )
                    }

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                    ) {
                        Crossfade(
                            targetState = activeTab,
                            animationSpec = tween(150),
                        ) { tab ->
                            when (tab) {
                                WorkbenchTab.WORKBENCH -> WorkbenchScreen(
                                    state = workbenchState,
                                    onIntent = workbenchVm::dispatch,
                                    isWide = isWide,
                                    rightRailWidth = rightRailWidth,
                                )

                                WorkbenchTab.BENCHMARK -> BenchmarkScreen(
                                    state = benchmarkState,
                                    onIntent = benchmarkVm::dispatch,
                                    isWide = isWide,
                                )

                                WorkbenchTab.SAFETY -> SafetyScreen(
                                    state = safetyState,
                                    onIntent = safetyVm::dispatch,
                                    isWide = isWide,
                                )

                                WorkbenchTab.INSPECTOR -> InspectorScreen(
                                    state = inspectorState,
                                    onIntent = inspectorVm::dispatch,
                                    isWide = isWide,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MobileScaleTopTabs(
    activeTab: WorkbenchTab,
    onSelectTab: (WorkbenchTab) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(ScaleColors.Canvas)
            .statusBarsPadding(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            WorkbenchTab.entries.forEach { tab ->
                val selected = tab == activeTab
                val textColor = if (selected) {
                    ScaleColors.InkPrimary
                } else {
                    ScaleColors.InkSecondary
                }
                val textWeight = if (selected) {
                    FontWeight.SemiBold
                } else {
                    FontWeight.Normal
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clickable { onSelectTab(tab) },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = tab.title,
                        fontSize = 14.sp,
                        fontWeight = textWeight,
                        color = textColor,
                        maxLines = 1,
                    )
                    if (selected) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth(0.54f)
                                .height(2.dp)
                                .background(ScaleColors.Cobalt)
                        )
                    }
                }
            }
        }
        ScaleHairline()
    }
}

@Composable
private fun DesktopLeftRail(
    width: Dp,
    platformBadge: String,
    activeTab: WorkbenchTab,
    logs: List<SampleLogEntry>,
    onSelectTab: (WorkbenchTab) -> Unit,
) {
    Row(modifier = Modifier.fillMaxHeight()) {
        Column(
            modifier = Modifier
                .width(width)
                .fillMaxHeight()
                .background(ScaleColors.Surface)
                .padding(horizontal = 14.dp, vertical = 18.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(20.dp)) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "XeonBsDiff",
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = ScaleColors.InkPrimary,
                    )
                    Text(
                        text = platformBadge,
                        fontSize = 11.sp,
                        color = ScaleColors.InkTick,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    WorkbenchTab.entries.forEach { tab ->
                        val selected = tab == activeTab
                        val rowBg = if (selected) {
                            ScaleColors.CobaltSoft
                        } else {
                            Color.Transparent
                        }
                        val barColor = if (selected) {
                            ScaleColors.Cobalt
                        } else {
                            Color.Transparent
                        }
                        val textColor = if (selected) {
                            ScaleColors.CobaltOnSoft
                        } else {
                            ScaleColors.InkPrimary
                        }
                        val textWeight = if (selected) {
                            FontWeight.SemiBold
                        } else {
                            FontWeight.Normal
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(5.dp))
                                .background(rowBg)
                                .pointerHoverIcon(PointerIcon.Hand)
                                .clickable { onSelectTab(tab) }
                                .padding(horizontal = 10.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(2.dp)
                                    .height(14.dp)
                                    .background(barColor)
                            )
                            Text(
                                text = tab.title,
                                fontSize = 13.5.sp,
                                fontWeight = textWeight,
                                color = textColor,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }

            if (logs.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    ScaleHairline()
                    logs.take(3).forEach { entry ->
                        val dotColor = when (entry.level) {
                            SampleLogEntry.Level.INFO -> ScaleColors.Cobalt
                            SampleLogEntry.Level.SUCCESS -> ScaleColors.GreenFill
                            SampleLogEntry.Level.WARN -> ScaleColors.AmberFill
                            SampleLogEntry.Level.ERROR -> ScaleColors.Red
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(5.dp)
                                    .clip(CircleShape)
                                    .background(dotColor)
                            )
                            Text(
                                text = entry.message,
                                fontSize = 11.sp,
                                color = ScaleColors.InkSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }

        Box(
            modifier = Modifier
                .width(1.dp)
                .fillMaxHeight()
                .background(ScaleColors.Hairline)
        )
    }
}
