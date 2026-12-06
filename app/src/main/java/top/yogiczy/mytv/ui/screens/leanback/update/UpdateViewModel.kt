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
    DOWNLOADING,  // 下载中（进度条）
    DOWNLOADED,   // 下载完成（等待重启安装）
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
        // 点击更新后弹窗原地切换到下载阶段，进度在弹窗内实时显示
        _updatePhase = UpdatePhase.DOWNLOADING
        _downloadProgress = 0

        try {
            Downloader.downloadTo(_latestRelease.downloadUrl, latestFile.path) {
                _downloadProgress = it
            }
            // 下载完成不自动安装，交给用户点「重启并安装」
            _updatePhase = UpdatePhase.DOWNLOADED
            log.d("下载更新成功")
        } catch (ex: Exception) {
            log.e("下载更新失败", ex)
            _updatePhase = UpdatePhase.FAILED
        } finally {
            _isUpdating = false
        }
    }
}
