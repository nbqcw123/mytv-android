package top.yogiczy.mytv.data.repositories

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import top.yogiczy.mytv.AppGlobal
import java.io.File

/**
 * 用于将数据缓存至本地
 */
abstract class FileCacheRepository(
    private val fileName: String,
) {
    companion object {
        private const val MAX_CACHE_SIZE = 10L * 1024 * 1024 // 10MB total
        private val cacheDir: File
            get() = AppGlobal.cacheDir

        private fun getTotalCacheSize(): Long {
            return cacheDir.listFiles()?.sumOf { it.length() } ?: 0
        }

        private fun evictIfNeeded() {
            val total = getTotalCacheSize()
            if (total <= MAX_CACHE_SIZE) return
            // Delete oldest files first
            cacheDir.listFiles()
                ?.sortedBy { it.lastModified() }
                ?.forEach { file ->
                    if (getTotalCacheSize() <= MAX_CACHE_SIZE * 0.7) return
                    file.delete()
                }
        }

        fun clearAllCache() {
            cacheDir.listFiles()?.forEach { it.delete() }
        }
    }

    protected fun getCacheFile() = File(cacheDir, fileName)

    protected suspend fun getCacheData(): String? = withContext(Dispatchers.IO) {
        val file = getCacheFile()
        if (file.exists()) file.readText()
        else null
    }

    protected suspend fun setCacheData(data: String) = withContext(Dispatchers.IO) {
        val file = getCacheFile()
        file.writeText(data)
        evictIfNeeded()
    }

    protected suspend fun getOrRefresh(cacheTime: Long, refreshOp: suspend () -> String): String {
        return getOrRefresh(
            { lastModified, _ -> System.currentTimeMillis() - lastModified >= cacheTime },
            refreshOp,
        )
    }

    fun clearCache() {
        try {
            getCacheFile().delete()
        } catch (ex: Exception) {
            ex.printStackTrace()
        }
    }

    protected suspend fun getOrRefresh(
        isExpired: (lastModified: Long, cacheData: String?) -> Boolean,
        refreshOp: suspend () -> String,
    ): String {
        var data = getCacheData()

        if (isExpired(getCacheFile().lastModified(), data)) {
            data = null
        }

        if (data.isNullOrBlank()) {
            data = refreshOp()
            setCacheData(data)
        }

        return data
    }
}