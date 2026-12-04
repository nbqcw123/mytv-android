package top.yogiczy.mytv.ui.screens.leanback.settings.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.tv.foundation.lazy.list.TvLazyColumn
import top.yogiczy.mytv.ui.screens.leanback.settings.LeanbackSettingsViewModel
import top.yogiczy.mytv.ui.theme.LeanbackTheme
import top.yogiczy.mytv.ui.utils.SP
import top.yogiczy.mytv.utils.humanizeMs
import kotlin.math.max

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
            LeanbackSettingsCategoryListItem(
                headlineContent = "全局画面比例",
                trailingContent = when (settingsViewModel.videoPlayerAspectRatio) {
                    SP.VideoPlayerAspectRatio.ORIGINAL -> "原始"
                    SP.VideoPlayerAspectRatio.SIXTEEN_NINE -> "16:9"
                    SP.VideoPlayerAspectRatio.FOUR_THREE -> "4:3"
                    SP.VideoPlayerAspectRatio.AUTO -> "自动拉伸"
                },
                onSelected = {
                    settingsViewModel.videoPlayerAspectRatio =
                        SP.VideoPlayerAspectRatio.entries.let {
                            it[(it.indexOf(settingsViewModel.videoPlayerAspectRatio) + 1) % it.size]
                        }
                },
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
            LeanbackSettingsCategoryListItem(
                headlineContent = "播放器自定义UA",
                supportingContent = settingsViewModel.videoPlayerUserAgent,
                remoteConfig = true,
            )
        }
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
