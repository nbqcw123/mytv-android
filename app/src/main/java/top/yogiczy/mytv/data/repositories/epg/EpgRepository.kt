package top.yogiczy.mytv.data.repositories.epg

import android.util.Xml
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import org.xmlpull.v1.XmlPullParser
import top.yogiczy.mytv.AppGlobal
import top.yogiczy.mytv.data.entities.Epg
import top.yogiczy.mytv.data.entities.EpgList
import top.yogiczy.mytv.data.entities.EpgProgramme
import top.yogiczy.mytv.data.entities.EpgProgrammeList
import top.yogiczy.mytv.data.repositories.FileCacheRepository
import top.yogiczy.mytv.utils.Logger
import java.io.File
import java.io.InputStream
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit
import java.util.zip.GZIPInputStream

/**
 * 节目单获取。
 *
 * - XML 边下载边落盘，解析时用 InputStream 流式读取，不把几十 MB XML 整个塞进内存；
 * - 解析结果按 channel id 建索引，单个节目追加到 MutableList，避免旧实现每条节目 copy 整个列表的 O(n²)；
 * - 支持多个 EPG 地址按序降级（M3U 里 x-tvg-url 可作为备用源）。
 */
class EpgRepository : FileCacheRepository("epg.json") {
    private val log = Logger.create(javaClass.simpleName)

    companion object {
        private const val MAX_PROGRAMMES_PER_CHANNEL = 2000
        /** 后台写 JSON 缓存，不阻塞节目单解析结果与界面更新 */
        private val CACHE_WRITE_SCOPE = CoroutineScope(Dispatchers.IO + SupervisorJob())
        private val TIME_FORMAT_LOCK = Any()
        private val timeFormat = SimpleDateFormat("yyyyMMddHHmmss Z", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
            isLenient = false
        }

        /** XMLTV 时间形如 20260615120000 +0800，SimpleDateFormat 可直接解析，无需 java.time（API 26） */
        private fun parseTime(value: String?): Long {
            if (value == null || value.length < 14) return 0L
            return synchronized(TIME_FORMAT_LOCK) {
                try {
                    timeFormat.parse(value)?.time ?: 0L
                } catch (_: Exception) {
                    0L
                }
            }
        }
    }

    /**
     * 流式解析节目单 XML，返回按 channel id 索引的结果。
     */
    private fun parseFromXml(
        input: InputStream,
        filteredChannels: Set<String>,
    ): EpgList {
        val parser: XmlPullParser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        parser.setInput(input, null)

        // 第一遍只需要频道白名单， programme 在读到时才判断，因此单遍即可完成
        val acceptedIds = HashSet<String>()
        val channelNames = HashMap<String, String>()
        val programmesByChannel = HashMap<String, MutableList<EpgProgramme>>()

        var eventType = parser.eventType
        while (eventType != XmlPullParser.END_DOCUMENT) {
            if (eventType == XmlPullParser.START_TAG) {
                when (parser.name) {
                    "channel" -> {
                        val id = parser.getAttributeValue(null, "id")
                        val name = runCatching {
                            parser.nextTag()
                            parser.nextText().trim()
                        }.getOrDefault("")

                        if (id != null
                            && (filteredChannels.isEmpty()
                                || filteredChannels.contains(id)
                                || filteredChannels.contains(name))
                        ) {
                            acceptedIds.add(id)
                            channelNames[id] = name
                        }
                    }

                    "programme" -> {
                        val channelId = parser.getAttributeValue(null, "channel")
                        if (channelId != null && acceptedIds.contains(channelId)) {
                            val startAt = parseTime(parser.getAttributeValue(null, "start"))
                            val endAt = parseTime(parser.getAttributeValue(null, "stop"))
                            val title = runCatching {
                                parser.nextTag()
                                parser.nextText().trim()
                            }.getOrDefault("")

                            if (startAt > 0L && endAt > startAt) {
                                val list = programmesByChannel.getOrPut(channelId) { ArrayList() }
                                if (list.size < MAX_PROGRAMMES_PER_CHANNEL) {
                                    list.add(EpgProgramme(startAt, endAt, title))
                                }
                            }
                        }
                    }
                }
            }
            eventType = parser.next()
        }

        val epgList = acceptedIds.mapNotNull { id ->
            val programmes = programmesByChannel[id] ?: return@mapNotNull null
            programmes.sortBy { it.startAt }
            Epg(channel = channelNames[id]?.takeIf { it.isNotBlank() } ?: id,
                id = id,
                programmes = EpgProgrammeList(programmes))
        }

        log.i("解析节目单完成：${epgList.size} 个频道，${epgList.sumOf { it.programmes.size }} 条节目")
        return EpgList(epgList)
    }

    /**
     * 获取节目单。urls 按优先级排列，前一个失败会自动尝试下一个。
     */
    suspend fun getEpgList(
        urls: List<String>,
        filteredChannels: List<String> = emptyList(),
        refreshTimeThreshold: Int,
    ): EpgList = withContext(Dispatchers.IO) {
        // 使用 IO 调度器而不是 Default：EPG 解析与界面渲染不争抢 Default 线程池，首屏更流畅
        val candidates = (urls.filter { it.isNotBlank() }.distinct()).ifEmpty { listOf("") }
        val ids = filteredChannels.toHashSet()
        val allowRefresh = Calendar.getInstance().get(Calendar.HOUR_OF_DAY) >= refreshTimeThreshold
        var lastError: Exception? = null

        for (url in candidates) {
            try {
                val file = EpgXmlCache(url).getOrDownload(allowRefresh)
                file.inputStream().buffered().use { stream ->
                    val epgList = parseFromXml(stream, ids)
                    if (epgList.isNotEmpty()) {
                        // 保留原有 JSON 缓存格式供设置页/诊断使用；序列化大 JSON 放到后台，
                        // 不阻塞节目单呈现与界面更新
                        val epgListValue = epgList.value
                        CACHE_WRITE_SCOPE.launch {
                            runCatching { setCacheData(Json.encodeToString(epgListValue)) }
                        }
                        SP_EPG_LAST_URL = url
                        return@withContext epgList
                    }
                }
            } catch (ex: Exception) {
                lastError = ex
                log.e("节目单源不可用: $url", ex)
            }
        }

        // 全部远程源失败时退回到上一次成功解析的 JSON 缓存
        val cached = runCatching { getCacheData() }.getOrNull()
        if (!cached.isNullOrBlank()) {
            log.w("所有节目单源均失败，使用本地缓存")
            return@withContext runCatching {
                EpgList(Json.decodeFromString<List<Epg>>(cached))
            }.getOrDefault(EpgList())
        }

        throw lastError ?: Exception("获取节目单失败")
    }

    /** 兼容旧调用 */
    suspend fun getEpgList(
        xmlUrl: String,
        filteredChannels: List<String> = emptyList(),
        refreshTimeThreshold: Int,
    ): EpgList = getEpgList(listOf(xmlUrl), filteredChannels, refreshTimeThreshold)

    @Volatile
    private var SP_EPG_LAST_URL: String = ""

    fun lastUsedUrl(): String = SP_EPG_LAST_URL

    /**
     * 清除节目单缓存：同时删除解析结果的 epg.json 与下载落盘的 epg_*.xml。
     * 此前只删 epg.json，真正的 XML 下载缓存仍在，清缓存后并不会重新下载。
     */
    override fun clearCache() {
        super.clearCache()
        runCatching {
            AppGlobal.cacheDir.listFiles()
                ?.filter { it.name.startsWith("epg_") && it.name.contains(".xml") }
                ?.forEach { it.delete() }
        }
    }

    /** 单个 EPG 地址的下载缓存，直接落盘，不经过 String 中转 */
    private class EpgXmlCache(private val url: String) {
        companion object {
            // 复用连接池与线程池，避免每个候选 EPG 地址都新建 OkHttpClient
            private val CLIENT = OkHttpClient.Builder()
                .connectTimeout(30, TimeUnit.SECONDS)
                .readTimeout(30, TimeUnit.SECONDS)
                .build()
        }

        private val log = Logger.create("EpgXmlCache")
        private val file = File(AppGlobal.cacheDir, "epg_${url.hashCode()}.xml")

        suspend fun getOrDownload(allowRefresh: Boolean): File = withContext(Dispatchers.IO) {
            // 没有缓存文件时必须下载，不受刷新时间阈值限制：
            // 否则凌晨清缓存后（阈值未到）会被判定为「尚未缓存」直接失败，要等到阈值时间后才拉取。
            // allowRefresh 只决定已有缓存是否过期重下。
            val exists = file.exists()
            val expired = !exists || (allowRefresh &&
                System.currentTimeMillis() - file.lastModified() > 6 * 60 * 60 * 1000L)
            if (!expired) return@withContext file

            log.d("下载节目单: ${url.ifBlank { "(空地址，跳过远程)" }}")
            if (url.isBlank()) throw Exception("未配置节目单地址")

            val request = Request.Builder().url(url).build()
            CLIENT.newCall(request).execute().use { response ->
                if (!response.isSuccessful) throw Exception("获取节目单失败: ${response.code}")

                val body = response.body ?: throw Exception("节目单响应为空")
                val source: InputStream = if (url.endsWith(".gz", ignoreCase = true)) {
                    GZIPInputStream(body.byteStream())
                } else {
                    body.byteStream()
                }

                val tmp = File(file.parentFile, "${file.name}.tmp")
                source.use { input ->
                    tmp.outputStream().buffered().use { output -> input.copyTo(output) }
                }
                if (!tmp.renameTo(file)) {
                    tmp.copyTo(file, overwrite = true)
                    tmp.delete()
                }
            }
            file
        }
    }
}
