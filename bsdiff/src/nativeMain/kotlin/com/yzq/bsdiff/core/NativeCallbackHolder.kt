package com.yzq.bsdiff.core

import com.yzq.bsdiff.BsDiffProgress
import com.yzq.bsdiff.CancellationSignal

/**
 * 供 Kotlin/Native C 函数指针通过 `StableRef` 持有的进度与取消回调上下文。
 */
internal class NativeCallbackHolder(
    val cancellation: CancellationSignal?,
    val onProgress: ((BsDiffProgress) -> Unit)?,
)
