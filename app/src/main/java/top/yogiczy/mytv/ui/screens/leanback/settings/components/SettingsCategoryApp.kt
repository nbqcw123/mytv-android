package top.yogiczy.mytv.ui.screens.leanback.settings.components

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Switch
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.tv.foundation.lazy.list.TvLazyColumn
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import top.yogiczy.mytv.ui.screens.leanback.settings.LeanbackSettingsViewModel
import top.yogiczy.mytv.ui.screens.leanback.toast.LeanbackToastState
import top.yogiczy.mytv.ui.screens.leanback.update.LeanBackUpdateViewModel
import top.yogiczy.mytv.ui.theme.LeanbackTheme
import top.yogiczy.mytv.ui.utils.SP

@Composable
fun LeanbackSettingsCategoryApp(
    modifier: Modifier = Modifier,
    settingsViewModel: LeanbackSettingsViewModel = viewModel(),
    updateViewModel: LeanBackUpdateViewModel = viewModel(),
) {

    TvLazyColumn(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(10.dp),
        contentPadding = PaddingValues(vertical = 10.dp),
    ) {
        item {
            LeanbackSettingsCategoryListItem(
                headlineContent = "开机自启",
                supportingContent = "请确保当前设备支持该功能",
                trailingContent = {
                    Switch(checked = settingsViewModel.appBootLaunch, onCheckedChange = null)
                },
                onSelected = {
                    settingsViewModel.appBootLaunch = !settingsViewModel.appBootLaunch
                },
            )
        }

        item {
            val context = LocalContext.current

            LeanbackSettingsCategoryListItem(
                headlineContent = "显示模式",
                supportingContent = "TV / Pad，重启应用后生效",
                trailingContent = when (settingsViewModel.appDeviceDisplayType) {
                    SP.AppDeviceDisplayType.LEANBACK -> "TV"
                    SP.AppDeviceDisplayType.PAD -> "Pad"
                    SP.AppDeviceDisplayType.MOBILE -> "手机"
                },
                onSelected = {
                    settingsViewModel.appDeviceDisplayType =
                        if (settingsViewModel.appDeviceDisplayType == SP.AppDeviceDisplayType.PAD)
                            SP.AppDeviceDisplayType.LEANBACK
                        else SP.AppDeviceDisplayType.PAD
                    Toast.makeText(context, "已切换，重启应用后生效", Toast.LENGTH_SHORT).show()
                },
            )
        }

        item {
            val context = LocalContext.current
            val coroutineScope = rememberCoroutineScope()

            LeanbackSettingsCategoryListItem(
                headlineContent = "应用更新",
                supportingContent = if (updateViewModel.checkFailed) "检测失败，请检查网络" else "最新版本：v${updateViewModel.latestRelease.version}",
                trailingContent = when {
                    updateViewModel.checkFailed -> "检测失败"
                    updateViewModel.isUpdateAvailable -> "发现新版本"
                    else -> "无更新"
                },
                onSelected = {
                    coroutineScope.launch(Dispatchers.IO) {
                        val versionName = context.packageManager.getPackageInfo(
                            context.packageName, 0
                        ).versionName
                        updateViewModel.checkUpdate(versionName)

                        when {
                            updateViewModel.checkFailed -> LeanbackToastState.I.showToast("检测更新失败，请检查网络")
                            updateViewModel.isUpdateAvailable -> {
                                updateViewModel.resetUpdateState()
                                updateViewModel.showDialog = true
                            }
                            else -> LeanbackToastState.I.showToast("已是最新版本")
                        }
                    }
                },
            )
        }
    }
}

@Preview
@Composable
private fun LeanbackSettingsCategoryAppPreview() {
    SP.init(LocalContext.current)
    LeanbackTheme {
        LeanbackSettingsCategoryApp(
            modifier = Modifier.padding(20.dp),
            settingsViewModel = LeanbackSettingsViewModel(),
        )
    }
}
