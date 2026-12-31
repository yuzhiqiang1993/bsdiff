package com.yzq.bsdiff.sample.common.data

/**
 * 示例工作台依赖的平台文件与系统能力契约（由各端薄宿主注入实现）。
 */
interface SampleFileBridge {
    /** 示例沙盒工作目录绝对路径（自动确保存在）。 */
    fun workspaceDirectory(): String

    /** 在工作目录下生成确定性 v1 / v2 样本文件对。 */
    suspend fun generateSamplePair(preset: SamplePreset): GeneratedSamplePair

    /** 调用系统原生文件选择器选取本地文件。 */
    suspend fun pickFile(title: String): PickedFile?

    /** 查询指定路径文件字节大小，不存在返回 -1。 */
    fun fileSize(path: String): Long

    /** 写入原始字节到指定路径（用于演练构造受保护/畸形文件）。 */
    fun writeBytes(path: String, bytes: ByteArray)

    /** 读取指定路径全部字节。 */
    fun readBytes(path: String): ByteArray

    /** 列出工作目录中匹配关键字的文件名（用于校验零临时文件残留）。 */
    fun findFilesContaining(dirPath: String, keyword: String): List<String>

    /** 当前进程估算已用内存（MB），不支持时返回 null。 */
    fun currentMemoryMb(): Double?

    /** 复制文本到系统剪贴板，返回是否复制成功。 */
    fun copyToClipboard(text: String): Boolean

    /** 当前平台精简展示标识。 */
    fun platformBadge(): String

    /** 平台专属零拷贝链路自检（Android 端走真实 content:// Uri 差分合并，其他端返回 null）。 */
    suspend fun verifyUriZeroCopy(): Pair<Boolean, String>? = null
}
