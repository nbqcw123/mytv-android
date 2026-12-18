package top.yogiczy.mytv.ui.utils

import android.content.Context
import android.content.SharedPreferences
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import top.yogiczy.mytv.data.utils.Constants

/**
 * 应用配置存储
 */
object SP {
    private const val SP_NAME = "mytv"
    private const val SP_MODE = Context.MODE_PRIVATE
    private lateinit var sp: SharedPreferences

    fun getInstance(context: Context): SharedPreferences =
        context.getSharedPreferences(SP_NAME, SP_MODE)

    fun init(context: Context) {
        sp = getInstance(context)
    }

    // ---- Property Delegates ----
    private fun boolPref(key: String, default: Boolean) = object {
        operator fun getValue(thisRef: Any?, property: kotlin.reflect.KProperty<*>): Boolean =
            sp.getBoolean(key, default)
        operator fun setValue(thisRef: Any?, property: kotlin.reflect.KProperty<*>, value: Boolean) =
            sp.edit().putBoolean(key, value).apply()
    }

    private fun intPref(key: String, default: Int) = object {
        operator fun getValue(thisRef: Any?, property: kotlin.reflect.KProperty<*>): Int =
            sp.getInt(key, default)
        operator fun setValue(thisRef: Any?, property: kotlin.reflect.KProperty<*>, value: Int) =
            sp.edit().putInt(key, value).apply()
    }

    private fun longPref(key: String, default: Long) = object {
        operator fun getValue(thisRef: Any?, property: kotlin.reflect.KProperty<*>): Long =
            sp.getLong(key, default)
        operator fun setValue(thisRef: Any?, property: kotlin.reflect.KProperty<*>, value: Long) =
            sp.edit().putLong(key, value).apply()
    }

    private fun floatPref(key: String, default: Float) = object {
        operator fun getValue(thisRef: Any?, property: kotlin.reflect.KProperty<*>): Float =
            sp.getFloat(key, default)
        operator fun setValue(thisRef: Any?, property: kotlin.reflect.KProperty<*>, value: Float) =
            sp.edit().putFloat(key, value).apply()
    }

    private fun stringPref(key: String, default: String) = object {
        operator fun getValue(thisRef: Any?, property: kotlin.reflect.KProperty<*>): String =
            sp.getString(key, default) ?: default
        operator fun setValue(thisRef: Any?, property: kotlin.reflect.KProperty<*>, value: String) =
            sp.edit().putString(key, value).apply()
    }

    private fun stringSetPref(key: String, default: Set<String>) = object {
        operator fun getValue(thisRef: Any?, property: kotlin.reflect.KProperty<*>): Set<String> =
            sp.getStringSet(key, default) ?: default
        operator fun setValue(thisRef: Any?, property: kotlin.reflect.KProperty<*>, value: Set<String>) =
            sp.edit().putStringSet(key, value).apply()
    }

    /**
     * 有序字符串列表：用 JSON 数组存储，保证遍历顺序 = 插入顺序。
     * 写入时按值去重（保留首次出现位置），新旧条目追加到末尾。
     * 兼容旧版 Set 存储：读到旧数据时迁移为 List。
     */
    private fun orderedStringListPref(key: String) = object {
        operator fun getValue(thisRef: Any?, property: kotlin.reflect.KProperty<*>): List<String> {
            // 注意：旧版本用 putStringSet 存储，若直接 getString 读取同一 key，
            // Android 会抛 ClassCastException（类型不匹配）导致启动闪退。
            // 必须用 runCatching 包住，失败后回退读取旧 Set 并迁移。
            val raw = runCatching { sp.getString(key, null) }.getOrNull()
            if (!raw.isNullOrBlank()) {
                runCatching { Json.decodeFromString<List<String>>(raw) }.getOrNull()
                    ?.let { return it }
            }
            // 兼容旧版 stringSet 存储，迁移为有序 List
            return runCatching { sp.getStringSet(key, null)?.toList() }.getOrNull()
                ?: emptyList()
        }
        operator fun setValue(thisRef: Any?, property: kotlin.reflect.KProperty<*>, value: List<String>) =
            sp.edit().remove(key).putString(key, Json.encodeToString(value.distinct())).apply()
    }

    // ---- Keys ----
    private const val K_APP_BOOT_LAUNCH = "APP_BOOT_LAUNCH"
    private const val K_APP_LAST_LATEST_VERSION = "APP_LAST_LATEST_VERSION"
    private const val K_APP_DEVICE_DISPLAY_TYPE = "APP_DEVICE_DISPLAY_TYPE"
    private const val K_DEBUG_SHOW_FPS = "DEBUG_SHOW_FPS"
    private const val K_DEBUG_SHOW_VIDEO_PLAYER_METADATA = "DEBUG_SHOW_VIDEO_PLAYER_METADATA"
    private const val K_IPTV_LAST_IPTV_IDX = "IPTV_LAST_IPTV_IDX"
    private const val K_IPTV_CHANNEL_CHANGE_FLIP = "IPTV_CHANNEL_CHANGE_FLIP"
    private const val K_IPTV_SOURCE_SIMPLIFY = "IPTV_SOURCE_SIMPLIFY"
    private const val K_IPTV_SOURCE_URL = "IPTV_SOURCE_URL"
    private const val K_IPTV_SOURCE_CACHE_TIME = "IPTV_SOURCE_CACHE_TIME"
    private const val K_IPTV_PLAYABLE_HOST_LIST = "IPTV_PLAYABLE_HOST_LIST"
    private const val K_IPTV_SOURCE_URL_HISTORY_LIST = "IPTV_SOURCE_URL_HISTORY_LIST"
    private const val K_IPTV_HYBRID_MODE = "IPTV_HYBRID_MODE"
    private const val K_IPTV_CHANNEL_NO_SELECT_ENABLE = "IPTV_CHANNEL_NO_SELECT_ENABLE"
    private const val K_IPTV_CHANNEL_FAVORITE_ENABLE = "IPTV_CHANNEL_FAVORITE_ENABLE"
    private const val K_IPTV_CHANNEL_FAVORITE_LIST_VISIBLE = "IPTV_CHANNEL_FAVORITE_LIST_VISIBLE"
    private const val K_IPTV_CHANNEL_FAVORITE_LIST = "IPTV_CHANNEL_FAVORITE_LIST"
    private const val K_EPG_ENABLE = "EPG_ENABLE"
    private const val K_EPG_USE_EMBEDDED = "EPG_USE_EMBEDDED"
    private const val K_EPG_XML_URL = "EPG_XML_URL"
    private const val K_EPG_REFRESH_TIME_THRESHOLD = "EPG_REFRESH_TIME_THRESHOLD"
    private const val K_EPG_XML_URL_HISTORY_LIST = "EPG_XML_URL_HISTORY_LIST"
    private const val K_EPG_CATCHUP_ENABLE = "EPG_CATCHUP_ENABLE"
    private const val K_EPG_DISCOVERED_URL = "EPG_DISCOVERED_URL"
    private const val K_UI_SHOW_EPG_PROGRAMME_PROGRESS = "UI_SHOW_EPG_PROGRAMME_PROGRESS"
    private const val K_UI_USE_CLASSIC_PANEL_SCREEN = "UI_USE_CLASSIC_PANEL_SCREEN"
    private const val K_UI_DENSITY_SCALE_RATIO = "UI_DENSITY_SCALE_RATIO"
    private const val K_UI_FONT_SCALE_RATIO = "UI_FONT_SCALE_RATIO"
    private const val K_UI_TIME_SHOW_MODE = "UI_TIME_SHOW_MODE"
    private const val K_UI_PIP_MODE = "UI_PIP_MODE"
    private const val K_UPDATE_FORCE_REMIND = "UPDATE_FORCE_REMIND"
    private const val K_VIDEO_PLAYER_USER_AGENT = "VIDEO_PLAYER_USER_AGENT"
    private const val K_VIDEO_PLAYER_LOAD_TIMEOUT = "VIDEO_PLAYER_LOAD_TIMEOUT"
    private const val K_VIDEO_PLAYER_ASPECT_RATIO = "VIDEO_PLAYER_ASPECT_RATIO"
    private const val K_VIDEO_PLAYER_DECODER_MODE = "VIDEO_PLAYER_DECODER_MODE"
    private const val K_VIDEO_PLAYER_AUDIO_PASSTHROUGH = "VIDEO_PLAYER_AUDIO_PASSTHROUGH"
    private const val K_VIDEO_PLAYER_AUTO_FRAME_RATE = "VIDEO_PLAYER_AUTO_FRAME_RATE"
    private const val K_VIDEO_PLAYER_RTSP_FORCE_TCP = "VIDEO_PLAYER_RTSP_FORCE_TCP"
    private const val K_VIDEO_PLAYER_RTSP_TCP_TIMEOUT = "VIDEO_PLAYER_RTSP_TCP_TIMEOUT"

    // ---- Properties ----
    var appBootLaunch: Boolean by boolPref(K_APP_BOOT_LAUNCH, false)
    var appLastLatestVersion: String by stringPref(K_APP_LAST_LATEST_VERSION, "")
    var appDeviceDisplayType: AppDeviceDisplayType
        get() = when (sp.getInt(K_APP_DEVICE_DISPLAY_TYPE, AppDeviceDisplayType.LEANBACK.value)) {
            AppDeviceDisplayType.PAD.value -> AppDeviceDisplayType.PAD
            // MOBILE(手机)模式已移除：旧版本存下的手机模式值统一回退到 TV，避免进入空壳页
            else -> AppDeviceDisplayType.LEANBACK
        }
        set(value) = sp.edit().putInt(K_APP_DEVICE_DISPLAY_TYPE, value.value).apply()
    var debugShowFps: Boolean by boolPref(K_DEBUG_SHOW_FPS, false)
    var debugShowVideoPlayerMetadata: Boolean by boolPref(K_DEBUG_SHOW_VIDEO_PLAYER_METADATA, false)
    var iptvLastIptvIdx: Int by intPref(K_IPTV_LAST_IPTV_IDX, 0)
    var iptvChannelChangeFlip: Boolean by boolPref(K_IPTV_CHANNEL_CHANGE_FLIP, false)
    var iptvSourceSimplify: Boolean by boolPref(K_IPTV_SOURCE_SIMPLIFY, false)
    var iptvSourceUrl: String by stringPref(K_IPTV_SOURCE_URL, Constants.IPTV_SOURCE_URL)
    var iptvSourceCacheTime: Long by longPref(K_IPTV_SOURCE_CACHE_TIME, Constants.IPTV_SOURCE_CACHE_TIME)
    var iptvPlayableHostList: Set<String> by stringSetPref(K_IPTV_PLAYABLE_HOST_LIST, emptySet())
    var iptvSourceUrlHistoryList: List<String> by orderedStringListPref(K_IPTV_SOURCE_URL_HISTORY_LIST)
    var iptvHybridMode: IptvHybridMode
        get() = enumValues<IptvHybridMode>()
            .firstOrNull { it.value == sp.getInt(K_IPTV_HYBRID_MODE, IptvHybridMode.AUTO.value) }
            ?: IptvHybridMode.AUTO
        set(value) = sp.edit().putInt(K_IPTV_HYBRID_MODE, value.value).apply()
    var iptvChannelNoSelectEnable: Boolean by boolPref(K_IPTV_CHANNEL_NO_SELECT_ENABLE, true)
    var iptvChannelFavoriteEnable: Boolean by boolPref(K_IPTV_CHANNEL_FAVORITE_ENABLE, true)
    var iptvChannelFavoriteListVisible: Boolean by boolPref(K_IPTV_CHANNEL_FAVORITE_LIST_VISIBLE, false)
    var iptvChannelFavoriteList: Set<String> by stringSetPref(K_IPTV_CHANNEL_FAVORITE_LIST, emptySet())
    var epgEnable: Boolean by boolPref(K_EPG_ENABLE, true)
    var epgUseEmbedded: Boolean by boolPref(K_EPG_USE_EMBEDDED, true)
    var epgXmlUrl: String by stringPref(K_EPG_XML_URL, Constants.EPG_XML_URL)
    var epgRefreshTimeThreshold: Int by intPref(K_EPG_REFRESH_TIME_THRESHOLD, Constants.EPG_REFRESH_TIME_THRESHOLD)
    var epgXmlUrlHistoryList: List<String> by orderedStringListPref(K_EPG_XML_URL_HISTORY_LIST)
    var epgCatchupEnable: Boolean by boolPref(K_EPG_CATCHUP_ENABLE, true)

    /** 从直播源解析出的 x-tvg-url，持久化保存，避免缓存文件被淘汰后丢失 */
    var epgDiscoveredUrl: String by stringPref(K_EPG_DISCOVERED_URL, "")
    var uiShowEpgProgrammeProgress: Boolean by boolPref(K_UI_SHOW_EPG_PROGRAMME_PROGRESS, true)
    var uiUseClassicPanelScreen: Boolean by boolPref(K_UI_USE_CLASSIC_PANEL_SCREEN, false)
    var uiDensityScaleRatio: Float by floatPref(K_UI_DENSITY_SCALE_RATIO, 1f)
    var uiFontScaleRatio: Float by floatPref(K_UI_FONT_SCALE_RATIO, 1f)
    var uiTimeShowMode: UiTimeShowMode
        get() = enumValues<UiTimeShowMode>()
            .firstOrNull { it.value == sp.getInt(K_UI_TIME_SHOW_MODE, UiTimeShowMode.ALWAYS.value) }
            ?: UiTimeShowMode.ALWAYS
        set(value) = sp.edit().putInt(K_UI_TIME_SHOW_MODE, value.value).apply()
    var uiPipMode: Boolean by boolPref(K_UI_PIP_MODE, false)
    var updateForceRemind: Boolean by boolPref(K_UPDATE_FORCE_REMIND, false)
    var videoPlayerUserAgent: String by stringPref(K_VIDEO_PLAYER_USER_AGENT, Constants.VIDEO_PLAYER_USER_AGENT)
    var videoPlayerLoadTimeout: Long by longPref(K_VIDEO_PLAYER_LOAD_TIMEOUT, Constants.VIDEO_PLAYER_LOAD_TIMEOUT)
    var videoPlayerAspectRatio: VideoPlayerAspectRatio
        get() = enumValues<VideoPlayerAspectRatio>()
            .firstOrNull { it.value == sp.getInt(K_VIDEO_PLAYER_ASPECT_RATIO, VideoPlayerAspectRatio.ORIGINAL.value) }
            ?: VideoPlayerAspectRatio.ORIGINAL
        set(value) = sp.edit().putInt(K_VIDEO_PLAYER_ASPECT_RATIO, value.value).apply()

    var videoPlayerDecoderMode: VideoPlayerDecoderMode
        get() = enumValues<VideoPlayerDecoderMode>()
            .firstOrNull { it.value == sp.getInt(K_VIDEO_PLAYER_DECODER_MODE, VideoPlayerDecoderMode.AUTO.value) }
            ?: VideoPlayerDecoderMode.AUTO
        set(value) = sp.edit().putInt(K_VIDEO_PLAYER_DECODER_MODE, value.value).apply()
    var videoPlayerAudioPassthrough: Boolean by boolPref(K_VIDEO_PLAYER_AUDIO_PASSTHROUGH, false)
    var videoPlayerAutoFrameRate: Boolean by boolPref(K_VIDEO_PLAYER_AUTO_FRAME_RATE, false)
    var videoPlayerRtspForceTcp: Boolean by boolPref(K_VIDEO_PLAYER_RTSP_FORCE_TCP, false)
    var videoPlayerRtspTcpTimeout: Long by longPref(K_VIDEO_PLAYER_RTSP_TCP_TIMEOUT, 4000L)

    // ---- Enum helpers ----
    interface EnumWithValue {
        val value: Int
    }

    enum class UiTimeShowMode(override val value: Int) : EnumWithValue {
        HIDDEN(0), ALWAYS(1), EVERY_HOUR(2), HALF_HOUR(3);
    }

    enum class AppDeviceDisplayType(override val value: Int) : EnumWithValue {
        LEANBACK(0), MOBILE(1), PAD(2);
    }

    enum class VideoPlayerAspectRatio(override val value: Int) : EnumWithValue {
        ORIGINAL(0), SIXTEEN_NINE(1), FOUR_THREE(2), AUTO(3);
    }

    enum class VideoPlayerDecoderMode(override val value: Int) : EnumWithValue {
        AUTO(0), HARDWARE(1), SOFTWARE(2);
    }

    /** 混合模式：是否调用央视网/央视频网页版线路 */
    enum class IptvHybridMode(override val value: Int, val label: String) : EnumWithValue {
        OFF(0, "关闭"),
        AUTO(1, "自动"),
        ON(2, "开启"),
    }
}