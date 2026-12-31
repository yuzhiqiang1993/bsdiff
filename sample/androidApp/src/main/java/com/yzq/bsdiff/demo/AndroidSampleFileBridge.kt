package com.yzq.bsdiff.demo

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log
import com.yzq.bsdiff.BsDiff
import com.yzq.bsdiff.BsDiffResult
import com.yzq.bsdiff.DiffOptions
import com.yzq.bsdiff.PatchOptions
import com.yzq.bsdiff.diffUri
import com.yzq.bsdiff.inspectUri
import com.yzq.bsdiff.patchUri
import com.yzq.bsdiff.sample.common.data.GeneratedSamplePair
import com.yzq.bsdiff.sample.common.data.PickedFile
import com.yzq.bsdiff.sample.common.data.SampleFileBridge
import com.yzq.bsdiff.sample.common.data.SamplePayloadGenerator
import com.yzq.bsdiff.sample.common.data.SamplePreset
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream

/**
 * Android 端文件沙盒、SAF 导入与剪贴板桥接实现。
 */
internal class AndroidSampleFileBridge(
    private val context: Context,
    private val launchPicker: suspend () -> Uri?,
) : SampleFileBridge {

    private val workDir: File by lazy {
        File(context.filesDir, "xeon_bsdiff_workbench").apply { mkdirs() }
    }

    override fun workspaceDirectory(): String = workDir.absolutePath

    override suspend fun generateSamplePair(preset: SamplePreset): GeneratedSamplePair =
        withContext(Dispatchers.IO) {
            val tag = preset.name.lowercase()
            val oldFile = File(workDir, "${tag}_v1.bin")
            val newFile = File(workDir, "${tag}_v2.bin")

            BufferedOutputStream(FileOutputStream(oldFile), IO_BUFFER_BYTES).use { oldOut ->
                BufferedOutputStream(FileOutputStream(newFile), IO_BUFFER_BYTES).use { newOut ->
                    SamplePayloadGenerator.generatePair(
                        preset = preset,
                        writeOldChunk = { buf, len -> oldOut.write(buf, 0, len) },
                        writeNewChunk = { buf, len -> newOut.write(buf, 0, len) },
                    )
                }
            }

            GeneratedSamplePair(
                oldFile = PickedFile(oldFile.name, oldFile.absolutePath, oldFile.length()),
                newFile = PickedFile(newFile.name, newFile.absolutePath, newFile.length()),
            )
        }

    override suspend fun pickFile(title: String): PickedFile? {
        val uri = launchPicker() ?: return null
        return withContext(Dispatchers.IO) {
            val rawName = queryDisplayName(uri) ?: "imported_${System.currentTimeMillis()}.bin"
            val safeName = rawName.replace('/', '_').replace('\\', '_')
            val importedDir = File(workDir, "imported").apply { mkdirs() }
            val dest = File(importedDir, safeName)
            val stream = context.contentResolver.openInputStream(uri) ?: return@withContext null
            stream.use { input ->
                FileOutputStream(dest).use { output ->
                    input.copyTo(output, bufferSize = IO_BUFFER_BYTES)
                }
            }
            PickedFile(safeName, dest.absolutePath, dest.length())
        }
    }

    override fun fileSize(path: String): Long =
        File(path).takeIf { file -> file.isFile }?.length() ?: -1L

    override fun writeBytes(path: String, bytes: ByteArray) {
        val target = File(path)
        target.parentFile?.mkdirs()
        target.writeBytes(bytes)
    }

    override fun readBytes(path: String): ByteArray = File(path).readBytes()

    override fun findFilesContaining(dirPath: String, keyword: String): List<String> =
        File(dirPath)
            .listFiles()
            ?.filter { file -> file.name.contains(keyword) }
            ?.map { file -> file.name }
            .orEmpty()

    override fun currentMemoryMb(): Double {
        val runtime = Runtime.getRuntime()
        val usedBytes = runtime.totalMemory() - runtime.freeMemory()
        return usedBytes.toDouble() / BYTES_PER_MB
    }

    override fun copyToClipboard(text: String): Boolean {
        return try {
            val manager = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                ?: return false
            manager.setPrimaryClip(ClipData.newPlainText("XeonBsDiff", text))
            true
        } catch (e: SecurityException) {
            Log.w(TAG, "写入系统剪贴板被系统拒绝", e)
            false
        }
    }

    override fun platformBadge(): String = BsDiff.platformName()

    override suspend fun verifyUriZeroCopy(): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        val dir = File(workDir, "uri_check").apply {
            deleteRecursively()
            mkdirs()
        }
        try {
            val oldBytes = ByteArray(128 * 1024) { index -> ((index * 31 + 5) and 0xFF).toByte() }
            val newBytes = oldBytes.copyOf(132 * 1024).also { copy ->
                for (i in 4096 until 8192) {
                    copy[i] = (copy[i].toInt() xor 0x3C).toByte()
                }
            }
            File(dir, "old.bin").writeBytes(oldBytes)
            File(dir, "new.bin").writeBytes(newBytes)

            val resolver = context.contentResolver
            val oldUri = SampleUriProvider.uriFor("uri_check/old.bin")
            val newUri = SampleUriProvider.uriFor("uri_check/new.bin")
            val patchUri = SampleUriProvider.uriFor("uri_check/patch.xbsdif20")
            val outUri = SampleUriProvider.uriFor("uri_check/rebuilt.bin")

            val diffRes = BsDiff.diffUri(resolver, oldUri, newUri, patchUri, DiffOptions.FastZstd)
            if (diffRes !is BsDiffResult.Success) {
                return@withContext false to "diffUri 失败：$diffRes"
            }
            val inspectRes = BsDiff.inspectUri(resolver, patchUri)
            if (inspectRes !is BsDiffResult.Success) {
                return@withContext false to "inspectUri 失败：$inspectRes"
            }
            val patchRes = BsDiff.patchUri(
                contentResolver = resolver,
                oldUri = oldUri,
                patchUri = patchUri,
                outputUri = outUri,
                options = PatchOptions(verifyEmbeddedChecksum = true),
            )
            if (patchRes !is BsDiffResult.Success) {
                return@withContext false to "patchUri 失败：$patchRes"
            }
            val matched = File(dir, "rebuilt.bin").readBytes().contentEquals(newBytes)
            val verified = patchRes.value.checksumVerified && matched
            val detail = if (verified) {
                "content:// FD 差分 ${diffRes.value.patchSize} B 并还原一致"
            } else {
                "还原字节或 SHA-256 校验未通过"
            }
            verified to detail
        } finally {
            dir.deleteRecursively()
        }
    }

    private fun queryDisplayName(uri: Uri): String? {
        return context.contentResolver.query(
            uri,
            arrayOf(OpenableColumns.DISPLAY_NAME),
            null,
            null,
            null,
        )?.use { cursor ->
            if (cursor.moveToFirst()) {
                cursor.getString(0)
            } else {
                null
            }
        }
    }

    private companion object {
        const val TAG = "AndroidSampleBridge"
        const val IO_BUFFER_BYTES = 64 * 1024
        const val BYTES_PER_MB = 1024.0 * 1024.0
    }
}
