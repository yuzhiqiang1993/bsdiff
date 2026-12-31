package com.yzq.bsdiff

/**
 * 显式结果封装，避免以整数错误码或 `null` 隐晦表示失败。
 */
public sealed interface BsDiffResult<out T> {
    public data class Success<T>(public val value: T) : BsDiffResult<T>
    public data class Failure(public val error: BsDiffError) : BsDiffResult<Nothing>

    public val isSuccess: Boolean
        get() = this is Success

    public val isFailure: Boolean
        get() = this is Failure

    public fun getOrNull(): T? = when (this) {
        is Success -> value
        is Failure -> null
    }

    public fun errorOrNull(): BsDiffError? = when (this) {
        is Success -> null
        is Failure -> error
    }
}
