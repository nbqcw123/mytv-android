package top.yogiczy.mytv.ui.screens.leanback.video

import top.yogiczy.mytv.data.entities.EpgProgramme
import top.yogiczy.mytv.data.entities.Iptv
import top.yogiczy.mytv.data.utils.CatchupUrlBuilder
import top.yogiczy.mytv.ui.utils.SP

/**
 * 回看播放入口。由主界面注册具体实现，节目单弹窗只负责调用，
 * 避免把回调一路透传到 dialog / panel / classic panel。
 */
object CatchupController {
    private var playCallback: ((String) -> Unit)? = null
    private var backCallback: (() -> Unit)? = null

    @Volatile
    var isCatchup: Boolean = false
        private set

    fun register(
        onPlay: (String) -> Unit,
        onBackToLive: () -> Unit,
    ) {
        playCallback = onPlay
        backCallback = onBackToLive
    }

    fun unregister() {
        playCallback = null
        backCallback = null
        isCatchup = false
    }

    fun isAvailable(iptv: Iptv): Boolean =
        SP.epgCatchupEnable && CatchupUrlBuilder.isSupported(iptv)

    /** 返回是否成功发起回看 */
    fun play(iptv: Iptv, programme: EpgProgramme): Boolean {
        if (!SP.epgCatchupEnable) return false
        val url = CatchupUrlBuilder.build(iptv, programme) ?: return false
        val callback = playCallback ?: return false
        isCatchup = true
        callback(url)
        return true
    }

    fun backToLive() {
        if (!isCatchup) return
        isCatchup = false
        backCallback?.invoke()
    }

    /** 用户手动换台时只清除标记，不重复起播 */
    fun markLive() {
        isCatchup = false
    }
}
