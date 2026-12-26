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

        // 这些缓存负责保存直播源与其内嵌的 EPG 地址、用户上传内容，
        // 被淘汰会导致「直播源未内嵌节目单」等错误，且无法从网络恢复，必须保留。
        private val PROTECTED_FILES = setOf("iptv.txt", "uploaded_source.m3u", "uploaded_apk.apk")

        private val cacheDir: File
            get() = AppGlobal.cacheDir

        private fun evictIfNeeded() {
            val files = cacheDir.listFiles() ?: return
            var total = files.sumOf { it.length() }
            if (total <= MAX_CACHE_SIZE) return
            // 从最旧的文件开始淘汰，但跳过受保护的关键缓存（如 iptv.txt）。
            // 此前 EPG 大文件写入会触发淘汰并误删 iptv.txt，导致 x-tvg-url 丢失。
            // 单次枚举目录并增量统计剩余大小，避免每删一个文件就重新遍历整个目录。
            val target = MAX_CACHE_SIZE * 0.7
            files.filterNot { it.name in PROTECTED_FILES }
                .sortedBy { it.lastModified() }
                .forEach { file ->
                    if (total <= target) return
                    val size = file.length()
                    if (file.delete()) total -= size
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

    open fun clearCache() {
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