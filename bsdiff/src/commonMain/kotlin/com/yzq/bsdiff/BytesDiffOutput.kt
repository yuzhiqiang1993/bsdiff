package com.yzq.bsdiff

/**
 * 内存字节数组差分输出。
 */
public class BytesDiffOutput(
    public val patchBytes: ByteArray,
    public val stats: DiffStats,
)
