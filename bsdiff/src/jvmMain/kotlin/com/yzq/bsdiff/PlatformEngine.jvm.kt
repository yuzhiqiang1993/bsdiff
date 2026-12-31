package com.yzq.bsdiff

import com.yzq.bsdiff.core.JniBsDiffEngine
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers

private val jvmEngine: JniBsDiffEngine = JniBsDiffEngine(
    ensureLoaded = JvmNativeLoader::ensureLoaded
)

internal actual fun createDefaultBsDiffEngine(): BsDiffEngine = jvmEngine

internal actual fun platformIoDispatcher(): CoroutineDispatcher = Dispatchers.IO

internal actual fun currentPlatformName(): String {
    val rawOs = System.getProperty("os.name").orEmpty()
    val shortOs = when {
        rawOs.contains("Mac", ignoreCase = true) -> "macOS"
        rawOs.contains("Win", ignoreCase = true) -> "Windows"
        rawOs.contains("Linux", ignoreCase = true) -> "Linux"
        else -> rawOs
    }
    val rawArch = System.getProperty("os.arch").orEmpty().lowercase()
    val shortArch = if (rawArch == "aarch64") {
        "arm64"
    } else {
        rawArch
    }
    return "JVM · $shortOs $shortArch"
}
