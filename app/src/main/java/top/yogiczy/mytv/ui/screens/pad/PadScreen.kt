package top.yogiczy.mytv.ui.screens.pad

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.windowsizeclass.WindowSizeClass
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import top.yogiczy.mytv.data.entities.EpgList.Companion.currentProgrammes
import top.yogiczy.mytv.data.entities.Iptv
import top.yogiczy.mytv.data.entities.IptvGroupList
import top.yogiczy.mytv.ui.screens.leanback.main.LeanbackMainUiState
import top.yogiczy.mytv.ui.screens.leanback.main.LeanbackMainViewModel
import top.yogiczy.mytv.ui.screens.leanback.main.components.rememberLeanbackMainContentState
import top.yogiczy.mytv.ui.screens.leanback.settings.LeanbackSettingsViewModel
import top.yogiczy.mytv.ui.screens.leanback.video.LeanbackVideoScreen
import top.yogiczy.mytv.ui.screens.leanback.video.rememberLeanbackVideoPlayerState
import top.yogiczy.mytv.ui.utils.HttpServer
import top.yogiczy.mytv.ui.utils.SP

@Composable
fun PadScreen(
    windowSizeClass: WindowSizeClass,
    onBackPressed: () -> Unit = {},
    mainViewModel: LeanbackMainViewModel = viewModel(),
    settingsViewModel: LeanbackSettingsViewModel = viewModel(),
) {
    val uiState by mainViewModel.uiState.collectAsState()
    val settingsRevision by HttpServer.settingsRevision.collectAsState()

    LaunchedEffect(settingsRevision) {
        settingsViewModel.refreshFromSP()
    }

    when (val state = uiState) {
        is LeanbackMainUiState.Loading -> PadLoading(message = state.message)
        is LeanbackMainUiState.Error -> PadError(message = state.message)
        is LeanbackMainUiState.Ready -> PadReadyContent(
            iptvGroupList = state.iptvGroupList,
            epgList = state.epgList,
            windowSizeClass = windowSizeClass,
            settingsViewModel = settingsViewModel,
            onBackPressed = onBackPressed,
        )
    }
}

@Composable
private fun PadLoading(message: String?) {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            CircularProgressIndicator()
            Text(
                text = message ?: "加载中...",
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(top = 16.dp),
            )
        }
    }
}

@Composable
private fun PadError(message: String?) {
    val context = LocalContext.current
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("加载失败", style = MaterialTheme.typography.titleMedium)
            Text(
                text = message ?: "请检查网络后重试",
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(vertical = 12.dp),
            )
            Button(onClick = { (context as? android.app.Activity)?.recreate() }) {
                Text("重新加载")
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PadReadyContent(
    iptvGroupList: IptvGroupList,
    epgList: top.yogiczy.mytv.data.entities.EpgList,
    windowSizeClass: WindowSizeClass,
    settingsViewModel: LeanbackSettingsViewModel,
    onBackPressed: () -> Unit,
) {
    val configuration = LocalConfiguration.current
    val screenRatio = configuration.screenWidthDp.toFloat() / configuration.screenHeightDp.toFloat()

    val videoPlayerState = rememberLeanbackVideoPlayerState(
        defaultAspectRatioProvider = {
            when (settingsViewModel.videoPlayerAspectRatio) {
                SP.VideoPlayerAspectRatio.ORIGINAL -> null
                SP.VideoPlayerAspectRatio.SIXTEEN_NINE -> 16f / 9f
                SP.VideoPlayerAspectRatio.FOUR_THREE -> 4f / 3f
                SP.VideoPlayerAspectRatio.AUTO -> screenRatio
            }
        },
    )
    val contentState = rememberLeanbackMainContentState(
        videoPlayerState = videoPlayerState,
        iptvGroupList = iptvGroupList,
    )

    var showSettings by remember { mutableStateOf(false) }
    var showChannels by remember { mutableStateOf(false) }
    var showLines by remember { mutableStateOf(false) }
    var playing by remember { mutableStateOf(true) }

    BackHandler {
        when {
            showSettings -> showSettings = false
            showLines -> showLines = false
            showChannels -> showChannels = false
            else -> onBackPressed()
        }
    }

    val permanentPanel = windowSizeClass.widthSizeClass == WindowWidthSizeClass.Expanded
    val panelWidth = when (windowSizeClass.widthSizeClass) {
        WindowWidthSizeClass.Expanded -> 320.dp
        WindowWidthSizeClass.Medium -> 280.dp
        else -> 260.dp
    }

    val currentIptv = contentState.currentIptv
    val programmes = epgList.currentProgrammes(currentIptv)

    val favoriteToggle: (Iptv) -> Unit = { iptv ->
        val key = iptv.channelName.ifBlank { iptv.name }
        if (settingsViewModel.iptvChannelFavoriteList.contains(key)) {
            settingsViewModel.iptvChannelFavoriteList -= key
        } else {
            settingsViewModel.iptvChannelFavoriteList += key
        }
    }

    val channelPanel: @Composable (Modifier) -> Unit = { modifier ->
        PadChannelPanel(
            iptvGroupList = iptvGroupList,
            epgList = epgList,
            currentIptv = currentIptv,
            modifier = modifier,
            favoriteEnabled = settingsViewModel.iptvChannelFavoriteEnable,
            favoriteList = settingsViewModel.iptvChannelFavoriteList,
            onIptvSelected = { contentState.changeCurrentIptv(it) },
            onFavoriteToggle = favoriteToggle,
        )
    }

    Row(
        modifier = Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .background(MaterialTheme.colorScheme.background),
    ) {
        if (permanentPanel) {
            Surface(tonalElevation = 2.dp) {
                channelPanel(Modifier.width(panelWidth))
            }
        }

        Column(modifier = Modifier.weight(1f)) {
            TopAppBar(
                title = {
                    Text(
                        currentIptv.name,
                        maxLines = 1,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = {
                    if (!permanentPanel) {
                        IconButton(onClick = { showChannels = true }) {
                            Icon(Icons.Default.Menu, contentDescription = "频道列表")
                        }
                    }
                },
                actions = {
                    IconButton(onClick = { showLines = true }) {
                        Icon(Icons.Default.List, contentDescription = "切换线路")
                    }
                    IconButton(onClick = { showSettings = true }) {
                        Icon(Icons.Default.Settings, contentDescription = "设置")
                    }
                },
            )

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .background(Color.Black),
            ) {
                LeanbackVideoScreen(
                    state = videoPlayerState,
                    showMetadataProvider = { false },
                    urlProvider = {
                        when {
                            contentState.webResolving -> ""
                            else -> contentState.resolvedStreamUrl
                                ?: currentIptv.urlList.getOrNull(contentState.currentIptvUrlIdx)
                                ?: ""
                        }
                    },
                    modifier = Modifier.fillMaxSize(),
                )
            }

            Surface(tonalElevation = 3.dp) {
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                    Text(
                        text = programmes?.now?.title ?: "暂无节目单",
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 1,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "线路 ${contentState.currentIptvUrlIdx + 1}/${currentIptv.urlList.size}" +
                            (programmes?.next?.title?.let { " · 稍后：$it" } ?: ""),
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    )
                    Row(
                        modifier = Modifier.padding(top = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedButton(
                            onClick = { contentState.changeCurrentIptvToPrev() },
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(Icons.Default.SkipPrevious, contentDescription = null)
                            Text("上一个")
                        }
                        OutlinedButton(
                            onClick = {
                                contentState.changeCurrentIptv(
                                    iptv = currentIptv,
                                    urlIdx = contentState.currentIptvUrlIdx - 1,
                                )
                            },
                            modifier = Modifier.weight(1f),
                        ) {
                            Text("上一线路")
                        }
                        OutlinedButton(
                            onClick = {
                                playing = !playing
                                if (playing) videoPlayerState.play() else videoPlayerState.pause()
                            },
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(
                                imageVector = if (playing) Icons.Default.Pause else Icons.Default.PlayArrow,
                                contentDescription = null,
                            )
                            Text(if (playing) "暂停" else "播放")
                        }
                        OutlinedButton(
                            onClick = {
                                contentState.changeCurrentIptv(
                                    iptv = currentIptv,
                                    urlIdx = contentState.currentIptvUrlIdx + 1,
                                )
                            },
                            modifier = Modifier.weight(1f),
                        ) {
                            Text("下一线路")
                        }
                        OutlinedButton(
                            onClick = { contentState.changeCurrentIptvToNext() },
                            modifier = Modifier.weight(1f),
                        ) {
                            Text("下一个")
                            Icon(Icons.Default.SkipNext, contentDescription = null)
                        }
                    }
                }
            }
        }
    }

    if (showChannels && !permanentPanel) {
        AlertDialog(
            onDismissRequest = { showChannels = false },
            title = { Text("频道列表") },
            text = {
                Box(modifier = Modifier.width(panelWidth).padding(top = 8.dp)) {
                    channelPanel(Modifier.fillMaxSize())
                }
            },
            confirmButton = {
                TextButton(onClick = { showChannels = false }) { Text("关闭") }
            },
        )
    }

    if (showLines) {
        AlertDialog(
            onDismissRequest = { showLines = false },
            title = { Text("切换线路 · ${currentIptv.name}") },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    currentIptv.urlList.forEachIndexed { index, url ->
                        TextButton(
                            onClick = {
                                contentState.changeCurrentIptv(currentIptv, index)
                                showLines = false
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text("线路 ${index + 1}：${url.take(80)}")
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showLines = false }) { Text("关闭") }
            },
        )
    }

    if (showSettings) {
        PadSettingsDialog(
            settingsViewModel = settingsViewModel,
            onDismissRequest = { showSettings = false },
        )
    }
}
