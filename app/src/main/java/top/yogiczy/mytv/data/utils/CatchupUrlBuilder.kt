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
 * {channel} 为频道名；{id} 为 catchup-id / tvg-id。
 */
object CatchupUrlBuilder {
    private val utcFormatter = SimpleDateFormat("yyyyMMddHHmmss", Locale.US).apply {
        timeZone = TimeZone.getTimeZone("UTC")
    }

    fun isSupported(iptv: Iptv): Boolean =
        iptv.catchupType.isNotBlank() || iptv.catchupTemplate.isNotBlank()

    fun build(iptv: Iptv, programme: EpgProgramme): String? {
        val base = iptv.urlList.firstOrNull()?.takeIf { it.isNotBlank() } ?: return null
        val startSec = programme.startAt / 1000
        val endSec = programme.endAt / 1000
        if (startSec <= 0 || endSec <= startSec) return null

        val type = iptv.catchupType.ifBlank { "default" }
        val template = iptv.catchupTemplate

        val raw = when (type.lowercase(Locale.US)) {
            "append" -> template.takeIf { it.isNotBlank() }
                ?: appendQuery(base, "start=$startSec", "end=$endSec")

            "shift" -> template.takeIf { it.isNotBlank() }
                ?: appendQuery(base, "start=$startSec")

            "flussonic" -> template.takeIf { it.isNotBlank() }
                ?: flussonicUrl(base, programme.startAt)

            "xtream" -> template.takeIf { it.isNotBlank() }
                ?: xtreamUrl(base, programme.startAt, iptv)

            else -> template.takeIf { it.isNotBlank() }
                ?: appendQuery(base, "start=$startSec", "end=$endSec")
        }

        return substitute(raw, iptv, programme)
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

        return raw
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
