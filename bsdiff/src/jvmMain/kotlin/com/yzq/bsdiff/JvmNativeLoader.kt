package com.yzq.bsdiff

import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * JVM（桌面端 / 服务端）原生库自动加载器。
 *
 * 按顺序尝试显式路径、Classpath 内嵌 `META-INF/native/<os>-<arch>/` 与系统 `java.library.path`。
 */
public object JvmNativeLoader {
    private const val LIB_BASE_NAME = "xeon_bsdiff"

    @Volatile
    private var loaded: Boolean = false

    @Volatile
    private var customLibraryPath: String? = null

    /** 指定外部动态库绝对路径，须在首次调用差分 API 前设置。 */
    public fun setLibraryPath(absolutePath: String) {
        customLibraryPath = absolutePath
    }

    internal fun ensureLoaded(): Throwable? {
        if (loaded) {
            return null
        }
        return synchronized(this) {
            if (loaded) {
                null
            } else {
                loadLibraryInternal()
            }
        }
    }

    private fun loadLibraryInternal(): Throwable? {
        val explicit = customLibraryPath
        if (!explicit.isNullOrBlank()) {
            return try {
                System.load(explicit)
                loaded = true
                null
            } catch (error: Throwable) {
                error
            }
        }

        val bundledError = tryLoadBundledLibrary()
        if (bundledError == null) {
            loaded = true
            return null
        }

        return try {
            System.loadLibrary(LIB_BASE_NAME)
            loaded = true
            null
        } catch (fallbackError: Throwable) {
            fallbackError.addSuppressed(bundledError)
            fallbackError
        }
    }

    private fun tryLoadBundledLibrary(): Throwable? = try {
        val osName = detectOs()
        val archName = detectArch()
        val fileName = when (osName) {
            "macos" -> "lib$LIB_BASE_NAME.dylib"
            "linux" -> "lib$LIB_BASE_NAME.so"
            "windows" -> "$LIB_BASE_NAME.dll"
            else -> error("Unsupported OS: $osName")
        }
        val resourcePath = "/META-INF/native/$osName-$archName/$fileName"
        val stream = JvmNativeLoader::class.java.getResourceAsStream(resourcePath)
            ?: error("Bundled native library not found on classpath: $resourcePath")

        val tempDir = Files.createTempDirectory("xeon_bsdiff_native_").toFile().apply {
            deleteOnExit()
        }
        val extracted = File(tempDir, fileName).apply {
            deleteOnExit()
        }
        stream.use { input ->
            Files.copy(input, extracted.toPath(), StandardCopyOption.REPLACE_EXISTING)
        }
        System.load(extracted.absolutePath)
        null
    } catch (error: Throwable) {
        error
    }

    private fun detectOs(): String {
        val raw = System.getProperty("os.name").orEmpty().lowercase()
        return when {
            raw.contains("mac") || raw.contains("darwin") -> "macos"
            raw.contains("win") -> "windows"
            raw.contains("nux") || raw.contains("nix") -> "linux"
            else -> raw
        }
    }

    private fun detectArch(): String {
        val raw = System.getProperty("os.arch").orEmpty().lowercase()
        return when {
            raw.contains("aarch64") || raw.contains("arm64") -> "aarch64"
            raw.contains("x86_64") || raw.contains("amd64") -> "x86_64"
            else -> raw
        }
    }
}
