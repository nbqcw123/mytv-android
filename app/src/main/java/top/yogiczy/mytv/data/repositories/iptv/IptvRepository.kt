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

        private val TVG_URL_REGEX = Regex(
            "x-tvg-url\\s*=\\s*(?:\"([^\"]+)\"|'([^']+)'|([^\\s,}\"']+))",
            RegexOption.IGNORE_CASE,
        )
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
     * 从直播源原始文本头部解析 x-tvg-url。
     * 兼容 M3U 首行参数、注释行与 tvbox 配置中的 x-tvg-url，支持单引号/双引号/无引号。
     */
    private fun parseEpgUrl(data: String): String? {
        // 只扫描头部（前 50 行），避免整份源全文匹配到无关内容
        val head = data.lineSequence().take(50).joinToString("\n")
        return TVG_URL_REGEX.findAll(head)
            .mapNotNull { it.groupValues[1].ifBlank { it.groupValues[2] }.ifBlank { it.groupValues[3] } }
            .firstOrNull { it.startsWith("http", ignoreCase = true) }
    }

    /**
     * 获取直播源内嵌的 EPG 地址，作为 EPG 备用地址。
     * 优先读持久化保存的值（不受缓存文件淘汰影响），为空时回退读取缓存文件。
     */
    suspend fun discoverEpgUrl(): String? = withContext(Dispatchers.IO) {
        val persisted = runCatching { SP.epgDiscoveredUrl }.getOrDefault("")
        persisted.takeIf { it.isNotBlank() }
            ?: runCatching { getCacheData() }.getOrNull()?.let { parseEpgUrl(it) }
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
    ): IptvGroupList = withContext(Dispatchers.IO) {
        // 读取缓存、解析 M3U、附加网页线路全部放在 IO 线程，避免阻塞主线程导致启动卡顿
        try {
            val sourceData = getOrRefresh(cacheTime) {
                fetchSource(sourceUrl)
            }

            // 持久化直播源内嵌的 EPG 地址：即使 iptv.txt 缓存被 EPG 下载挤掉，
            // 设置页与 EPG 加载仍能拿到正确的 x-tvg-url。切源时会同步刷新此值。
            runCatching { SP.epgDiscoveredUrl = parseEpgUrl(sourceData).orEmpty() }

            val parser = IptvParser.instances.first { it.isSupport(sourceUrl, sourceData) }
            val groupList = parser.parse(sourceData)
            log.i("解析直播源完成：${groupList.size}个分组，${groupList.flatMap { it.iptvList }.size}个频道")

            val result = if (simplify) {
                IptvGroupList(groupList.map { group ->
                    IptvGroup(
                        name = group.name, iptvList = IptvList(group.iptvList.filter { iptv ->
                            simplifyTest(group, iptv)
                        })
                    )
                }.filter { it.iptvList.isNotEmpty() })
            } else {
                groupList
            }

            applyHybridMode(result)
        } catch (ex: Exception) {
            log.e("获取直播源失败", ex)
            throw Exception(ex)
        }
    }
}