package com.yzq.bsdiff

import kotlinx.coroutines.CoroutineDispatcher

internal expect fun createDefaultBsDiffEngine(): BsDiffEngine

internal expect fun platformIoDispatcher(): CoroutineDispatcher

internal expect fun currentPlatformName(): String
