package top.yogiczy.mytv.ui.screens.leanback.main

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.retry
import kotlinx.coroutines.flow.retryWhen
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import top.yogiczy.mytv.data.entities.EpgList
import top.yogiczy.mytv.data.entities.IptvGroupList
import top.yogiczy.mytv.data.entities.IptvGroupList.Companion.iptvList
import top.yogiczy.mytv.data.repositories.epg.EpgRepository
import top.yogiczy.mytv.data.repositories.iptv.IptvRepository
import top.yogiczy.mytv.data.utils.Constants
import top.yogiczy.mytv.ui.utils.SP

class LeanbackMainViewModel : ViewModel() {
    private val iptvRepository = IptvRepository()
    private val epgRepository = EpgRepository()

    private val _uiState = MutableStateFlow<LeanbackMainUiState>(LeanbackMainUiState.Loading())
    val uiState: StateFlow<LeanbackMainUiState> = _uiState.asStateFlow()

    private var loadJob: Job? = null

    init {
        reload()
    }

    /**
     * 重新加载直播源与节目单。
     * 清除缓存后调用可立即重新拉取，而不需要重启应用。
     */
    fun reload() {
        loadJob?.cancel()
        _uiState.value = LeanbackMainUiState.Loading()
        loadJob = viewModelScope.launch {
            refreshIptv()
            refreshEpg()
        }
    }

    private suspend fun refreshIptv() {
        flow {
            emit(
                iptvRepository.getIptvGroupList(
                    sourceUrl = SP.iptvSourceUrl,
                    cacheTime = SP.iptvSourceCacheTime,
                    simplify = SP.iptvSourceSimplify,
                )
            )
        }
            .retryWhen { _, attempt ->
                if (attempt >= Constants.HTTP_RETRY_COUNT) return@retryWhen false

                _uiState.value =
                    LeanbackMainUiState.Loading("获取远程直播源(${attempt + 1}/${Constants.HTTP_RETRY_COUNT})...")
                delay(Constants.HTTP_RETRY_INTERVAL)
                true
            }
            .catch {
                _uiState.value = LeanbackMainUiState.Error(it.message)
                SP.iptvSourceUrlHistoryList -= SP.iptvSourceUrl
            }
            .map {
                _uiState.value = LeanbackMainUiState.Ready(iptvGroupList = it)
                // 已在历史中时不再重复写 SP，避免每次启动产生一次磁盘写入
                if (SP.iptvSourceUrl !in SP.iptvSourceUrlHistoryList) {
                    SP.iptvSourceUrlHistoryList = SP.iptvSourceUrlHistoryList + SP.iptvSourceUrl
                }
                it
            }
            .collect()
    }

    private suspend fun refreshEpg() {
        if (_uiState.value is LeanbackMainUiState.Ready) {
            val iptvGroupList = (_uiState.value as LeanbackMainUiState.Ready).iptvGroupList

            flow {
                // 跟随直播源模式默认开启：优先读取当前直播源的 x-tvg-url，
                // 自定义节目单作为靠后候选，两者同时保留、互补，任一可用即可；不读取默认源。
                val discoveredUrl = iptvRepository.discoverEpgUrl()
                val customUrl = SP.epgXmlUrl
                    .takeIf { it.isNotBlank() && it != Constants.EPG_XML_URL }
                val urls = buildList {
                    if (SP.epgUseEmbedded && discoveredUrl != null) add(discoveredUrl)
                    customUrl?.let { add(it) }
                    // 都没配置时回退默认源，避免完全没有节目单
                    if (isEmpty()) add(Constants.EPG_XML_URL)
                }.distinct()
                val ids = buildSet {
                    iptvGroupList.iptvList.forEach { iptv ->
                        if (iptv.channelName.isNotBlank()) add(iptv.channelName)
                        if (iptv.tvgId.isNotBlank()) add(iptv.tvgId)
                        if (iptv.name.isNotBlank()) add(iptv.name)
                    }
                }

                emit(
                    epgRepository.getEpgList(
                        urls = urls,
                        filteredChannels = ids.toList(),
                        refreshTimeThreshold = SP.epgRefreshTimeThreshold,
                    )
                )
            }
                .retry(Constants.HTTP_RETRY_COUNT) { delay(Constants.HTTP_RETRY_INTERVAL); true }
                .catch {
                    emit(EpgList())
                    SP.epgXmlUrlHistoryList -= SP.epgXmlUrl
                }
                .map { epgList ->
                    _uiState.value =
                        (_uiState.value as LeanbackMainUiState.Ready).copy(epgList = epgList)
                    if (SP.epgXmlUrl !in SP.epgXmlUrlHistoryList) {
                        SP.epgXmlUrlHistoryList = SP.epgXmlUrlHistoryList + SP.epgXmlUrl
                    }
                }
                .collect()
        }
    }
}

sealed interface LeanbackMainUiState {
    data class Loading(val message: String? = null) : LeanbackMainUiState
    data class Error(val message: String? = null) : LeanbackMainUiState
    data class Ready(
        val iptvGroupList: IptvGroupList = IptvGroupList(),
        val epgList: EpgList = EpgList(),
    ) : LeanbackMainUiState
}