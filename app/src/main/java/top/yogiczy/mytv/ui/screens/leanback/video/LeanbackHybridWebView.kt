package top.yogiczy.mytv.ui.screens.leanback.video

import android.annotation.SuppressLint
import android.graphics.Color as AndroidColor
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.viewinterop.AndroidView
import top.yogiczy.mytv.utils.Logger

/**
 * 混合线路：用系统 WebView 播放央视网/央视频网页版直播。
 * 线路地址格式：webview://https://...
 */
private val hybridLog = Logger.create("HybridWebView")

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun LeanbackHybridWebView(
    modifier: Modifier = Modifier,
    url: String,
) {
    val webViewRef = remember { androidx.compose.runtime.mutableStateOf<WebView?>(null) }

    DisposableEffect(Unit) {
        onDispose {
            webViewRef.value?.destroy()
            webViewRef.value = null
        }
    }

    AndroidView(
        modifier = modifier.background(Color.Black),
        factory = { context ->
            WebView(context).apply {
                setBackgroundColor(AndroidColor.BLACK)
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                settings.databaseEnabled = true
                settings.javaScriptCanOpenWindowsAutomatically = true
                settings.useWideViewPort = true
                settings.loadWithOverviewMode = true
                settings.mediaPlaybackRequiresUserGesture = false
                settings.mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
                settings.cacheMode = WebSettings.LOAD_DEFAULT
                // 以桌面浏览器身份访问，避免网页判定为移动端而跳转 App 下载页
                settings.userAgentString =
                    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
                        "(KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36 Edg/126.0.0.0"
                isHorizontalScrollBarEnabled = false
                isVerticalScrollBarEnabled = false
                webViewClient = object : WebViewClient() {
                    override fun onPageFinished(view: WebView?, pageUrl: String?) {
                        super.onPageFinished(view, pageUrl)
                        hybridLog.i("混合模式：央视频网页版加载完成 $pageUrl")
                    }

                    override fun onReceivedError(
                        view: WebView?,
                        errorCode: Int,
                        description: String?,
                        failingUrl: String?,
                    ) {
                        super.onReceivedError(view, errorCode, description, failingUrl)
                        hybridLog.e("混合模式：网页版加载失败($errorCode) $description $failingUrl")
                    }
                }
                webViewRef.value = this
            }
        },
        update = { webView ->
            val target = url.removePrefix("webview://")
            if (webView.url != target) {
                hybridLog.i("混合模式：调用央视频网页版 $target")
                webView.loadUrl(target)
            }
        },
    )
}
