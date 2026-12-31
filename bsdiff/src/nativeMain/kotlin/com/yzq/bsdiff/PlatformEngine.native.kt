package com.yzq.bsdiff

import com.yzq.bsdiff.core.NativeBsDiffEngine
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO

private val nativeEngine: BsDiffEngine = NativeBsDiffEngine()

internal actual fun createDefaultBsDiffEngine(): BsDiffEngine = nativeEngine

internal actual fun platformIoDispatcher(): CoroutineDispatcher = Dispatchers.IO

internal actual fun currentPlatformName(): String = nativeTargetPlatformName()

internal expect fun nativeTargetPlatformName(): String
