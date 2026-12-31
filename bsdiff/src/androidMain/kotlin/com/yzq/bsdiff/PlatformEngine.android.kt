package com.yzq.bsdiff

import android.os.Build
import com.yzq.bsdiff.core.JniBsDiffEngine
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers

internal val androidJniEngine: JniBsDiffEngine = JniBsDiffEngine(
    ensureLoaded = AndroidNativeLoader::ensureLoaded
)

internal actual fun createDefaultBsDiffEngine(): BsDiffEngine = androidJniEngine

internal actual fun platformIoDispatcher(): CoroutineDispatcher = Dispatchers.IO

internal actual fun currentPlatformName(): String = "Android API ${Build.VERSION.SDK_INT}"
