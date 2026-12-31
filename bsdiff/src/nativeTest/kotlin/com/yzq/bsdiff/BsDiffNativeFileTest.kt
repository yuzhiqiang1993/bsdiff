@file:OptIn(ExperimentalForeignApi::class)

package com.yzq.bsdiff

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.test.runTest
import platform.posix.SEEK_END
import platform.posix.SEEK_SET
import platform.posix.fclose
import platform.posix.fopen
import platform.posix.fread
import platform.posix.fseek
import platform.posix.ftell
import platform.posix.fwrite
import platform.posix.getpid
import platform.posix.remove
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class BsDiffNativeFileTest {

    @Test
    fun testPosixFileDiffPatchInspectAndAtomicWrite() = runTest {
        val prefix = "/tmp/xeon_bsdiff_kn_${getpid()}"
        val oldPath = "${prefix}_old.bin"
        val newPath = "${prefix}_new.bin"
        val patchPath = "${prefix}_patch.xbsdif20"
        val outPath = "${prefix}_out.bin"

        val oldBytes = ByteArray(150_000) { ((it * 29) and 0xFF).toByte() }
        val newBytes = oldBytes.copyOf(154_000)
        for (i in 8_000 until 9_500) {
            newBytes[i] = (newBytes[i].toInt() xor 0x33).toByte()
        }

        try {
            writePosixFile(oldPath, oldBytes)
            writePosixFile(newPath, newBytes)

            val diffRes = BsDiff.diff(oldPath, newPath, patchPath, DiffOptions.FastZstd)
            val diffStats = assertIs<BsDiffResult.Success<DiffStats>>(diffRes).value
            assertEquals(PatchFormat.XBSDIF20, diffStats.format)
            assertEquals(CompressionCodec.ZSTD, diffStats.codec)

            val info = assertIs<BsDiffResult.Success<PatchInfo>>(BsDiff.inspect(patchPath)).value
            assertEquals(newBytes.size.toLong(), info.newSize)
            assertEquals(diffStats.newSha256, info.embeddedNewSha256)

            val patchRes = BsDiff.patch(oldPath, patchPath, outPath)
            val patchStats = assertIs<BsDiffResult.Success<PatchStats>>(patchRes).value
            assertTrue(patchStats.checksumVerified)
            assertContentEquals(newBytes, readPosixFile(outPath))

            val fileHash = assertIs<BsDiffResult.Success<String>>(BsDiff.sha256(outPath)).value
            assertEquals(diffStats.newSha256, fileHash)
        } finally {
            remove(oldPath)
            remove(newPath)
            remove(patchPath)
            remove(outPath)
        }
    }

    private fun writePosixFile(path: String, bytes: ByteArray) {
        val fp = fopen(path, "wb") ?: error("Failed to open $path for writing")
        try {
            if (bytes.isNotEmpty()) {
                bytes.usePinned { pinned ->
                    fwrite(pinned.addressOf(0), 1u, bytes.size.toULong(), fp)
                }
            }
        } finally {
            fclose(fp)
        }
    }

    private fun readPosixFile(path: String): ByteArray {
        val fp = fopen(path, "rb") ?: error("Failed to open $path for reading")
        return try {
            fseek(fp, 0, SEEK_END)
            val sz = ftell(fp).toInt()
            fseek(fp, 0, SEEK_SET)
            if (sz <= 0) {
                ByteArray(0)
            } else {
                val buf = ByteArray(sz)
                buf.usePinned { pinned ->
                    fread(pinned.addressOf(0), 1u, sz.toULong(), fp)
                }
                buf
            }
        } finally {
            fclose(fp)
        }
    }
}
