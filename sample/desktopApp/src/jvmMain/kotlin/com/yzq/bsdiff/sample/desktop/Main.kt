package com.yzq.bsdiff.sample.desktop

import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import com.yzq.bsdiff.sample.XeonBsDiffSampleApp
import java.awt.Dimension

/**
 * Desktop 端示例应用入口。
 */
fun main() = application {
    val windowState = rememberWindowState(
        size = DpSize(1240.dp, 820.dp),
    )
    val fileBridge = DesktopSampleFileBridge()

    Window(
        onCloseRequest = ::exitApplication,
        state = windowState,
        title = "XeonBsDiff 2.0",
    ) {
        window.minimumSize = Dimension(880, 620)
        XeonBsDiffSampleApp(fileBridge = fileBridge)
    }
}
