package com.yzq.bsdiff

import kotlinx.coroutines.test.runTest
import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class BsDiffJvmFileTest {

    @Test
    fun testFileDiffPatchAtomicWriteAndSystemInterop() = runTest {
        val dir = Files.createTempDirectory("xeon_bsdiff_jvm_test_").toFile()
        try {
            val oldFile = File(dir, "old.bin")
            val newFile = File(dir, "new.bin")
            val patchFile = File(dir, "patch.bsdiff")
            val outFile = File(dir, "rebuilt.bin")

            val oldBytes = ByteArray(200_000) { ((it * 31) and 0xFF).toByte() }
            val newBytes = oldBytes.copyOf(205_000)
            for (i in 10_000 until 12_000) {
                newBytes[i] = ((i * 7) and 0xFF).toByte()
            }
            oldFile.writeBytes(oldBytes)
            newFile.writeBytes(newBytes)

            val diffRes = BsDiff.diff(
                oldPath = oldFile.absolutePath,
                newPath = newFile.absolutePath,
                patchPath = patchFile.absolutePath,
                options = DiffOptions.StandardBsdiff40,
            )
            val diffStats = assertIs<BsDiffResult.Success<DiffStats>>(diffRes).value
            assertEquals(PatchFormat.BSDIFF40, diffStats.format)
            assertEquals(CompressionCodec.BZIP2, diffStats.codec)

            val info = assertIs<BsDiffResult.Success<PatchInfo>>(
                BsDiff.inspect(patchFile.absolutePath)
            ).value
            assertEquals(newBytes.size.toLong(), info.newSize)

            val patchRes = BsDiff.patch(
                oldPath = oldFile.absolutePath,
                patchPath = patchFile.absolutePath,
                outputPath = outFile.absolutePath,
                options = PatchOptions(expectedNewSha256 = diffStats.newSha256),
            )
            val patchStats = assertIs<BsDiffResult.Success<PatchStats>>(patchRes).value
            assertTrue(patchStats.checksumVerified)
            assertContentEquals(newBytes, outFile.readBytes())

            // 验证 sha256File 与内存一致
            val fileHash = assertIs<BsDiffResult.Success<String>>(
                BsDiff.sha256(outFile.absolutePath)
            ).value
            assertEquals(diffStats.newSha256, fileHash)

            // 失败时原子写入不应覆盖已存在的目标文件，也不应留下 .xeon_tmp_ 文件
            val sentinel = "ORIGINAL_SAFE_CONTENT".encodeToByteArray()
            val protectedTarget = File(dir, "protected.bin").apply { writeBytes(sentinel) }
            val badPatch = File(dir, "bad.patch").apply { writeBytes(byteArrayOf(1, 2, 3, 4)) }
            val failRes = BsDiff.patch(
                oldPath = oldFile.absolutePath,
                patchPath = badPatch.absolutePath,
                outputPath = protectedTarget.absolutePath,
            )
            assertIs<BsDiffResult.Failure>(failRes)
            assertContentEquals(sentinel, protectedTarget.readBytes())
            val leftovers = dir.listFiles()?.filter { it.name.contains(".xeon_tmp_") }.orEmpty()
            assertTrue(leftovers.isEmpty(), "Atomic temp files must be cleaned up on failure")
        } finally {
            dir.deleteRecursively()
        }
    }
}
