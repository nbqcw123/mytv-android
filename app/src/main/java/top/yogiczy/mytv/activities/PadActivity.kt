package top.yogiczy.mytv.activities

import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import top.yogiczy.mytv.ui.PadApp
import top.yogiczy.mytv.ui.utils.HttpServer
import top.yogiczy.mytv.ui.utils.SP
import top.yogiczy.mytv.utils.Logger

class PadActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Logger.resetHistory()
        SP.appDeviceDisplayType = SP.AppDeviceDisplayType.PAD
        enableEdgeToEdge()

        setContent {
            PadApp(
                activity = this,
                onBackPressed = { finish() },
            )
        }

        HttpServer.start(applicationContext, showToast = {
            Toast.makeText(applicationContext, it, Toast.LENGTH_SHORT).show()
        })
    }
}
