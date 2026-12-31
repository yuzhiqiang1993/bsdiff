package com.yzq.bsdiff.sample.desktop

import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import com.yzq.bsdiff.sample.XeonBsDiffSampleApp
import com.yzq.bsdiff.sample.benchmark.ui.BenchmarkIntent
import com.yzq.bsdiff.sample.benchmark.ui.BenchmarkViewModel
import com.yzq.bsdiff.sample.common.data.DiffProfile
import com.yzq.bsdiff.sample.common.data.SamplePreset
import com.yzq.bsdiff.sample.common.data.WorkbenchTab
import com.yzq.bsdiff.sample.inspector.ui.InspectorIntent
import com.yzq.bsdiff.sample.inspector.ui.InspectorViewModel
import com.yzq.bsdiff.sample.safety.ui.SafetyIntent
import com.yzq.bsdiff.sample.safety.ui.SafetyUiState
import com.yzq.bsdiff.sample.safety.ui.SafetyViewModel
import com.yzq.bsdiff.sample.workbench.ui.WorkbenchIntent
import com.yzq.bsdiff.sample.workbench.ui.WorkbenchViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.setMain
import org.jetbrains.skia.EncodedImageFormat
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * 端到端 ViewModel 集成测试；当传入 `-Dxeon.shots.dir=<dir>` 时同步渲染各视口真实界面截图。
 */
class WorkbenchViewModelsTest {

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun verifyAllModulesWithRealNativeEngine() = runBlocking {
        Dispatchers.setMain(Dispatchers.Unconfined)

        val shotsDirPath = (System.getProperty("xeon.shots.dir") ?: System.getenv("XEON_SHOTS_DIR"))
            ?.takeIf { path -> path.isNotBlank() }
        val shotsDir = shotsDirPath?.let { path -> File(path).apply { mkdirs() } }

        val bridge = DesktopSampleFileBridge()
        val workbenchVm = WorkbenchViewModel(bridge)
        val benchmarkVm = BenchmarkViewModel(bridge)
        val safetyVm = SafetyViewModel(bridge)
        val inspectorVm = InspectorViewModel(bridge)

        waitUntil(15_000) {
            workbenchVm.uiState.value.oldFile != null && inspectorVm.uiState.value.memoryResult != null
        }

        // 截图 1：移动端初始未运行首屏（核实主操作在首屏、空闲态标尺清晰）
        if (shotsDir != null) {
            renderShot(
                bridge = bridge,
                tab = WorkbenchTab.WORKBENCH,
                workbenchVm = workbenchVm,
                benchmarkVm = benchmarkVm,
                safetyVm = safetyVm,
                inspectorVm = inspectorVm,
                widthPx = 780,
                heightPx = 1688,
                density = 2f,
                target = File(shotsDir, "01_mobile_workbench_idle.png"),
            )
        }

        // 1. 工作台：真实执行 3MB 样本的一键生成并校验
        workbenchVm.dispatch(WorkbenchIntent.RunFullPipeline)
        waitUntil(30_000) {
            workbenchVm.uiState.value.lastPatch != null && workbenchVm.uiState.value.running == null
        }
        val diffSummary = workbenchVm.uiState.value.lastDiff
        val patchSummary = workbenchVm.uiState.value.lastPatch
        assertNotNull(diffSummary, "Diff summary must exist")
        assertNotNull(patchSummary, "Patch summary must exist")
        assertTrue(patchSummary.stats.checksumVerified, "Embedded SHA-256 verification must succeed")
        assertEquals(true, patchSummary.matchesExpectedNew, "Restored SHA-256 must match new file")

        // 同步将刚生成的补丁送入 Inspector
        inspectorVm.dispatch(InspectorIntent.InspectPath(diffSummary.patchPath))
        waitUntil(5_000) { inspectorVm.uiState.value.inspectedPatchInfo != null }

        if (shotsDir != null) {
            renderShot(
                bridge = bridge,
                tab = WorkbenchTab.WORKBENCH,
                workbenchVm = workbenchVm,
                benchmarkVm = benchmarkVm,
                safetyVm = safetyVm,
                inspectorVm = inspectorVm,
                widthPx = 780,
                heightPx = 1688,
                density = 2f,
                target = File(shotsDir, "02_mobile_workbench_done.png"),
            )
            renderShot(
                bridge = bridge,
                tab = WorkbenchTab.WORKBENCH,
                workbenchVm = workbenchVm,
                benchmarkVm = benchmarkVm,
                safetyVm = safetyVm,
                inspectorVm = inspectorVm,
                widthPx = 1240,
                heightPx = 820,
                density = 1f,
                target = File(shotsDir, "03_desktop_workbench_done.png"),
            )
        }

        // 2. 算法基准：128KB 样本实测 4 组算法
        benchmarkVm.dispatch(BenchmarkIntent.SelectPreset(SamplePreset.CONFIG_TEXT))
        benchmarkVm.dispatch(BenchmarkIntent.RunSuite)
        waitUntil(30_000) {
            !benchmarkVm.uiState.value.isRunning && benchmarkVm.uiState.value.rows.size == 4
        }
        assertEquals(4, benchmarkVm.uiState.value.rows.size)

        if (shotsDir != null) {
            renderShot(
                bridge = bridge,
                tab = WorkbenchTab.BENCHMARK,
                workbenchVm = workbenchVm,
                benchmarkVm = benchmarkVm,
                safetyVm = safetyVm,
                inspectorVm = inspectorVm,
                widthPx = 1240,
                heightPx = 820,
                density = 1f,
                target = File(shotsDir, "04_desktop_benchmark.png"),
            )
            renderShot(
                bridge = bridge,
                tab = WorkbenchTab.BENCHMARK,
                workbenchVm = workbenchVm,
                benchmarkVm = benchmarkVm,
                safetyVm = safetyVm,
                inspectorVm = inspectorVm,
                widthPx = 780,
                heightPx = 1688,
                density = 2f,
                target = File(shotsDir, "05_mobile_benchmark.png"),
            )
        }

        // 3. 安全演练：全部 5 项通过
        safetyVm.dispatch(SafetyIntent.RunAllCases)
        waitUntil(30_000) {
            !safetyVm.uiState.value.isRunning &&
                safetyVm.uiState.value.cases.all { item -> item.status == SafetyUiState.Status.PASSED }
        }
        assertTrue(safetyVm.uiState.value.cases.all { item -> item.status == SafetyUiState.Status.PASSED })

        if (shotsDir != null) {
            renderShot(
                bridge = bridge,
                tab = WorkbenchTab.SAFETY,
                workbenchVm = workbenchVm,
                benchmarkVm = benchmarkVm,
                safetyVm = safetyVm,
                inspectorVm = inspectorVm,
                widthPx = 1240,
                heightPx = 820,
                density = 1f,
                target = File(shotsDir, "06_desktop_safety.png"),
            )
            renderShot(
                bridge = bridge,
                tab = WorkbenchTab.SAFETY,
                workbenchVm = workbenchVm,
                benchmarkVm = benchmarkVm,
                safetyVm = safetyVm,
                inspectorVm = inspectorVm,
                widthPx = 780,
                heightPx = 1688,
                density = 2f,
                target = File(shotsDir, "07_mobile_safety.png"),
            )
        }

        // 4. 补丁透视 & 内存字节流沙盒
        assertNotNull(inspectorVm.uiState.value.inspectedPatchInfo)
        assertEquals(true, inspectorVm.uiState.value.memoryResult?.roundTripMatched)

        if (shotsDir != null) {
            renderShot(
                bridge = bridge,
                tab = WorkbenchTab.INSPECTOR,
                workbenchVm = workbenchVm,
                benchmarkVm = benchmarkVm,
                safetyVm = safetyVm,
                inspectorVm = inspectorVm,
                widthPx = 1240,
                heightPx = 820,
                density = 1f,
                target = File(shotsDir, "08_desktop_inspector.png"),
            )
            renderShot(
                bridge = bridge,
                tab = WorkbenchTab.INSPECTOR,
                workbenchVm = workbenchVm,
                benchmarkVm = benchmarkVm,
                safetyVm = safetyVm,
                inspectorVm = inspectorVm,
                widthPx = 780,
                heightPx = 1688,
                density = 2f,
                target = File(shotsDir, "09_mobile_inspector.png"),
            )
        }

        // 5. 额外验证 NONE 无压缩膨胀态（验证补丁比新文件大时不出现负数省流）
        workbenchVm.dispatch(WorkbenchIntent.SelectPreset(SamplePreset.CONFIG_TEXT))
        waitUntil(10_000) {
            workbenchVm.uiState.value.selectedPreset == SamplePreset.CONFIG_TEXT &&
                workbenchVm.uiState.value.oldFile?.displayName?.startsWith("config_text") == true
        }
        workbenchVm.dispatch(WorkbenchIntent.SelectProfile(DiffProfile.XBSDIF_NONE))
        workbenchVm.dispatch(WorkbenchIntent.RunFullPipeline)
        waitUntil(30_000) {
            workbenchVm.uiState.value.lastPatch != null && workbenchVm.uiState.value.running == null
        }
        val noneDiff = workbenchVm.uiState.value.lastDiff
        assertNotNull(noneDiff)
        assertTrue(noneDiff.stats.patchSize >= noneDiff.stats.newSize, "NONE patch should expand beyond newSize")

        if (shotsDir != null) {
            renderShot(
                bridge = bridge,
                tab = WorkbenchTab.WORKBENCH,
                workbenchVm = workbenchVm,
                benchmarkVm = benchmarkVm,
                safetyVm = safetyVm,
                inspectorVm = inspectorVm,
                widthPx = 780,
                heightPx = 1688,
                density = 2f,
                target = File(shotsDir, "10_mobile_workbench_none_expanded.png"),
            )
        }
    }

    private fun renderShot(
        bridge: DesktopSampleFileBridge,
        tab: WorkbenchTab,
        workbenchVm: WorkbenchViewModel,
        benchmarkVm: BenchmarkViewModel,
        safetyVm: SafetyViewModel,
        inspectorVm: InspectorViewModel,
        widthPx: Int,
        heightPx: Int,
        density: Float,
        target: File,
    ) {
        val scene = ImageComposeScene(width = widthPx, height = heightPx, density = Density(density)) {
            XeonBsDiffSampleApp(
                fileBridge = bridge,
                initialTab = tab,
                externalWorkbenchVm = workbenchVm,
                externalBenchmarkVm = benchmarkVm,
                externalSafetyVm = safetyVm,
                externalInspectorVm = inspectorVm,
            )
        }
        try {
            repeat(12) { frame ->
                scene.render(frame * 40_000_000L)
            }
            val img = scene.render(600_000_000L)
            val data = img.encodeToData(EncodedImageFormat.PNG) ?: error("PNG encode failed")
            target.writeBytes(data.bytes)
        } finally {
            scene.close()
        }
    }

    private suspend fun waitUntil(timeoutMs: Long, predicate: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (!predicate()) {
            if (System.currentTimeMillis() > deadline) {
                error("Timed out waiting for condition after ${timeoutMs}ms")
            }
            delay(50)
        }
    }
}
