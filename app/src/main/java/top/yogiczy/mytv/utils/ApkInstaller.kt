package top.yogiczy.mytv.utils

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileInputStream

/**
 * APK 安装器。
 *
 * Android 12+ 优先用 PackageInstaller 会话做「自己更新自己」的无确认安装；
 * 低版本或会话启动失败时回退 ACTION_VIEW + FileProvider。
 */
object ApkInstaller {
    private val log = Logger.create("ApkInstaller")

    const val ACTION_INSTALL_RESULT = "top.yogiczy.mytv.action.APK_INSTALL_RESULT"

    fun installApk(context: Context, filePath: String) {
        try {
            val file = File(filePath)
            if (!file.exists() || file.length() < 1024) {
                throw Exception("更新包不存在或已损坏")
            }
            log.i("准备安装 APK: ${file.path}, size=${file.length()}")

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                context.packageManager.canRequestPackageInstalls()
            ) {
                installViaSession(context, file)
            } else {
                installViaIntent(context, file)
            }
        } catch (ex: Exception) {
            log.e("启动安装失败", ex)
            throw ex
        }
    }

    /** Android 12+ 自己更新自己，配合 setRequireUserAction 实现无确认安装 */
    @RequiresApi(Build.VERSION_CODES.S)
    private fun installViaSession(context: Context, file: File) {
        log.i("使用 PackageInstaller 会话安装")
        val packageManager = context.packageManager
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
        params.setAppLabel(context.applicationInfo.loadLabel(packageManager))
        params.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)

        val sessionId = packageManager.packageInstaller.createSession(params)
        val resultIntent = Intent(ACTION_INSTALL_RESULT).setPackage(context.packageName)
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            sessionId,
            resultIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
        )

        val session = packageManager.packageInstaller.openSession(sessionId)
        try {
            FileInputStream(file).use { input ->
                session.openWrite("base.apk", 0, file.length()).use { output ->
                    input.copyTo(output)
                    session.fsync(output)
                }
            }
            session.commit(pendingIntent.intentSender)
            log.i("安装会话已提交，等待系统回调")
        } finally {
            session.close()
        }
    }

    /** 兜底方案：拉起系统安装器，必须用户点确认 */
    @SuppressLint("SetWorldReadable")
    private fun installViaIntent(context: Context, file: File) {
        log.i("回退 ACTION_VIEW 安装")
        val uri =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                FileProvider.getUriForFile(
                    context,
                    context.packageName + ".FileProvider",
                    file,
                )
            } else {
                @Suppress("DEPRECATION")
                Uri.fromFile(file)
            }

        val installIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }

        // 部分 TV 没有注册安装器，先探测，避免 startActivity 直接抛异常闪退
        if (installIntent.resolveActivity(context.packageManager) == null) {
            throw Exception("设备没有可用的应用安装器")
        }
        context.startActivity(installIntent)
    }
}
