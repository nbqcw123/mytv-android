package top.yogiczy.mytv.data.entities

import androidx.compose.runtime.Immutable

/**
 * 直播源
 */
@Immutable
data class Iptv(
    /**
     * 直播源名称
     */
    val name: String = "",

    /**
     * 频道名称，用于查询节目单
     */
    val channelName: String = "",

    /**
     * M3U 中的 tvg-id，用于精确匹配节目单
     */
    val tvgId: String = "",

    /**
     * catchup 模板类型（default / append / shift / flussonic / xtream）
     */
    val catchupType: String = "",

    /**
     * catchup 地址模板（可含 {start}/{end}/{channel}/{id} 占位符）
     */
    val catchupTemplate: String = "",

    /**
     * xtream 回看使用的频道 id
     */
    val catchupId: String = "",

    /**
     * 播放地址
     */
    val urlList: List<String> = emptyList(),
) {
    companion object {
        val EXAMPLE = Iptv(
            name = "CCTV-1",
            channelName = "cctv1",
            urlList = listOf(
                "http://dbiptv.sn.chinamobile.com/PLTV/88888890/224/3221226231/index.m3u8",
                "http://[2409:8087:5e01:34::20]:6610/ZTE_CMS/00000001000000060000000000000131/index.m3u8?IAS",
            ),
        )
    }
}