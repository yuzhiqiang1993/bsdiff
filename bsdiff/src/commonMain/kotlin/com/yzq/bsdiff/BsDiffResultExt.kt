package com.yzq.bsdiff

/**
 * 在成功分支执行副作用回调并返回原结果。
 */
public inline fun <T> BsDiffResult<T>.onSuccess(action: (T) -> Unit): BsDiffResult<T> {
    if (this is BsDiffResult.Success) {
        action(value)
    }
    return this
}

/**
 * 在失败分支执行副作用回调并返回原结果。
 */
public inline fun <T> BsDiffResult<T>.onFailure(action: (BsDiffError) -> Unit): BsDiffResult<T> {
    if (this is BsDiffResult.Failure) {
        action(error)
    }
    return this
}

/**
 * 转换成功结果的值，失败分支透传不变。
 */
public inline fun <T, R> BsDiffResult<T>.map(transform: (T) -> R): BsDiffResult<R> = when (this) {
    is BsDiffResult.Success -> BsDiffResult.Success(transform(value))
    is BsDiffResult.Failure -> this
}
