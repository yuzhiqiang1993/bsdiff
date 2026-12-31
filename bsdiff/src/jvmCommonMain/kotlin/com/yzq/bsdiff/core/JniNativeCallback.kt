package com.yzq.bsdiff.core

import com.yzq.bsdiff.BsDiffPhase
import com.yzq.bsdiff.BsDiffProgress
import com.yzq.bsdiff.CancellationSignal

/**
 * 提供给 C 层 JNI 通过反射调用的进度与取消回调承载对象。
 */
internal class JniNativeCallback(
    private val cancellation: CancellationSignal?,
    private val progressListener: ((BsDiffProgress) -> Unit)?,
) {
    /** 供 C 层 JNI 通过 `GetMethodID("onProgress", "(IJJ)V")` 回调实时进度。 */
    @Suppress("unused")
    fun onProgress(phase: Int, processed: Long, total: Long) {
        progressListener?.invoke(
            BsDiffProgress(
                phase = BsDiffPhase.fromNative(phase),
                processedBytes = processed,
                totalBytes = total,
            )
        )
    }

    /** 供 C 层 JNI 通过 `GetMethodID("isCancelled", "()Z")` 轮询取消信号。 */
    @Suppress("unused")
    fun isCancelled(): Boolean = cancellation?.isCancelled() == true
}
