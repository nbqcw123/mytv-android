package top.yogiczy.mytv.ui.screens.leanback.settings.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.tv.foundation.lazy.list.TvLazyColumn
import androidx.tv.foundation.lazy.list.TvLazyListState
import androidx.tv.foundation.lazy.list.items
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.launch
import top.yogiczy.mytv.data.repositories.epg.EpgRepository
import top.yogiczy.mytv.data.repositories.iptv.IptvRepository
import top.yogiczy.mytv.data.utils.Constants
import top.yogiczy.mytv.ui.screens.leanback.components.LeanbackAddSourceDialog
import top.yogiczy.mytv.ui.screens.leanback.settings.LeanbackSettingsViewModel
import top.yogiczy.mytv.ui.screens.leanback.toast.LeanbackToastState
import top.yogiczy.mytv.ui.theme.LeanbackTheme
import top.yogiczy.mytv.ui.utils.HttpServer
import top.yogiczy.mytv.ui.utils.SP
import top.yogiczy.mytv.ui.utils.handleLeanbackKeyEvents
import kotlin.math.max

@Composable
fun LeanbackSettingsCategoryEpg(
    modifier: Modifier = Modifier,
    settingsViewModel: LeanbackSettingsViewModel = viewModel(),
) {
    val coroutineScope = rememberCoroutineScope()
    var discoveredEpgUrl by remember { mutableStateOf<String?>(null) }
    var showDialog by remember { mutableStateOf(false) }
    val iptvSourceUrl = settingsViewModel.iptvSourceUrl

    // 进入页面、切换直播源、打开弹窗时都重新发现，保证显示的地址始终跟随直播源
    LaunchedEffect(iptvSourceUrl, showDialog) {
        discoveredEpgUrl = IptvRepository().discoverEpgUrl()
    }

    TvLazyColumn(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(10.dp),
        contentPadding = PaddingValues(vertical = 10.dp),
    ) {
        item {
            LeanbackSettingsCategoryListItem(
                headlineContent = "节目单启用",
                supportingContent = "首次加载时可能会有跳帧风险",
                trailingContent = {
                    Switch(checked = settingsViewModel.epgEnable, onCheckedChange = null)
                },
                onSelected = {
                    settingsViewModel.epgEnable = !settingsViewModel.epgEnable
                },
            )
        }

        item {
            LeanbackSettingsCategoryListItem(
                headlineContent = "节目回看",
                supportingContent = "在节目单中选择已播节目，按 OK 进入回看；返回键回到直播",
                trailingContent = {
                    Switch(checked = settingsViewModel.epgCatchupEnable, onCheckedChange = null)
                },
                onSelected = {
                    settingsViewModel.epgCatchupEnable = !settingsViewModel.epgCatchupEnable
                },
            )
        }

        item {
            LeanbackSettingsCategoryListItem(
                headlineContent = "节目单刷新时间阈值",
                supportingContent = "短按增加1小时，长按设为0小时；时间不到${settingsViewModel.epgRefreshTimeThreshold}:00节目单将不会刷新",
                trailingContent = "${settingsViewModel.epgRefreshTimeThreshold}小时",
                onSelected = {
                    settingsViewModel.epgRefreshTimeThreshold =
                        (settingsViewModel.epgRefreshTimeThreshold + 1) % 12
                },
                onLongSelected = {
                    settingsViewModel.epgRefreshTimeThreshold = 0
                },
            )
        }

        item {
            LeanbackSettingsCategoryListItem(
                headlineContent = "自定义节目单",
                supportingContent = when {
                    settingsViewModel.epgUseEmbedded -> discoveredEpgUrl?.let { "直播源内嵌：$it" }
                        ?: "跟随直播源（当前源未发现内嵌节目单）"
                    settingsViewModel.epgXmlUrl != Constants.EPG_XML_URL -> settingsViewModel.epgXmlUrl
                    else -> null
                },
                trailingContent = when {
                    settingsViewModel.epgUseEmbedded -> "跟随直播源"
                    settingsViewModel.epgXmlUrl != Constants.EPG_XML_URL -> "已启用"
                    else -> "未启用"
                },
                onSelected = { showDialog = true },
                remoteConfig = true,
            )

            LeanbackSettingsEpgSourceHistoryDialog(
                showDialogProvider = { showDialog },
                onDismissRequest = { showDialog = false },
                epgXmlUrlHistoryProvider = {
                    settingsViewModel.epgXmlUrlHistoryList.filter {
                        it != Constants.EPG_XML_URL
                    }.toImmutableList()
                },
                currentEpgXmlUrlProvider = { settingsViewModel.epgXmlUrl },
                discoveredEpgUrlProvider = { discoveredEpgUrl },
                embeddedProvider = { settingsViewModel.epgUseEmbedded },
                onSelectEmbedded = {
                    showDialog = false
                    settingsViewModel.epgUseEmbedded = true
                    coroutineScope.launch { EpgRepository().clearCache() }
                    LeanbackToastState.I.showToast("已跟随直播源节目单")
                },
                onSelected = {
                    showDialog = false
                    settingsViewModel.epgUseEmbedded = false
                    if (settingsViewModel.epgXmlUrl != it) {
                        settingsViewModel.epgXmlUrl = it
                        coroutineScope.launch { EpgRepository().clearCache() }
                    }
                },
                onDeleted = {
                    settingsViewModel.epgXmlUrlHistoryList -= it
                },
                onAddSource = { url ->
                    settingsViewModel.epgUseEmbedded = false
                    settingsViewModel.epgXmlUrlHistoryList += url
                    settingsViewModel.epgXmlUrl = url
                    coroutineScope.launch { EpgRepository().clearCache() }
                    LeanbackToastState.I.showToast("已添加节目单")
                }
            )
        }

        item {
            LeanbackSettingsCategoryListItem(
                headlineContent = "清除缓存",
                supportingContent = "短按清除节目单缓存文件",
                onSelected = {
                    coroutineScope.launch { EpgRepository().clearCache() }
                    LeanbackToastState.I.showToast("清除缓存成功")
                },
            )
        }
    }
}

@Composable
private fun LeanbackSettingsEpgSourceHistoryDialog(
    modifier: Modifier = Modifier,
    showDialogProvider: () -> Boolean = { false },
    onDismissRequest: () -> Unit = {},
    epgXmlUrlHistoryProvider: () -> ImmutableList<String> = { persistentListOf() },
    currentEpgXmlUrlProvider: () -> String = { Constants.EPG_XML_URL },
    discoveredEpgUrlProvider: () -> String? = { null },
    embeddedProvider: () -> Boolean = { false },
    onSelectEmbedded: () -> Unit = {},
    onSelected: (String) -> Unit = {},
    onDeleted: (String) -> Unit = {},
    onAddSource: (String) -> Unit = {},
) {
    val epgXmlUrlHistory = listOf(Constants.EPG_XML_URL) + epgXmlUrlHistoryProvider()
    val discoveredEpgUrl = discoveredEpgUrlProvider()
    val embedded = embeddedProvider()
    // 直播源内嵌节目单固定作为首项显示，即使当前直播源未内嵌也给出明确提示
    val allSources = epgXmlUrlHistory
    val currentEpgXmlUrl = currentEpgXmlUrlProvider()
    fun isSelected(url: String): Boolean = currentEpgXmlUrl == url

    fun sourceName(url: String): String {
        val index = epgXmlUrlHistory.indexOf(url)
        return if (index <= 0) "默认节目单" else "自定义节目单$index"
    }

    if (showDialogProvider()) {
        AlertDialog(
            properties = DialogProperties(usePlatformDefaultWidth = false),
            modifier = modifier,
            onDismissRequest = onDismissRequest,
            confirmButton = { Text(text = "短按切换；长按删除历史记录") },
            title = { Text("历史节目单") },
            text = {
                var hasFocused by remember { mutableStateOf(false) }

                TvLazyColumn(
                    state = TvLazyListState(
                        max(0, allSources.indexOf(currentEpgXmlUrl) - 1),
                    ),
                    contentPadding = PaddingValues(vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(allSources) { url ->
                        val focusRequester = remember { FocusRequester() }
                        var isFocused by remember { mutableStateOf(false) }

                        LaunchedEffect(Unit) {
                            if (isSelected(url) && !hasFocused) {
                                hasFocused = true
                                focusRequester.requestFocus()
                            }
                        }

                        androidx.tv.material3.ListItem(
                            modifier = Modifier
                                .focusRequester(focusRequester)
                                .onFocusChanged { isFocused = it.isFocused || it.hasFocus }
                                .handleLeanbackKeyEvents(
                                    onSelect = {
                                        if (isFocused) onSelected(url)
                                        else focusRequester.requestFocus()
                                    },
                                    onLongSelect = {
                                        if (isFocused) onDeleted(url)
                                        else focusRequester.requestFocus()
                                    }
                                ),
                            selected = isSelected(url),
                            onClick = { },
                            headlineContent = {
                                androidx.tv.material3.Text(
                                    text = sourceName(url),
                                    modifier = Modifier.fillMaxWidth(),
                                    style = MaterialTheme.typography.titleSmall,
                                )
                            },
                            supportingContent = {
                                androidx.tv.material3.Text(
                                    text = url,
                                    modifier = Modifier.fillMaxWidth(),
                                    style = MaterialTheme.typography.labelLarge,
                                )
                            },
                            trailingContent = {
                                if (isSelected(url)) {
                                    androidx.tv.material3.Icon(
                                        Icons.Default.CheckCircle,
                                        contentDescription = "checked",
                                    )
                                }
                            },
                        )
                    }

                    // 直播源内嵌节目单：固定显示，是否可用取决于当前直播源是否含 x-tvg-url
                    item {
                        val focusRequester = remember { FocusRequester() }
                        var isFocused by remember { mutableStateOf(false) }
                        val embeddedSelected = embedded && discoveredEpgUrl != null

                        androidx.tv.material3.ListItem(
                            modifier = Modifier
                                .focusRequester(focusRequester)
                                .onFocusChanged { isFocused = it.isFocused || it.hasFocus }
                                .handleLeanbackKeyEvents(
                                    onSelect = {
                                        if (!isFocused) {
                                            focusRequester.requestFocus()
                                        } else if (discoveredEpgUrl == null) {
                                            LeanbackToastState.I.showToast("当前直播源未内嵌节目单地址")
                                        } else {
                                            onSelectEmbedded()
                                        }
                                    },
                                ),
                            selected = embeddedSelected,
                            onClick = {},
                            headlineContent = {
                                androidx.tv.material3.Text(
                                    text = "直播源内嵌节目单（自动跟随）",
                                    modifier = Modifier.fillMaxWidth(),
                                    style = MaterialTheme.typography.titleSmall,
                                )
                            },
                            supportingContent = {
                                androidx.tv.material3.Text(
                                    text = discoveredEpgUrl ?: "当前直播源未发现内嵌节目单地址（x-tvg-url）",
                                    modifier = Modifier.fillMaxWidth(),
                                    style = MaterialTheme.typography.labelLarge,
                                )
                            },
                            trailingContent = {
                                if (embeddedSelected) {
                                    androidx.tv.material3.Icon(
                                        Icons.Default.CheckCircle,
                                        contentDescription = "checked",
                                    )
                                }
                            },
                        )
                    }

                    item {
                        val focusRequester = remember { FocusRequester() }
                        var isFocused by remember { mutableStateOf(false) }
                        var showDialog by remember { mutableStateOf(false) }

                        androidx.tv.material3.ListItem(
                            modifier = Modifier
                                .focusRequester(focusRequester)
                                .onFocusChanged { isFocused = it.isFocused || it.hasFocus }
                                .handleLeanbackKeyEvents(
                                    onSelect = {
                                        if (isFocused) showDialog = true
                                        else focusRequester.requestFocus()
                                    },
                                ),
                            selected = false,
                            onClick = {},
                            headlineContent = {
                                androidx.tv.material3.Text("添加其他节目单")
                            },
                        )

                        LeanbackAddSourceDialog(
                            title = "添加节目单",
                            serverUrl = HttpServer.serverUrl,
                            showDialogProvider = { showDialog },
                            onDismissRequest = { showDialog = false },
                            onSubmit = { url ->
                                showDialog = false
                                onAddSource(url)
                            },
                        )
                    }
                }
            }
        )
    }
}

@Preview
@Composable
private fun LeanbackSettingsCategoryEpgPreview() {
    SP.init(LocalContext.current)
    LeanbackTheme {
        LeanbackSettingsCategoryEpg(
            modifier = Modifier.padding(20.dp),
            settingsViewModel = LeanbackSettingsViewModel().apply {
                epgXmlUrl = "https://iptv-org.github.io/epg.xml"
                epgXmlUrlHistoryList = setOf(
                    "https://iptv-org.github.io/epg.xml",
                    "https://iptv-org.github.io/epg2.xml",
                    "https://iptv-org.github.io/epg3.xml",
                )
            }
        )
    }
}