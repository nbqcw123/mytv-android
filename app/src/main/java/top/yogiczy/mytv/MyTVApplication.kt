package top.yogiczy.mytv

import android.app.Application
import top.yogiczy.mytv.ui.screens.leanback.video.player.NetSpeedMonitor
import top.yogiczy.mytv.ui.utils.SP

class MyTVApplication : Application() {
    override fun onCreate() {
        super.onCreate()

        UnsafeTrustManager.enableUnsafeTrustManager()
        AppGlobal.cacheDir = applicationContext.cacheDir
        SP.init(applicationContext)
        // 应用级常驻网速采样，打开菜单即可看到当前播放网速，不会先显示 0KB/s
        NetSpeedMonitor.start()
    }
}
