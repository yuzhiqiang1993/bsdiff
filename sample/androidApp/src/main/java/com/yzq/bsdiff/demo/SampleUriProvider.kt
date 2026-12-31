package com.yzq.bsdiff.demo

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import java.io.File

/**
 * 示例私有 ContentProvider，用于在 Android 端真实演练 `content://` Uri 零拷贝文件描述符读写。
 */
class SampleUriProvider : ContentProvider() {

    override fun onCreate(): Boolean = true

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        val ctx = context ?: error("ContentProvider context unavailable")
        val relative = uri.path?.trimStart('/').orEmpty()
        val root = File(ctx.filesDir, "xeon_bsdiff_workbench").apply { mkdirs() }
        val target = File(root, relative)
        target.parentFile?.mkdirs()
        if (mode.contains("w") && !target.exists()) {
            target.createNewFile()
        }
        return ParcelFileDescriptor.open(target, ParcelFileDescriptor.parseMode(mode))
    }

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?,
    ): Cursor? = null

    override fun getType(uri: Uri): String = "application/octet-stream"

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0

    override fun update(
        uri: Uri,
        values: ContentValues?,
        selection: String?,
        selectionArgs: Array<out String>?,
    ): Int = 0

    companion object {
        const val AUTHORITY = "com.yzq.bsdiff.demo.files"

        fun uriFor(relativeName: String): Uri =
            Uri.parse("content://$AUTHORITY/$relativeName")
    }
}
