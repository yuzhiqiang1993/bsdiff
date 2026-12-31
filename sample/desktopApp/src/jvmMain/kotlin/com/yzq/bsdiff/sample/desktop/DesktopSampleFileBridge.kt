package com.yzq.bsdiff.sample.desktop

import com.yzq.bsdiff.BsDiff
import com.yzq.bsdiff.sample.common.data.GeneratedSamplePair
import com.yzq.bsdiff.sample.common.data.PickedFile
import com.yzq.bsdiff.sample.common.data.SampleFileBridge
import com.yzq.bsdiff.sample.common.data.SamplePayloadGenerator
import com.yzq.bsdiff.sample.common.data.SamplePreset
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.awt.FileDialog
import java.awt.Frame
import java.awt.HeadlessException
import java.awt.Toolkit
import java.awt.datatransfer.StringSelection
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream

/**
 * Desktop JVM 端文件沙盒、系统文件选择器与剪贴板桥接实现。
 */
class DesktopSampleFileBridge : SampleFileBridge {

    private val workDir: File by lazy {
        File(System.getProperty("java.io.tmpdir"), "xeon_bsdiff_2_workbench").apply {
            mkdirs()
        }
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

    override suspend fun pickFile(title: String): PickedFile? = withContext(Dispatchers.IO) {
        val dialog = FileDialog(null as Frame?, title, FileDialog.LOAD)
        try {
            dialog.isVisible = true
            val dir = dialog.directory
            val file = dialog.file
            if (dir == null || file == null) {
                return@withContext null
            }
            val chosen = File(dir, file).takeIf { item -> item.isFile } ?: return@withContext null
            PickedFile(chosen.name, chosen.absolutePath, chosen.length())
        } catch (e: HeadlessException) {
            System.err.println("无图形桌面环境，无法打开文件选择器：${e.message}")
            null
        } finally {
            dialog.dispose()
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
            val clipboard = Toolkit.getDefaultToolkit().systemClipboard
            clipboard.setContents(StringSelection(text), null)
            true
        } catch (e: Exception) {
            System.err.println("写入桌面剪贴板失败：${e.message}")
            false
        }
    }

    override fun platformBadge(): String = BsDiff.platformName()

    private companion object {
        const val IO_BUFFER_BYTES = 64 * 1024
        const val BYTES_PER_MB = 1024.0 * 1024.0
    }
}
