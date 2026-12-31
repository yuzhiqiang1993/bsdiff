package com.yzq.bsdiff

import kotlin.concurrent.Volatile

/**
 * 同步阻塞调用使用的协作式取消令牌。
 * 协程挂起 API 会自动联动当前 `Job` 取消状态，无需手动创建。
 */
public class CancellationSignal {
    @Volatile
    private var cancelled: Boolean = false

    /** 发出取消信号，底层原生计算循环将在下一个检查点安全中止。 */
    public fun cancel() {
        cancelled = true
    }

    /** 查询是否已收到取消请求。 */
    public fun isCancelled(): Boolean = cancelled
}
