package com.yzq.bsdiff

/**
 * 原生计算阶段。
 */
public enum class BsDiffPhase(internal val nativeValue: Int) {
    READING(1),
    INDEXING(2),
    DIFFING(3),
    COMPRESSING(4),
    PATCHING(5),
    VERIFYING(6);

    internal companion object {
        fun fromNative(value: Int): BsDiffPhase = when (value) {
            1 -> READING
            2 -> INDEXING
            3 -> DIFFING
            4 -> COMPRESSING
            5 -> PATCHING
            6 -> VERIFYING
            else -> PATCHING
        }
    }
}
