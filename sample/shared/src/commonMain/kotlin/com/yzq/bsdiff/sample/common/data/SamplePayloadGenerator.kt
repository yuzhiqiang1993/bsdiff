package com.yzq.bsdiff.sample.common.data

/**
 * 确定性分块样本生成器（跨全平台一致）。
 *
 * 构造兼具结构化段落与高熵二进制块的真实模拟资产，使各算法压缩率与吞吐差异真实可复现。
 */
object SamplePayloadGenerator {
    private const val CHUNK_SIZE = 64 * 1024

    fun generatePair(
        preset: SamplePreset,
        writeOldChunk: (ByteArray, Int) -> Unit,
        writeNewChunk: (ByteArray, Int) -> Unit,
    ) {
        val oldTotal = preset.oldSizeBytes
        val modifyStart = oldTotal / 3
        val modifyEnd = (modifyStart + preset.modifiedBytes).coerceAtMost(oldTotal)

        val bufOld = ByteArray(CHUNK_SIZE)
        val bufNew = ByteArray(CHUNK_SIZE)
        var state = 0x12345678
        var offset = 0

        while (offset < oldTotal) {
            val len = minOf(CHUNK_SIZE, oldTotal - offset)
            for (index in 0 until len) {
                val pos = offset + index
                val byteValue = if ((pos and 0xFF) < 64) {
                    ((pos ushr 8) and 0xFF).toByte()
                } else {
                    state = state * 1664525 + 1013904223
                    ((state ushr 16) and 0xFF).toByte()
                }
                bufOld[index] = byteValue
                bufNew[index] = if (pos in modifyStart until modifyEnd) {
                    (byteValue.toInt() xor 0x3C).toByte()
                } else {
                    byteValue
                }
            }
            writeOldChunk(bufOld, len)
            writeNewChunk(bufNew, len)
            offset += len
        }

        appendTailPayload(preset.appendedBytes, bufNew, writeNewChunk)
    }

    private fun appendTailPayload(
        appendedBytes: Int,
        buffer: ByteArray,
        writeNewChunk: (ByteArray, Int) -> Unit,
    ) {
        var appended = 0
        var tailState = 0x5A5A1357
        while (appended < appendedBytes) {
            val len = minOf(CHUNK_SIZE, appendedBytes - appended)
            for (index in 0 until len) {
                tailState = tailState * 1103515245 + 12345
                buffer[index] = ((tailState ushr 16) and 0xFF).toByte()
            }
            writeNewChunk(buffer, len)
            appended += len
        }
    }
}
