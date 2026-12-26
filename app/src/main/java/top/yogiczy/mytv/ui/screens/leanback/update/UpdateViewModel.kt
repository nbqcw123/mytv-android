package top.yogiczy.mytv.ui.screens.leanback.update

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import top.yogiczy.mytv.data.entities.GitRelease
import top.yogiczy.mytv.data.repositories.git.GitRepository
import top.yogiczy.mytv.data.utils.Constants
import top.yogiczy.mytv.utils.Downloader
import top.yogiczy.mytv.utils.Logger
import top.yogiczy.mytv.utils.compareVersion
import java.io.File

/** 更新弹窗所处阶段 */
enum class UpdatePhase {
    CONFIRM,      // 确认是否更新
    SPEED_TEST,   // 后台测速，选择最快更新节点
    DOWNLOADING,  // 下载中（进度条）
    DOWNLOADED,   // 下载完成（准备自动安装）
    FAILED,       // 下载失败
}

class LeanBackUpdateViewModel : ViewModel() {
    private val log = Logger.create(javaClass.simpleName)

    private var _isChecking = false
    private var _isUpdating = false

    private var _isUpdateAvailable by mutableStateOf(false)
    val isUpdateAvailable get() = _isUpdateAvailable

    private var _checkFailed by mutableStateOf(false)
    val checkFailed get() = _checkFailed

    private var _updatePhase by mutableStateOf(UpdatePhase.CONFIRM)
    val updatePhase get() = _updatePhase

    private var _downloadProgress by mutableStateOf(0)
    val downloadProgress get() = _downloadProgress

    private var _latestRelease by mutableStateOf(GitRelease())
    val latestRelease get() = _latestRelease

    var showDialog by mutableStateOf(false)

    /** 重新打开弹窗时回到确认状态 */
    fun resetUpdateState() {
        _updatePhase = UpdatePhase.CONFIRM
        _downloadProgress = 0
    }

    suspend fun checkUpdate(currentVersion: String) {
        if (_isChecking) return
        if (_isUpdateAvailable) return

        try {
            _isChecking = true
            _checkFailed = false
            _latestRelease = GitRepository().latestRelease(Constants.GIT_RELEASE_LATEST_URL)
            _isUpdateAvailable = _latestRelease.version.compareVersion(currentVersion) > 0
        } catch (e: Exception) {
            _checkFailed = true
            log.e("检查更新失败", e)
        } finally {
            _isChecking = false
        }
    }

    suspend fun downloadAndUpdate(latestFile: File) {
        if (!_isUpdateAvailable) return
        if (_isUpdating) return

        _isUpdating = true
        // 先后台测速选最快节点，测完再切到下载阶段显示进度
        _updatePhase = UpdatePhase.SPEED_TEST
        _downloadProgress = 0

        try {
            log.d("开始下载更新: ${_latestRelease.downloadUrl}")
            Downloader.downloadTo(
                _latestRelease.downloadUrl,
                latestFile.path,
                onProgressCb = { _downloadProgress = it },
                onSpeedTestDone = {
                    _updatePhase = UpdatePhase.DOWNLOADING
                },
            )

            // 校验下载结果，避免代理返回 HTML/空文件时显示 100% 后无法安装
            val apk = File(latestFile.path)
            if (!apk.exists() || apk.length() < 1024) {
                throw Exception("下载文件校验失败：文件不存在或过小")
            }
            val header = ByteArray(2)
            java.io.FileInputStream(apk).use { it.read(header) }
            if (header[0] != 'P'.toByte() || header[1] != 'K'.toByte()) {
                throw Exception("下载文件校验失败：不是有效的 APK")
            }

            // 下载完成交给界面自动拉起系统安装
            _downloadProgress = 100
            _updatePhase = UpdatePhase.DOWNLOADED
            log.d("下载更新成功，大小=${apk.length()}，准备自动安装")
        } catch (ex: Exception) {
            log.e("下载更新失败", ex)
            _updatePhase = UpdatePhase.FAILED
        } finally {
            _isUpdating = false
        }
    }
}
