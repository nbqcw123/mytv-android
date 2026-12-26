package top.yogiczy.mytv.ui.screens.leanback.settings.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.tv.foundation.lazy.list.TvLazyColumn
import androidx.tv.foundation.lazy.list.TvLazyListState
import androidx.tv.foundation.lazy.list.items
import androidx.tv.material3.ListItemDefaults
import top.yogiczy.mytv.data.utils.Constants
import top.yogiczy.mytv.ui.screens.leanback.components.LeanbackQrcodeDialog
import top.yogiczy.mytv.ui.screens.leanback.settings.LeanbackSettingsViewModel
import top.yogiczy.mytv.ui.theme.LeanbackTheme
import top.yogiczy.mytv.ui.utils.HttpServer
import top.yogiczy.mytv.ui.utils.SP
import top.yogiczy.mytv.ui.utils.handleLeanbackKeyEvents
import top.yogiczy.mytv.utils.humanizeMs
import kotlin.math.max

private data class UserAgentPreset(val label: String, val value: String)

private val USER_AGENT_PRESETS = listOf(
    UserAgentPreset("ExoPlayer（默认）", Constants.VIDEO_PLAYER_USER_AGENT),
    UserAgentPreset(
        "Chrome 电视",
        "Mozilla/5.0 (Linux; Android 12; Android TV) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36",
    ),
    UserAgentPreset(
        "Chrome 手机",
        "Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36",
    ),
    UserAgentPreset(
        "Safari",
        "Mozilla/5.0 (Macintosh; Intel Mac OS X 14_0) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/17.0 Safari/605.1.15",
    ),
)

@Composable
fun LeanbackSettingsCategoryVideoPlayer(
    modifier: Modifier = Modifier,
    settingsViewModel: LeanbackSettingsViewModel = viewModel(),
) {
    TvLazyColumn(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(10.dp),
        contentPadding = PaddingValues(vertical = 10.dp),
    ) {
        item {
            var showAspectRatioMenu by remember { mutableStateOf(false) }

            LeanbackSettingsCategoryListItem(
                headlineContent = "全局画面比例",
                supportingContent = "短按打开右侧菜单选择",
                trailingContent = when (settingsViewModel.videoPlayerAspectRatio) {
                    SP.VideoPlayerAspectRatio.ORIGINAL -> "原始"
                    SP.VideoPlayerAspectRatio.SIXTEEN_NINE -> "16:9"
                    SP.VideoPlayerAspectRatio.FOUR_THREE -> "4:3"
                    SP.VideoPlayerAspectRatio.AUTO -> "自动拉伸"
                },
                onSelected = { showAspectRatioMenu = true },
            )

            // 参考线路选择：右侧弹出菜单，不再短按循环切换
            LeanbackSettingsAspectRatioMenu(
                showMenuProvider = { showAspectRatioMenu },
                onDismissRequest = { showAspectRatioMenu = false },
                currentProvider = { settingsViewModel.videoPlayerAspectRatio },
                onSelected = { settingsViewModel.videoPlayerAspectRatio = it },
            )
        }


        item {
            val min = 1000 * 5L
            val max = 1000 * 30L
            val step = 1000 * 5L

            LeanbackSettingsCategoryListItem(
                headlineContent = "播放器加载超时",
                supportingContent = "影响超时换源、断线重连",
                trailingContent = settingsViewModel.videoPlayerLoadTimeout.humanizeMs(),
                onSelected = {
                    settingsViewModel.videoPlayerLoadTimeout =
                        max(min, (settingsViewModel.videoPlayerLoadTimeout + step) % (max + step))
                },
            )
        }

        item {
            LeanbackSettingsCategoryListItem(
                headlineContent = "解码方式",
                supportingContent = "自动优先硬解；软解用于老盒子硬解异常",
                trailingContent = when (settingsViewModel.videoPlayerDecoderMode) {
                    SP.VideoPlayerDecoderMode.AUTO -> "自动"
                    SP.VideoPlayerDecoderMode.HARDWARE -> "强制硬解"
                    SP.VideoPlayerDecoderMode.SOFTWARE -> "强制软解"
                },
                onSelected = {
                    settingsViewModel.videoPlayerDecoderMode =
                        SP.VideoPlayerDecoderMode.entries.let {
                            it[(it.indexOf(settingsViewModel.videoPlayerDecoderMode) + 1) % it.size]
                        }
                },
            )
        }

        item {
            LeanbackSettingsCategoryListItem(
                headlineContent = "自动刷新率匹配",
                supportingContent = "需重启应用生效，换台时可能短暂黑屏",
                trailingContent = if (settingsViewModel.videoPlayerAutoFrameRate) "开启" else "关闭",
                onSelected = {
                    settingsViewModel.videoPlayerAutoFrameRate =
                        !settingsViewModel.videoPlayerAutoFrameRate
                },
            )
        }

        item {
            LeanbackSettingsCategoryListItem(
                headlineContent = "AC3/E-AC3 音频直通",
                supportingContent = "关闭系统 offload，交给 HDMI/功放解码；需重启应用生效",
                trailingContent = if (settingsViewModel.videoPlayerAudioPassthrough) "开启" else "关闭",
                onSelected = {
                    settingsViewModel.videoPlayerAudioPassthrough =
                        !settingsViewModel.videoPlayerAudioPassthrough
                },
            )
        }

        item {
            LeanbackSettingsCategoryListItem(
                headlineContent = "RTSP 强制 TCP",
                supportingContent = "NAT 下 UDP 无包时可选；默认会自动回退",
                trailingContent = if (settingsViewModel.videoPlayerRtspForceTcp) "开启" else "关闭",
                onSelected = {
                    settingsViewModel.videoPlayerRtspForceTcp =
                        !settingsViewModel.videoPlayerRtspForceTcp
                },
            )
        }

        item {
            var showDialog by remember { mutableStateOf(false) }

            LeanbackSettingsCategoryListItem(
                headlineContent = "播放器自定义UA",
                supportingContent = settingsViewModel.videoPlayerUserAgent,
                trailingContent = "选择",
                onSelected = { showDialog = true },
            )

            LeanbackSettingsUserAgentDialog(
                showDialogProvider = { showDialog },
                onDismissRequest = { showDialog = false },
                currentUserAgentProvider = { settingsViewModel.videoPlayerUserAgent },
                onSelected = { settingsViewModel.videoPlayerUserAgent = it },
            )
        }
    }
}

@Composable
private fun LeanbackSettingsAspectRatioMenu(
    modifier: Modifier = Modifier,
    showMenuProvider: () -> Boolean = { false },
    onDismissRequest: () -> Unit = {},
    currentProvider: () -> SP.VideoPlayerAspectRatio = { SP.VideoPlayerAspectRatio.ORIGINAL },
    onSelected: (SP.VideoPlayerAspectRatio) -> Unit = {},
) {
    if (!showMenuProvider()) return

    val options = listOf(
        SP.VideoPlayerAspectRatio.ORIGINAL to "原始",
        SP.VideoPlayerAspectRatio.SIXTEEN_NINE to "16:9",
        SP.VideoPlayerAspectRatio.FOUR_THREE to "4:3",
        SP.VideoPlayerAspectRatio.AUTO to "自动拉伸",
    )

    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnClickOutside = true,
            dismissOnBackPress = true,
        ),
    ) {
        val dialogWindowProvider = LocalView.current.parent as? DialogWindowProvider
        SideEffect {
            dialogWindowProvider?.window?.setDimAmount(0.25f)
        }

        Box(
            modifier = modifier
                .fillMaxSize()
                .padding(vertical = 48.dp, horizontal = 48.dp),
            contentAlignment = Alignment.CenterEnd,
        ) {
            Column(
                modifier = Modifier
                    .background(
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.7f),
                        shape = MaterialTheme.shapes.medium,
                    )
                    .width(240.dp)
                    .wrapContentHeight()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(text = "全局画面比例", style = MaterialTheme.typography.titleMedium)

                var hasFocused by remember { mutableStateOf(false) }
                options.forEach { (ratio, label) ->
                    val focusRequester = remember { FocusRequester() }
                    var isFocused by remember { mutableStateOf(false) }

                    LaunchedEffect(Unit) {
                        if (ratio == currentProvider() && !hasFocused) {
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
                                    if (isFocused) {
                                        onDismissRequest()
                                        onSelected(ratio)
                                    } else focusRequester.requestFocus()
                                },
                            ),
                        selected = ratio == currentProvider(),
                        onClick = {},
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                        headlineContent = { androidx.tv.material3.Text(text = label) },
                        trailingContent = {
                            if (ratio == currentProvider()) {
                                androidx.tv.material3.Icon(
                                    Icons.Default.CheckCircle,
                                    contentDescription = "checked",
                                )
                            }
                        },
                    )
                }

                Text(text = "短按选择", style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}

@Composable
private fun LeanbackSettingsUserAgentDialog(
    modifier: Modifier = Modifier,
    showDialogProvider: () -> Boolean = { false },
    onDismissRequest: () -> Unit = {},
    currentUserAgentProvider: () -> String = { Constants.VIDEO_PLAYER_USER_AGENT },
    onSelected: (String) -> Unit = {},
) {
    val currentUserAgent = currentUserAgentProvider()
    val options = USER_AGENT_PRESETS + UserAgentPreset("自定义（扫码网页设置）", "")

    if (showDialogProvider()) {
        AlertDialog(
            modifier = modifier,
            properties = DialogProperties(usePlatformDefaultWidth = false),
            onDismissRequest = onDismissRequest,
            confirmButton = { Text(text = "短按选择；自定义请扫码设置") },
            title = { Text("播放器 UA") },
            text = {
                var hasFocused by remember { mutableStateOf(false) }
                var showQrcodeDialog by remember { mutableStateOf(false) }

                TvLazyColumn(
                    state = TvLazyListState(
                        max(0, options.indexOfFirst { it.value == currentUserAgent } - 2),
                    ),
                    contentPadding = PaddingValues(vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(options) { option ->
                        val focusRequester = remember { FocusRequester() }
                        var isFocused by remember { mutableStateOf(false) }

                        LaunchedEffect(Unit) {
                            if (option.value == currentUserAgent && !hasFocused) {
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
                                        if (isFocused) {
                                            if (option.value.isEmpty()) {
                                                showQrcodeDialog = true
                                            } else {
                                                onDismissRequest()
                                                onSelected(option.value)
                                            }
                                        } else focusRequester.requestFocus()
                                    },
                                ),
                            selected = option.value == currentUserAgent,
                            onClick = {},
                            headlineContent = {
                                androidx.tv.material3.Text(text = option.label)
                            },
                            supportingContent = {
                                if (option.value.isNotEmpty()) {
                                    androidx.tv.material3.Text(
                                        text = option.value,
                                        maxLines = if (isFocused) Int.MAX_VALUE else 1,
                                    )
                                }
                            },
                            trailingContent = {
                                if (option.value == currentUserAgent) {
                                    androidx.tv.material3.Icon(
                                        Icons.Default.CheckCircle,
                                        contentDescription = "checked",
                                    )
                                }
                            },
                        )
                    }
                }

                LeanbackQrcodeDialog(
                    text = HttpServer.serverUrl,
                    description = "扫码前往设置页面自定义 UA",
                    showDialogProvider = { showQrcodeDialog },
                    onDismissRequest = { showQrcodeDialog = false },
                )
            },
        )
    }
}

@Preview
@Composable
private fun LeanbackSettingsCategoryHttpPreview() {
    SP.init(LocalContext.current)
    LeanbackTheme {
        LeanbackSettingsCategoryVideoPlayer(
            modifier = Modifier.padding(20.dp),
        )
    }
}
