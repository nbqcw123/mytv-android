package top.yogiczy.mytv.ui.screens.leanback.main.components

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import top.yogiczy.mytv.data.entities.Iptv
import top.yogiczy.mytv.data.entities.IptvGroupList
import top.yogiczy.mytv.data.entities.IptvGroupList.Companion.iptvIdx
import top.yogiczy.mytv.data.entities.IptvGroupList.Companion.iptvList
import top.yogiczy.mytv.data.utils.Constants
import top.yogiczy.mytv.ui.screens.leanback.video.CatchupController
import top.yogiczy.mytv.ui.screens.leanback.video.LeanbackVideoPlayerState
import top.yogiczy.mytv.ui.screens.leanback.video.WebStreamResolver
import top.yogiczy.mytv.ui.screens.leanback.video.rememberLeanbackVideoPlayerState
import top.yogiczy.mytv.ui.utils.SP
import top.yogiczy.mytv.utils.Loggable
import kotlin.math.max

@Stable
class LeanbackMainContentState(
    coroutineScope: CoroutineScope,
    private val videoPlayerState: LeanbackVideoPlayerState,
    private val iptvGroupList: IptvGroupList,
    private val webStreamResolver: WebStreamResolver,
) : Loggable() {
    private var _currentIptv by mutableStateOf(Iptv())
    val currentIptv get() = _currentIptv

    private var _currentIptvUrlIdx by mutableIntStateOf(0)
    val currentIptvUrlIdx get() = _currentIptvUrlIdx

    /** 网页线路解析出的真实 m3u8；非空时由原生播放器接管播放 */
    private var _resolvedStreamUrl by mutableStateOf<String?>(null)
    val resolvedStreamUrl get() = _resolvedStreamUrl

    /**
     * 网页线路正在后台取流中。此时 urlProvider 返回空串，让 VideoScreen 显示黑屏静默，
     * 不渲染会自动播放出声的 HybridWebView，避免"声音先出来、画面后到"。
     * 取流成功交给原生播放器；失败则清除此状态，回退到网页播放作为保底。
     */
    private var _webResolving by mutableStateOf(false)
    val webResolving get() = _webResolving

    private var _isPanelVisible by mutableStateOf(false)
    var isPanelVisible
        get() = _isPanelVisible
        set(value) {
            _isPanelVisible = value
        }

    private var _isSettingsVisible by mutableStateOf(false)
    var isSettingsVisible
        get() = _isSettingsVisible
        set(value) {
            _isSettingsVisible = value
        }

    private var _isTempPanelVisible by mutableStateOf(false)
    var isTempPanelVisible
        get() = _isTempPanelVisible
        set(value) {
            _isTempPanelVisible = value
        }

    private var _isQuickPanelVisible by mutableStateOf(false)
    var isQuickPanelVisible
        get() = _isQuickPanelVisible
        set(value) {
            _isQuickPanelVisible = value
        }

    init {
        CatchupController.register(
            onPlay = { url -> videoPlayerState.prepare(url) },
            onBackToLive = { changeCurrentIptv(_currentIptv, _currentIptvUrlIdx) },
        )

        changeCurrentIptv(iptvGroupList.iptvList.getOrElse(SP.iptvLastIptvIdx) {
            iptvGroupList.firstOrNull()?.iptvList?.firstOrNull() ?: Iptv()
        })

        videoPlayerState.onReady {
            coroutineScope.launch {
                val name = _currentIptv.name
                val urlIdx = _currentIptvUrlIdx
                delay(Constants.UI_TEMP_PANEL_SCREEN_SHOW_DURATION)
                if (name == _currentIptv.name && urlIdx == _currentIptvUrlIdx) {
                    _isTempPanelVisible = false
                }
            }

            // 记忆可播放的域名
            SP.iptvPlayableHostList += getUrlHost(_currentIptv.urlList[_currentIptvUrlIdx])
        }

        videoPlayerState.onError {
            if (_currentIptvUrlIdx < _currentIptv.urlList.size - 1) {
                changeCurrentIptv(_currentIptv, _currentIptvUrlIdx + 1)
            }

            // 从记忆中删除不可播放的域名
            SP.iptvPlayableHostList -= getUrlHost(_currentIptv.urlList[_currentIptvUrlIdx])
        }

        videoPlayerState.onCutoff {
            changeCurrentIptv(_currentIptv, _currentIptvUrlIdx)
        }
    }

    private fun getPrevIptv(): Iptv {
        val currentIndex = iptvGroupList.iptvIdx(_currentIptv)
        return iptvGroupList.iptvList.getOrElse(currentIndex - 1) {
            iptvGroupList.lastOrNull()?.iptvList?.lastOrNull() ?: Iptv()
        }
    }

    private fun getNextIptv(): Iptv {
        val currentIndex = iptvGroupList.iptvIdx(_currentIptv)
        return iptvGroupList.iptvList.getOrElse(currentIndex + 1) {
            iptvGroupList.firstOrNull()?.iptvList?.firstOrNull() ?: Iptv()
        }
    }

    fun changeCurrentIptv(iptv: Iptv, urlIdx: Int? = null) {
        CatchupController.markLive()
        _isPanelVisible = false

        if (iptv == _currentIptv && urlIdx == null) return

        if (iptv == _currentIptv && urlIdx != _currentIptvUrlIdx) {
            SP.iptvPlayableHostList -= getUrlHost(_currentIptv.urlList[_currentIptvUrlIdx])
        }

        _isTempPanelVisible = true

        _currentIptv = iptv
        SP.iptvLastIptvIdx = iptvGroupList.iptvIdx(_currentIptv)

        _currentIptvUrlIdx = if (urlIdx == null) {
            // 优先从记忆中选择可播放的域名
            max(0, _currentIptv.urlList.indexOfFirst {
                SP.iptvPlayableHostList.contains(getUrlHost(it))
            })
        } else {
            (urlIdx + _currentIptv.urlList.size) % _currentIptv.urlList.size
        }

        val url = iptv.urlList[_currentIptvUrlIdx]
        log.d("播放${iptv.name}（${_currentIptvUrlIdx + 1}/${_currentIptv.urlList.size}）: $url")

        if (url.startsWith("webview://")) {
            // 网页版线路：先用隐藏 WebView 静默取真实 m3u8，再交给原生播放器播放。
            // 取流期间显示黑屏（webResolving=true），不渲染会自动出声的网页播放器，
            // 避免"声音先出来、画面后到"；失败才回退到网页播放作为保底。
            videoPlayerState.error = null
            _resolvedStreamUrl = null
            _webResolving = true
            videoPlayerState.pause()
            val marker = "#wvtv="
            val pageUrl = url.removePrefix("webview://").substringBefore(marker)
            val targetIptv = _currentIptv
            val targetIdx = _currentIptvUrlIdx
            webStreamResolver.resolve(pageUrl) { streamUrl ->
                if (_currentIptv != targetIptv || _currentIptvUrlIdx != targetIdx ||
                    _currentIptv.urlList.getOrNull(targetIdx) != url
                ) {
                    log.d("网页线路取流结果被丢弃（频道已切换）")
                    return@resolve
                }
                if (streamUrl != null) {
                    log.d("网页线路取流成功，交给原生播放器: ${streamUrl.take(120)}")
                    _resolvedStreamUrl = streamUrl
                    _webResolving = false
                    videoPlayerState.prepare(streamUrl)
                } else {
                    // 取流失败：清除解析态，回退到网页播放（urlProvider 此时返回 webview://）
                    log.d("网页线路取流失败，回退到网页播放")
                    _resolvedStreamUrl = null
                    _webResolving = false
                }
            }
        } else {
            _resolvedStreamUrl = null
            _webResolving = false
            webStreamResolver.cancel()
            videoPlayerState.prepare(url)
        }
    }

    fun changeCurrentIptvToPrev() {
        changeCurrentIptv(getPrevIptv())
    }

    fun changeCurrentIptvToNext() {
        changeCurrentIptv(getNextIptv())
    }
}

@Composable
fun rememberLeanbackMainContentState(
    coroutineScope: CoroutineScope = rememberCoroutineScope(),
    videoPlayerState: LeanbackVideoPlayerState = rememberLeanbackVideoPlayerState(),
    iptvGroupList: IptvGroupList = IptvGroupList(),
): LeanbackMainContentState {
    val context = LocalContext.current
    return remember {
        LeanbackMainContentState(
            coroutineScope = coroutineScope,
            videoPlayerState = videoPlayerState,
            iptvGroupList = iptvGroupList,
            webStreamResolver = WebStreamResolver(context),
        )
    }
}

private fun getUrlHost(url: String): String {
    return url.split("://").getOrElse(1) { "" }.split("/").firstOrNull() ?: url
}