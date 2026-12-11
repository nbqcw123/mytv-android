package top.yogiczy.mytv.activities

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import top.yogiczy.mytv.ui.utils.SP
import top.yogiczy.mytv.utils.Logger

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Logger.resetHistory()

        val activityClass = when (SP.appDeviceDisplayType) {
            SP.AppDeviceDisplayType.PAD -> PadActivity::class.java
            // LEANBACK / MOBILE(旧兼容) 一律进 TV 界面
            else -> LeanbackActivity::class.java
        }

        // TODO 切换时变化生硬
        startActivity(Intent(this, activityClass).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        })

        finish()
    }
}
