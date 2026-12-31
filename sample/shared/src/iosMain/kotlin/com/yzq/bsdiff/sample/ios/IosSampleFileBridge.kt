@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)

package com.yzq.bsdiff.sample.ios

import com.yzq.bsdiff.BsDiff
import com.yzq.bsdiff.sample.common.data.GeneratedSamplePair
import com.yzq.bsdiff.sample.common.data.PickedFile
import com.yzq.bsdiff.sample.common.data.SampleFileBridge
import com.yzq.bsdiff.sample.common.data.SamplePayloadGenerator
import com.yzq.bsdiff.sample.common.data.SamplePreset
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.convert
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import platform.Foundation.NSData
import platform.Foundation.NSFileManager
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.create
import platform.Foundation.dataWithContentsOfFile
import platform.Foundation.writeToFile
import platform.UIKit.UIPasteboard
import platform.posix.fclose
import platform.posix.fopen
import platform.posix.fwrite
import platform.posix.memcpy
import platform.posix.stat

/**
 * iOS 端沙盒文件与系统剪贴板桥接实现。
 */
class IosSampleFileBridge : SampleFileBridge {

    private val workDir: String by lazy {
        val base = NSTemporaryDirectory().trimEnd('/')
        val dir = "$base/xeon_bsdiff_2_workbench"
        NSFileManager.defaultManager.createDirectoryAtPath(
            path = dir,
            withIntermediateDirectories = true,
            attributes = null,
            error = null,
        )
        dir
    }

    override fun workspaceDirectory(): String = workDir

    override suspend fun generateSamplePair(preset: SamplePreset): GeneratedSamplePair =
        withContext(Dispatchers.Default) {
            val tag = preset.name.lowercase()
            val oldPath = "$workDir/${tag}_v1.bin"
            val newPath = "$workDir/${tag}_v2.bin"

            val oldFp = fopen(oldPath, "wb")
            val newFp = fopen(newPath, "wb")
            try {
                if (oldFp == null || newFp == null) {
                    error("无法在沙盒目录创建示例样本文件")
                }
                SamplePayloadGenerator.generatePair(
                    preset = preset,
                    writeOldChunk = { buf, len -> writeChunk(oldFp, buf, len) },
                    writeNewChunk = { buf, len -> writeChunk(newFp, buf, len) },
                )
            } finally {
                if (oldFp != null) {
                    fclose(oldFp)
                }
                if (newFp != null) {
                    fclose(newFp)
                }
            }

            GeneratedSamplePair(
                oldFile = PickedFile("${tag}_v1.bin", oldPath, fileSize(oldPath)),
                newFile = PickedFile("${tag}_v2.bin", newPath, fileSize(newPath)),
            )
        }

    override suspend fun pickFile(title: String): PickedFile? {
        // iOS 示例应用需由宿主 UIDocumentPickerViewController 接管外部文件选择
        return null
    }

    override fun fileSize(path: String): Long = memScoped {
        val st = alloc<stat>()
        if (stat(path, st.ptr) == 0) {
            st.st_size.toLong()
        } else {
            -1L
        }
    }

    override fun writeBytes(path: String, bytes: ByteArray) {
        val parent = path.substringBeforeLast('/', "")
        if (parent.isNotEmpty()) {
            NSFileManager.defaultManager.createDirectoryAtPath(
                path = parent,
                withIntermediateDirectories = true,
                attributes = null,
                error = null,
            )
        }
        val data = if (bytes.isEmpty()) {
            NSData()
        } else {
            bytes.usePinned { pinned ->
                NSData.create(bytes = pinned.addressOf(0), length = bytes.size.convert())
            }
        }
        data.writeToFile(path = path, atomically = true)
    }

    override fun readBytes(path: String): ByteArray {
        val data = NSData.dataWithContentsOfFile(path) ?: return ByteArray(0)
        val length = data.length.toInt()
        if (length <= 0) {
            return ByteArray(0)
        }
        return ByteArray(length).apply {
            usePinned { pinned ->
                memcpy(pinned.addressOf(0), data.bytes, data.length)
            }
        }
    }

    override fun findFilesContaining(dirPath: String, keyword: String): List<String> {
        val entries = NSFileManager.defaultManager.contentsOfDirectoryAtPath(dirPath, error = null)
            ?: return emptyList()
        return entries.mapNotNull { item -> item as? String }
            .filter { name -> name.contains(keyword) }
    }

    override fun currentMemoryMb(): Double? = null

    override fun copyToClipboard(text: String): Boolean {
        UIPasteboard.generalPasteboard.string = text
        return true
    }

    override fun platformBadge(): String = BsDiff.platformName()

    private fun writeChunk(fp: kotlinx.cinterop.CPointer<platform.posix.FILE>, buf: ByteArray, len: Int) {
        if (len <= 0) {
            return
        }
        buf.usePinned { pinned ->
            fwrite(pinned.addressOf(0), 1u, len.convert(), fp)
        }
    }
}
