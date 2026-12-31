package com.yzq.bsdiff

import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class BsDiffCommonTest {

    private fun generatePayload(size: Int, seed: Int): ByteArray {
        val bytes = ByteArray(size)
        var x = seed
        for (i in 0 until size) {
            x = x * 1664525 + 1013904223
            bytes[i] = ((x ushr 16) and 0xFF).toByte()
        }
        return bytes
    }

    @Test
    fun testSha256StandardVector() {
        val hash = BsDiff.sha256Bytes("abc".encodeToByteArray())
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", hash)
    }

    @Test
    fun testBytesRoundTripAllFormats() = runTest {
        val oldBytes = generatePayload(128 * 1024, seed = 1001)
        val newBytes = oldBytes.copyOf(132 * 1024)
        for (i in 4096 until 5120) {
            newBytes[i] = (newBytes[i].toInt() xor 0x5A).toByte()
        }
        for (i in oldBytes.size until newBytes.size) {
            newBytes[i] = (i and 0xFF).toByte()
        }

        val presets = listOf(
            DiffOptions.StandardBsdiff40,
            DiffOptions.FastZstd,
            DiffOptions(format = PatchFormat.XBSDIF20, codec = CompressionCodec.BZIP2),
            DiffOptions.Uncompressed,
        )

        for (preset in presets) {
            val diffProgress = mutableListOf<BsDiffProgress>()
            val diffResult = BsDiff.diffBytes(oldBytes, newBytes, options = preset) {
                diffProgress.add(it)
            }
            val diffOutput = assertIs<BsDiffResult.Success<BytesDiffOutput>>(diffResult).value
            assertTrue(diffProgress.isNotEmpty(), "Diff progress should emit events for $preset")
            if (preset.codec != CompressionCodec.NONE) {
                assertTrue(
                    diffOutput.stats.patchSize < newBytes.size / 4,
                    "Compressed patch should be much smaller than new payload for $preset"
                )
            }

            val inspectRes = BsDiff.inspectBytes(diffOutput.patchBytes)
            val info = assertIs<BsDiffResult.Success<PatchInfo>>(inspectRes).value
            assertEquals(preset.format, info.format)
            assertEquals(preset.codec, info.codec)
            assertEquals(newBytes.size.toLong(), info.newSize)

            val patchProgress = mutableListOf<BsDiffProgress>()
            val patchRes = BsDiff.patchBytes(
                oldBytes = oldBytes,
                patchBytes = diffOutput.patchBytes,
                options = PatchOptions(expectedNewSha256 = diffOutput.stats.newSha256),
            ) {
                patchProgress.add(it)
            }
            val patchOutput = assertIs<BsDiffResult.Success<BytesPatchOutput>>(patchRes).value
            assertContentEquals(newBytes, patchOutput.outputBytes)
            assertTrue(patchOutput.stats.checksumVerified)
            assertTrue(patchProgress.isNotEmpty(), "Patch progress should emit events for $preset")
        }
    }

    @Test
    fun testCorruptPatchAndOldFileMismatchReturnStructuredErrors() = runTest {
        val oldBytes = generatePayload(16 * 1024, seed = 7)
        val newBytes = oldBytes.copyOf().also { it[100] = (it[100].toInt() xor 0xFF).toByte() }
        val diffOutput = assertIs<BsDiffResult.Success<BytesDiffOutput>>(
            BsDiff.diffBytes(oldBytes, newBytes, DiffOptions.FastZstd)
        ).value

        // 1. 截断补丁 -> CorruptPatch
        val truncated = diffOutput.patchBytes.copyOf(16)
        val truncRes = BsDiff.patchBytes(oldBytes, truncated)
        assertIs<BsDiffError.CorruptPatch>(assertIs<BsDiffResult.Failure>(truncRes).error)

        // 2. 旧文件错配 -> OldFileMismatch
        val wrongOld = generatePayload(16 * 1024, seed = 999)
        val wrongOldRes = BsDiff.patchBytes(wrongOld, diffOutput.patchBytes)
        assertIs<BsDiffError.OldFileMismatch>(assertIs<BsDiffResult.Failure>(wrongOldRes).error)

        // 3. 篡改补丁内嵌校验 -> ChecksumMismatch
        val tampered = diffOutput.patchBytes.copyOf()
        tampered[60] = (tampered[60].toInt() xor 0x01).toByte()
        val tamperedRes = BsDiff.patchBytes(oldBytes, tampered)
        assertIs<BsDiffError.ChecksumMismatch>(assertIs<BsDiffResult.Failure>(tamperedRes).error)
    }

    @Test
    fun testCancellationSignalStopsDiffCleanly() {
        val oldBytes = generatePayload(256 * 1024, seed = 1)
        val newBytes = generatePayload(256 * 1024, seed = 2)
        val signal = CancellationSignal()
        val engine = BsDiff.defaultEngine()

        val result = engine.diffBytesBlocking(
            oldBytes = oldBytes,
            newBytes = newBytes,
            options = DiffOptions.FastZstd,
            cancellation = signal,
            onProgress = { signal.cancel() },
        )
        val failure = assertIs<BsDiffResult.Failure>(result)
        assertIs<BsDiffError.Cancelled>(failure.error)
    }

    @Test
    fun testPlatformNameIsNonBlank() {
        val name = BsDiff.platformName()
        assertNotNull(name)
        assertTrue(name.isNotBlank())
    }
}
