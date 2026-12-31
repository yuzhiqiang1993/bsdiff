package com.yzq.bsdiff.demo

import android.content.ActivityNotFoundException
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import com.yzq.bsdiff.sample.XeonBsDiffSampleApp
import kotlinx.coroutines.CompletableDeferred

/**
 * Android 示例应用薄宿主入口（仅负责系统栏、SAF 文档选择与根 Composable 挂载）。
 */
class MainActivity : ComponentActivity() {

    private var pendingPicker: CompletableDeferred<Uri?>? = null

    private val openDocumentLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        pendingPicker?.complete(uri)
        pendingPicker = null
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
        )

        val bridge = AndroidSampleFileBridge(
            context = applicationContext,
            launchPicker = ::launchSystemDocumentPicker,
        )

        setContent {
            XeonBsDiffSampleApp(fileBridge = bridge)
        }
    }

    override fun onDestroy() {
        pendingPicker?.cancel()
        pendingPicker = null
        super.onDestroy()
    }

    private suspend fun launchSystemDocumentPicker(): Uri? {
        if (isFinishing || isDestroyed) {
            return null
        }
        val deferred = CompletableDeferred<Uri?>()
        pendingPicker?.cancel()
        pendingPicker = deferred
        return try {
            openDocumentLauncher.launch(arrayOf("*/*"))
            deferred.await()
        } catch (e: ActivityNotFoundException) {
            Log.w(TAG, "系统未提供文档选择器，放弃导入", e)
            pendingPicker = null
            null
        }
    }

    private companion object {
        const val TAG = "XeonBsDiffMain"
    }
}
