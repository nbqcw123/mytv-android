package top.yogiczy.mytv.data.repositories.iptv.parser

import top.yogiczy.mytv.data.entities.Iptv
import top.yogiczy.mytv.data.entities.IptvGroup
import top.yogiczy.mytv.data.entities.IptvGroupList
import top.yogiczy.mytv.data.entities.IptvList

/**
 * M3U 直播源解析。
 *
 * 启动性能：大直播源常有几千到上万行，旧实现把整份文本 split 成行数组，
 * 并且每行编译 3 个 Regex + split(",") 分配 List，导致主线程解析耗时数秒。
 * 现在改为 lineSequence 流式遍历 + 零正则属性提取，显著降低启动解析耗时与内存峰值。
 */
class M3uIptvParser : IptvParser {

    override fun isSupport(url: String, data: String): Boolean {
        return data.startsWith("#EXTM3U")
    }

    override suspend fun parse(data: String): IptvGroupList {
        val iptvList = ArrayList<IptvResponseItem>(1024)
        val iterator = data.lineSequence().iterator()
        var currentLine: String? = if (iterator.hasNext()) iterator.next() else null

        while (currentLine != null) {
            val line = currentLine!!
            // 提前读下一行，作为 #EXTINF 对应的播放地址
            currentLine = if (iterator.hasNext()) iterator.next() else null

            if (!line.startsWith("#EXTINF")) continue

            // 名称取最后一个逗号之后的部分，避免 line.split(",") 产生临时 List
            val comma = line.lastIndexOf(',')
            val name = if (comma >= 0) line.substring(comma + 1) else line
            val channelName = attr(line, "tvg-name=\"")?.takeIf { it.isNotEmpty() } ?: name
            val groupName = attr(line, "group-title=\"")?.takeIf { it.isNotEmpty() } ?: "其他"
            val tvgId = attr(line, "tvg-id=\"") ?: ""

            iptvList.add(
                IptvResponseItem(
                    name = name.trim(),
                    channelName = channelName.trim(),
                    groupName = groupName.trim(),
                    tvgId = tvgId.trim(),
                    url = currentLine?.trim() ?: "",
                )
            )
        }

        return IptvGroupList(iptvList.groupBy { it.groupName }.map { groupEntry ->
            IptvGroup(
                name = groupEntry.key,
                iptvList = IptvList(groupEntry.value.groupBy { it.name }.map { nameEntry ->
                    Iptv(
                        name = nameEntry.key,
                        channelName = nameEntry.value.first().channelName,
                        tvgId = nameEntry.value.first().tvgId,
                        urlList = nameEntry.value.map { it.url },
                    )
                })
            )
        })
    }

    /** 提取形如 key="value" 的属性值，无正则、无临时集合分配 */
    private fun attr(line: String, keyWithQuote: String): String? {
        val keyStart = line.indexOf(keyWithQuote)
        if (keyStart < 0) return null
        val valueStart = keyStart + keyWithQuote.length
        val valueEnd = line.indexOf('"', valueStart)
        return if (valueEnd >= valueStart) line.substring(valueStart, valueEnd) else null
    }

    private data class IptvResponseItem(
        val name: String,
        val channelName: String,
        val groupName: String,
        val tvgId: String,
        val url: String,
    )
}
