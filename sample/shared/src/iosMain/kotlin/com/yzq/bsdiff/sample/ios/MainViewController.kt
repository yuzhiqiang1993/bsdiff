package com.yzq.bsdiff.sample.ios

import androidx.compose.ui.window.ComposeUIViewController
import com.yzq.bsdiff.sample.XeonBsDiffSampleApp
import platform.UIKit.UIViewController

/**
 * iOS 宿主视图控制器工厂入口。
 */
fun MainViewController(): UIViewController {
    val bridge = IosSampleFileBridge()
    return ComposeUIViewController {
        XeonBsDiffSampleApp(fileBridge = bridge)
    }
}
