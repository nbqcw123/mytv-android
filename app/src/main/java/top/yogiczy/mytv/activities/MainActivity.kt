package top.yogiczy.mytv.activities

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import top.yogiczy.mytv.ui.utils.SP

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val activityClass = when (SP.appDeviceDisplayType) {
            SP.AppDeviceDisplayType.PAD -> PadActivity::class.java
            // LEANBACK / MOBILE(旧兼容) 一律进 TV 界面
            else -> LeanbackActivity::class.java
        }

        // 同 task 内直接启动目标界面，避免 FLAG_ACTIVITY_NEW_TASK 额外创建 task 拖慢冷启动；
        // 使用与 tv_banner 一致的黑色主题消除中转白屏。目标 Activity 会重置日志历史。
        startActivity(Intent(this, activityClass))
        finish()
    }
}
