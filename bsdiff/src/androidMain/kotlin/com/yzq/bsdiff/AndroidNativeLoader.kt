package com.yzq.bsdiff

/**
 * Android 端可控的原生库加载器。
 *
 * 允许调用方注入 ReLinker 等自定义加载器；加载失败时显式向上返回异常，不再静默吞错。
 */
public object AndroidNativeLoader {
    private const val LIB_NAME = "xeon_bsdiff"

    @Volatile
    private var loaded: Boolean = false

    @Volatile
    private var customLoader: ((String) -> Unit)? = null

    /** 配置自定义库加载策略（例如 ReLinker），须在首次调用差分 API 前设置。 */
    public fun setCustomLoader(loader: (libName: String) -> Unit) {
        customLoader = loader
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

    private fun loadLibraryInternal(): Throwable? = try {
        val loader = customLoader
        if (loader != null) {
            loader(LIB_NAME)
        } else {
            System.loadLibrary(LIB_NAME)
        }
        loaded = true
        null
    } catch (error: Throwable) {
        error
    }
}
