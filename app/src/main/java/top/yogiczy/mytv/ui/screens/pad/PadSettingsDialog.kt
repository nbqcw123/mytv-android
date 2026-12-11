package top.yogiczy.mytv.ui.screens.pad

import android.app.Activity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Divider
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import top.yogiczy.mytv.ui.screens.leanback.settings.LeanbackSettingsViewModel
import top.yogiczy.mytv.ui.utils.HttpServer
import top.yogiczy.mytv.ui.utils.SP

private const val HOUR = 60L * 60 * 1000

private fun displayTypeName(type: SP.AppDeviceDisplayType) = when (type) {
    SP.AppDeviceDisplayType.LEANBACK -> "TV 版"
    SP.AppDeviceDisplayType.PAD -> "Pad 版（仅支持安卓 Pad）"
    SP.AppDeviceDisplayType.MOBILE -> "手机版"
}

@Composable
fun PadSettingsDialog(
    settingsViewModel: LeanbackSettingsViewModel,
    onDismissRequest: () -> Unit,
) {
    val context = LocalContext.current
    var sourceUrl by remember { mutableStateOf(settingsViewModel.iptvSourceUrl) }
    var epgUrl by remember { mutableStateOf(settingsViewModel.epgXmlUrl) }
    var density by remember { mutableFloatStateOf(settingsViewModel.uiDensityScaleRatio) }
    var fontScale by remember { mutableFloatStateOf(settingsViewModel.uiFontScaleRatio) }

    @Suppress("DEPRECATION")
    val version = runCatching {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName
    }.getOrDefault("")

    AlertDialog(
        onDismissRequest = onDismissRequest,
        title = { Text("设置") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                OutlinedTextField(
                    value = sourceUrl,
                    onValueChange = { sourceUrl = it },
                    label = { Text("直播源地址") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                )
                OutlinedTextField(
                    value = epgUrl,
                    onValueChange = { epgUrl = it },
                    label = { Text("节目单地址") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = {
                        settingsViewModel.iptvSourceUrl = sourceUrl
                        settingsViewModel.epgXmlUrl = epgUrl
                        (context as? Activity)?.recreate()
                    }) {
                        Text("保存并重新加载")
                    }
                    OutlinedButton(onClick = {
                        sourceUrl = settingsViewModel.iptvSourceUrl
                        epgUrl = settingsViewModel.epgXmlUrl
                    }) {
                        Text("还原")
                    }
                }

                Divider()

                SettingSwitch(
                    label = "读取直播源内置节目单（x-tvg-url）",
                    checked = settingsViewModel.epgUseEmbedded,
                    onCheckedChange = { settingsViewModel.epgUseEmbedded = it },
                )
                SettingSwitch(
                    label = "启用收藏频道",
                    checked = settingsViewModel.iptvChannelFavoriteEnable,
                    onCheckedChange = { settingsViewModel.iptvChannelFavoriteEnable = it },
                )

                OutlinedButton(
                    onClick = {
                        settingsViewModel.iptvSourceCacheTime = nextCacheTime(settingsViewModel.iptvSourceCacheTime)
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("直播源缓存：${settingsViewModel.iptvSourceCacheTime / HOUR} 小时（点击切换）")
                }
                OutlinedButton(
                    onClick = {
                        settingsViewModel.iptvHybridMode = nextEnum(settingsViewModel.iptvHybridMode)
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("网页备用线路：${settingsViewModel.iptvHybridMode.label}（点击切换）")
                }
                OutlinedButton(
                    onClick = {
                        settingsViewModel.videoPlayerAspectRatio = nextEnum(settingsViewModel.videoPlayerAspectRatio)
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("画面比例：${settingsViewModel.videoPlayerAspectRatio.name}（点击切换）")
                }

                Divider()

                Text("界面密度：${String.format("%.2f", density)}")
                Slider(
                    value = density,
                    onValueChange = {
                        density = it
                        settingsViewModel.uiDensityScaleRatio = it
                    },
                    valueRange = 0.7f..1.5f,
                )
                Text("字体大小：${String.format("%.2f", fontScale)}")
                Slider(
                    value = fontScale,
                    onValueChange = {
                        fontScale = it
                        settingsViewModel.uiFontScaleRatio = it
                    },
                    valueRange = 0.7f..1.5f,
                )

                Divider()

                OutlinedButton(
                    onClick = {
                        settingsViewModel.appDeviceDisplayType =
                            if (settingsViewModel.appDeviceDisplayType == SP.AppDeviceDisplayType.PAD)
                                SP.AppDeviceDisplayType.LEANBACK
                            else SP.AppDeviceDisplayType.PAD
                        (context as? Activity)?.recreate()
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("显示模式：${displayTypeName(settingsViewModel.appDeviceDisplayType)}（点击切换，重启生效）")
                }

                Text("WebUI：${HttpServer.serverUrl}")
                Text("IPTV直播 · ${displayTypeName(settingsViewModel.appDeviceDisplayType)} · v$version · NB风起")
            }
        },
        confirmButton = {
            TextButton(onClick = onDismissRequest) { Text("关闭") }
        },
    )
}

@Composable
private fun SettingSwitch(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(label, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

private fun nextCacheTime(current: Long): Long = when (current) {
    2 * HOUR -> 6 * HOUR
    6 * HOUR -> 12 * HOUR
    12 * HOUR -> 24 * HOUR
    else -> 2 * HOUR
}

private inline fun <reified T : Enum<T>> nextEnum(current: T): T {
    val values = enumValues<T>()
    return values[(current.ordinal + 1) % values.size]
}
