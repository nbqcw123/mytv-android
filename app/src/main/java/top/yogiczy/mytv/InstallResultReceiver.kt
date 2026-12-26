package top.yogiczy.mytv

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import android.widget.Toast
import top.yogiczy.mytv.utils.ApkInstaller
import top.yogiczy.mytv.utils.Logger

/** 接收 PackageInstaller 会话安装结果，避免“下载完闪退后无反馈” */
class InstallResultReceiver : BroadcastReceiver() {
    private val log = Logger.create("InstallResultReceiver")

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ApkInstaller.ACTION_INSTALL_RESULT) return

        val status = intent.getIntExtra(
            PackageInstaller.EXTRA_STATUS,
            PackageInstaller.STATUS_FAILURE,
        )
        val message = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)

        when (status) {
            PackageInstaller.STATUS_SUCCESS -> {
                log.i("应用更新安装成功")
                toast(context, "更新安装完成，应用即将重启")
            }

            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                // 系统仍要求用户确认：把系统返回的确认页拉起来，不能静默丢掉
                val confirmIntent =
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                    } else {
                        @Suppress("DEPRECATION")
                        intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
                    }
                if (confirmIntent != null) {
                    try {
                        confirmIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        context.startActivity(confirmIntent)
                        log.i("已拉起系统安装确认页")
                    } catch (ex: Exception) {
                        log.e("拉起系统安装确认页失败", ex)
                        toast(context, "设备无法打开安装确认页，请手动安装更新")
                    }
                } else {
                    log.e("系统要求用户确认，但未提供确认页")
                    toast(context, "设备无法打开安装确认页，请手动安装更新")
                }
            }

            else -> {
                log.e("应用更新安装失败：status=$status, message=$message")
                toast(context, "更新安装失败：${message ?: "未知原因"}")
            }
        }
    }

    private fun toast(context: Context, text: String) {
        Toast.makeText(context, text, Toast.LENGTH_LONG).show()
    }
}
