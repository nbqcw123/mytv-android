package top.yogiczy.mytv.data.utils

import top.yogiczy.mytv.data.entities.EpgProgramme
import top.yogiczy.mytv.data.entities.Iptv
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * M3U catchup（回看）地址生成。
 *
 * 支持 playlist 里常见的 default / append / shift / flussonic / xtream 五种写法，
 * 以及 catchup-source 自定义模板。占位符：
 * {start} {end} 为 Unix 秒；{start_utc} {end_utc} 为 yyyyMMddHHmmss（UTC）；
 * ${(b)格式} ${(e)格式} 为本地时区的节目开始/结束时间（咪咕/TVBox 常用，如 ${(b)yyyyMMddHHmmss}）；
 * {channel} 为频道名；{id} 为 catchup-id / tvg-id。
 */
object CatchupUrlBuilder {
    private val utcFormatter = SimpleDateFormat("yyyyMMddHHmmss", Locale.US).apply {
        timeZone = TimeZone.getTimeZone("UTC")
    }

    /** TVBox / 咪咕标准占位符：${(b)yyyyMMddHHmmss} / ${(e)HH:mm:ss} */
    private val tvboxPlaceholder = Regex("\\$\\{\\((b|e)\\)([^}]+)\\}", RegexOption.IGNORE_CASE)

    /** 带 scheme 的绝对地址（http/https/rtsp/rtmp 等），直接用作回看地址，不拼到直播源后面 */
    private val absoluteUrlPattern = Regex("^[a-zA-Z][a-zA-Z0-9+.-]*://")

    /** none / false / 0 表示明确不支持回看，不能仅凭字符串非空判断 */
    private val unsupportedTypes = setOf("none", "false", "0", "off", "no")

    fun isSupported(iptv: Iptv): Boolean {
        if (iptv.catchupTemplate.isNotBlank()) return true
        val type = iptv.catchupType.trim().lowercase(Locale.US)
        return type.isNotBlank() && type !in unsupportedTypes
    }

    fun build(iptv: Iptv, programme: EpgProgramme): String? {
        val base = iptv.urlList.firstOrNull()?.takeIf { it.isNotBlank() } ?: return null
        val startSec = programme.startAt / 1000
        val endSec = programme.endAt / 1000
        if (startSec <= 0 || endSec <= startSec) return null

        val type = iptv.catchupType.ifBlank { "default" }
        val template = iptv.catchupTemplate

        // 有自定义模板时优先用模板，并把相对模板（?... / &...）拼到直播源基础地址上；
        // 没有模板才按 catchup 类型套用内置规则。
        val raw = if (template.isNotBlank()) {
            resolveTemplate(template, base)
        } else {
            when (type.lowercase(Locale.US)) {
                "append" -> appendQuery(base, "start=$startSec", "end=$endSec")
                "shift" -> appendQuery(base, "start=$startSec")
                "flussonic" -> flussonicUrl(base, programme.startAt)
                "xtream" -> xtreamUrl(base, programme.startAt, iptv)
                else -> appendQuery(base, "start=$startSec", "end=$endSec")
            }
        }

        return substitute(raw, iptv, programme)
    }

    /**
     * 模板为完整 URL（http/https/rtsp/rtmp 等 scheme://）时直接用；
     * 为相对查询串（?... / &...）时拼到基础地址；其它相对路径也拼到基础地址去掉查询串后的部分。
     */
    private fun resolveTemplate(template: String, base: String): String {
        val t = template.trim()
        if (absoluteUrlPattern.containsMatchIn(t)) return t
        return when {
            t.startsWith("?") -> base + if (base.contains('?')) "&${t.removePrefix("?")}" else t
            t.startsWith("&") -> base + t
            else -> base.substringBefore('?') + if (t.startsWith("/")) t else "/$t"
        }
    }

    private fun appendQuery(url: String, vararg pairs: String): String {
        val separator = if (url.contains('?')) '&' else '?'
        return url + separator + pairs.joinToString("&")
    }

    private fun flussonicUrl(url: String, startMs: Long): String {
        val stamp = synchronized(utcFormatter) { utcFormatter.format(Date(startMs)) }
        val withoutQuery = url.substringBefore('?')
        return if (withoutQuery.contains("/start-", ignoreCase = true)) {
            url.replace(Regex("/start-[0-9]+"), "/start-$stamp")
        } else {
            withoutQuery.replace(Regex("index\\.m3u8$", RegexOption.IGNORE_CASE), "start-$stamp.m3u8")
        }
    }

    private fun xtreamUrl(url: String, startMs: Long, iptv: Iptv): String {
        val stamp = synchronized(utcFormatter) { utcFormatter.format(Date(startMs)) }
        val id = iptv.catchupId.ifBlank { iptv.tvgId.ifBlank { iptv.channelName } }
        return url.replace("/live/", "/timeshift/")
            .trimEnd('/') + "/$stamp/$id.ts"
    }

    /** 本地时区格式化节目时间（咪咕/TVBox 占位符按本地时区，如北京时间） */
    private fun formatLocal(pattern: String, timeMs: Long): String = try {
        SimpleDateFormat(pattern, Locale.getDefault()).format(Date(timeMs))
    } catch (_: Exception) {
        ""
    }

    private fun substitute(
        raw: String,
        iptv: Iptv,
        programme: EpgProgramme,
    ): String {
        val startSec = programme.startAt / 1000
        val endSec = programme.endAt / 1000
        val startUtc = synchronized(utcFormatter) { utcFormatter.format(Date(programme.startAt)) }
        val endUtc = synchronized(utcFormatter) { utcFormatter.format(Date(programme.endAt)) }
        val id = iptv.catchupId.ifBlank { iptv.tvgId.ifBlank { iptv.channelName } }

        // 先替换 ${(b)格式} / ${(e)格式}（本地时区），注意要在普通占位符之前，避免花括号被误处理
        val withTvbox = tvboxPlaceholder.replace(raw) { match ->
            val isBegin = match.groupValues[1].equals("b", ignoreCase = true)
            formatLocal(match.groupValues[2], if (isBegin) programme.startAt else programme.endAt)
        }

        return withTvbox
            .replace("{start_utc}", startUtc)
            .replace("{end_utc}", endUtc)
            .replace("{start}", startSec.toString())
            .replace("{end}", endSec.toString())
            .replace("{channel}", iptv.channelName)
            .replace("{name}", iptv.name)
            .replace("{id}", id)
            .replace("{url}", iptv.urlList.firstOrNull() ?: "")
    }
}
