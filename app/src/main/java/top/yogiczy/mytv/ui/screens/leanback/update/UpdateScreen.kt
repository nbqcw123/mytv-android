package top.yogiczy.mytv.ui.screens.leanback.update

import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import top.yogiczy.mytv.ui.screens.leanback.settings.LeanbackSettingsViewModel
import top.yogiczy.mytv.ui.screens.leanback.toast.LeanbackToastState
import top.yogiczy.mytv.ui.screens.leanback.update.components.LeanbackUpdateDialog
import top.yogiczy.mytv.utils.ApkInstaller
import java.io.File

@Composable
fun LeanbackUpdateScreen(
    modifier: Modifier = Modifier,
    settingsViewModel: LeanbackSettingsViewModel = viewModel(),
    updateViewModel: LeanBackUpdateViewModel = viewModel(),
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val packageInfo = rememberPackageInfo()
    // 更新包放 filesDir，cacheDir 可能被系统回收，导致下载完却找不到安装包
    val latestFile = remember { File(context.filesDir, "update/latest.apk") }
    val autoInstallLaunched = remember { booleanArrayOf(false) }

    LaunchedEffect(Unit) {
        delay(3000)
        updateViewModel.checkUpdate(packageInfo.versionName)

        val latestRelease = updateViewModel.latestRelease
        if (
            updateViewModel.isUpdateAvailable &&
            latestRelease.version != settingsViewModel.appLastLatestVersion
        ) {
            settingsViewModel.appLastLatestVersion = latestRelease.version

            if (settingsViewModel.updateForceRemind) {
                updateViewModel.showDialog = true
            } else {
                LeanbackToastState.I.showToast("新版本: v${latestRelease.version}")
            }
        }
    }

    fun doInstall() {
        try {
            ApkInstaller.installApk(context, latestFile.path)
        } catch (ex: Exception) {
            LeanbackToastState.I.showToast("启动安装失败：${ex.message}")
        }
    }

    // 申请安装未知应用权限；授权后执行安装
    val launcher =
        rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
                !context.packageManager.canRequestPackageInstalls()
            ) {
                LeanbackToastState.I.showToast("未获得安装权限，请到设置中允许本应用安装未知应用")
                return@rememberLauncherForActivityResult
            }
            doInstall()
        }

    fun restartAndInstall() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            !context.packageManager.canRequestPackageInstalls()
        ) {
            // 必须带 package data，否则部分 TV 只打开通用设置页，用户找不到开关
            val intent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}"),
            )
            if (intent.resolveActivity(context.packageManager) != null) {
                launcher.launch(intent)
            } else {
                LeanbackToastState.I.showToast("设备不支持安装未知应用设置，请在系统设置中手动开启")
            }
            return
        }
        doInstall()
    }

    // 下载完成即自动拉起系统安装界面，不需要再按 OK
    LaunchedEffect(updateViewModel.updatePhase) {
        if (updateViewModel.updatePhase == UpdatePhase.DOWNLOADED) {
            if (!autoInstallLaunched[0]) {
                autoInstallLaunched[0] = true
                LeanbackToastState.I.showToast("下载完成，正在启动安装")
                restartAndInstall()
            }
        } else {
            autoInstallLaunched[0] = false
        }
    }

    LeanbackUpdateDialog(
        modifier = modifier,
        showDialogProvider = { updateViewModel.showDialog },
        onDismissRequest = {
            updateViewModel.showDialog = false
            // 关闭后重置，下次进入弹窗回到确认状态
            updateViewModel.resetUpdateState()
        },
        releaseProvider = { updateViewModel.latestRelease },
        phaseProvider = { updateViewModel.updatePhase },
        progressProvider = { updateViewModel.downloadProgress },
        onUpdate = {
            // 不关闭弹窗，原地切换到下载阶段并显示进度
            latestFile.parentFile?.mkdirs()
            coroutineScope.launch(Dispatchers.IO) {
                updateViewModel.downloadAndUpdate(latestFile)
            }
        },
        onRestartAndInstall = { restartAndInstall() },
    )
}

@Composable
private fun rememberPackageInfo(context: Context = LocalContext.current): PackageInfo =
    context.packageManager.getPackageInfo(context.packageName, 0)
