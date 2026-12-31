package com.yzq.bsdiff.sample.common.data

import com.yzq.bsdiff.BsDiffError
import com.yzq.bsdiff.BsDiffPhase
import kotlin.math.abs
import kotlin.math.round

fun formatByteSize(bytes: Long): String {
    if (bytes < 0L) {
        return "—"
    }
    if (bytes < 1024L) {
        return "$bytes B"
    }
    val kb = bytes / 1024.0
    if (kb < 1024.0) {
        return "${formatOneDecimal(kb)} KB"
    }
    val mb = kb / 1024.0
    if (mb < 1024.0) {
        return "${formatTwoDecimals(mb)} MB"
    }
    val gb = mb / 1024.0
    return "${formatTwoDecimals(gb)} GB"
}

fun formatOneDecimal(value: Double): String {
    val scaled = round(value * 10.0).toLong()
    val whole = scaled / 10L
    val frac = abs(scaled % 10L)
    return "$whole.$frac"
}

fun formatTwoDecimals(value: Double): String {
    val scaled = round(value * 100.0).toLong()
    val whole = scaled / 100L
    val frac = abs(scaled % 100L)
    val fracText = if (frac < 10L) {
        "0$frac"
    } else {
        "$frac"
    }
    return "$whole.$fracText"
}

fun abbreviateMiddle(text: String, head: Int = 10, tail: Int = 10): String {
    if (text.length <= head + tail + 3) {
        return text
    }
    return "${text.take(head)} … ${text.takeLast(tail)}"
}

/**
 * 缩略路径时优先保留完整文件名，缩短上层目录段。
 */
fun abbreviatePath(path: String, maxChars: Int = 38): String {
    val parts = path.split('/').filter { segment -> segment.isNotEmpty() }
    if (parts.isEmpty()) {
        return path
    }
    val fileName = parts.last()
    if (parts.size == 1) {
        return fileName
    }
    val twoSegment = "…/${parts[parts.size - 2]}/$fileName"
    return if (twoSegment.length <= maxChars) {
        twoSegment
    } else {
        "…/$fileName"
    }
}

fun BsDiffPhase.displayLabel(): String = when (this) {
    BsDiffPhase.READING -> "读取"
    BsDiffPhase.INDEXING -> "索引"
    BsDiffPhase.DIFFING -> "差分"
    BsDiffPhase.COMPRESSING -> "压缩"
    BsDiffPhase.PATCHING -> "合并"
    BsDiffPhase.VERIFYING -> "校验"
}

fun BsDiffError.toDisplayLine(): String = when (this) {
    is BsDiffError.InvalidArgument -> "InvalidArgument · $message"
    is BsDiffError.IoError -> "IoError · $message"
    is BsDiffError.OutOfMemory -> "OutOfMemory · $message"
    is BsDiffError.CorruptPatch -> "CorruptPatch · $message"
    is BsDiffError.UnsupportedFormat -> "UnsupportedFormat · $message"
    is BsDiffError.CodecError -> "CodecError · $message"
    is BsDiffError.Cancelled -> "Cancelled · $message"
    is BsDiffError.ChecksumMismatch -> "ChecksumMismatch · $message"
    is BsDiffError.OldFileMismatch -> "OldFileMismatch · $message"
    is BsDiffError.FileTooLarge -> "FileTooLarge · $message"
    is BsDiffError.NativeLibraryLoadError -> "NativeLoadError · $message"
    is BsDiffError.Unknown -> "Error($code) · $message"
}
