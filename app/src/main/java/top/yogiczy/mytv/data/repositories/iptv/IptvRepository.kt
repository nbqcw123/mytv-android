package top.yogiczy.mytv.data.repositories.iptv

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import top.yogiczy.mytv.data.entities.Iptv
import top.yogiczy.mytv.data.entities.IptvGroup
import top.yogiczy.mytv.data.entities.IptvGroupList
import top.yogiczy.mytv.data.entities.IptvList
import top.yogiczy.mytv.data.repositories.FileCacheRepository
import top.yogiczy.mytv.data.repositories.iptv.parser.IptvParser
import top.yogiczy.mytv.data.utils.IptvHybrid
import top.yogiczy.mytv.ui.utils.SP
import top.yogiczy.mytv.utils.Logger

/**
 * 直播源获取
 */
class IptvRepository : FileCacheRepository("iptv.txt") {
    private val log = Logger.create(javaClass.simpleName)

    companion object {
        private val httpClient = OkHttpClient.Builder()
            .connectTimeout(15, java.util.concurrent.TimeUnit.SECONDS)
            .readTimeout(15, java.util.concurrent.TimeUnit.SECONDS)
            .writeTimeout(15, java.util.concurrent.TimeUnit.SECONDS)
            .build()
    }

    /**
     * 获取远程直播源数据
     */
    private suspend fun fetchSource(sourceUrl: String) = withContext(Dispatchers.IO) {
        log.d("获取远程直播源: $sourceUrl")

        // WebUI 上传的本地源：local:文件名，只从应用缓存目录读取
        if (sourceUrl.startsWith("local:", ignoreCase = true)) {
            val fileName = sourceUrl.removePrefix("local:")
            require(fileName.isNotBlank() && !fileName.contains("/") && !fileName.contains("\\")) {
                "非法的本地源文件名"
            }
            val localFile = java.io.File(top.yogiczy.mytv.AppGlobal.cacheDir, fileName)
            return@withContext localFile.readText()
        }

        val request = Request.Builder().url(sourceUrl).build()

        try {
            with(httpClient.newCall(request).execute()) {
                if (!isSuccessful) {
                    throw Exception("获取远程直播源失败: $code")
                }

                return@with body!!.string()
            }
        } catch (ex: Exception) {
            log.e("获取远程直播源失败", ex)
            throw Exception("获取远程直播源失败，请检查网络连接", ex)
        }
    }

    /**
     * 从已缓存的 M3U 首行读取 x-tvg-url，作为 EPG 备用地址。
     * 不触发网络请求，只读缓存。
     */
    suspend fun discoverEpgUrl(): String? = withContext(Dispatchers.IO) {
        val data = runCatching { getCacheData() }.getOrNull() ?: return@withContext null
        Regex("x-tvg-url=\"([^\"]+)\"")
            .find(data.lineSequence().firstOrNull { it.startsWith("#EXTM3U") } ?: "")
            ?.groupValues?.get(1)
            ?.takeIf { it.startsWith("http", ignoreCase = true) }
    }

    /**
     * 简化规则
     */
    private fun simplifyTest(group: IptvGroup, iptv: Iptv): Boolean {
        return iptv.name.lowercase().startsWith("cctv") || iptv.name.endsWith("卫视")
    }

    /**
     * 按混合模式给频道附加央视网/央视频网页线路。
     * 自动：追加到线路末尾（源线路全部失败时才会用到）；
     * 开启：插到线路最前，优先使用网页版；
     * 关闭：保持原样。
     */
    private fun applyHybridMode(groupList: IptvGroupList): IptvGroupList {
        val mode = SP.iptvHybridMode
        if (mode == SP.IptvHybridMode.OFF) return groupList

        return IptvGroupList(groupList.map { group ->
            group.copy(
                iptvList = IptvList(group.iptvList.map { iptv ->
                    val hybridUrls = IptvHybrid
                        .urlsFor(iptv.channelName.ifBlank { iptv.name })
                        .filterNot { iptv.urlList.contains(it) }
                    if (hybridUrls.isEmpty()) iptv
                    else iptv.copy(
                        urlList = if (mode == SP.IptvHybridMode.ON) hybridUrls + iptv.urlList
                        else iptv.urlList + hybridUrls
                    )
                })
            )
        })
    }

    /**
     * 获取直播源分组列表
     */
    suspend fun getIptvGroupList(
        sourceUrl: String,
        cacheTime: Long,
        simplify: Boolean = false,
    ): IptvGroupList {
        try {
            val sourceData = getOrRefresh(cacheTime) {
                fetchSource(sourceUrl)
            }

            val parser = IptvParser.instances.first { it.isSupport(sourceUrl, sourceData) }
            val groupList = parser.parse(sourceData)
            log.i("解析直播源完成：${groupList.size}个分组，${groupList.flatMap { it.iptvList }.size}个频道")

            if (simplify) {
                return applyHybridMode(IptvGroupList(groupList.map { group ->
                    IptvGroup(
                        name = group.name, iptvList = IptvList(group.iptvList.filter { iptv ->
                            simplifyTest(group, iptv)
                        })
                    )
                }.filter { it.iptvList.isNotEmpty() }))
            }

            return applyHybridMode(groupList)
        } catch (ex: Exception) {
            log.e("获取直播源失败", ex)
            throw Exception(ex)
        }
    }
}