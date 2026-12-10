package top.yogiczy.mytv.ui.screens.leanback.video

import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import top.yogiczy.mytv.utils.Logger

private val resolverLog = Logger.create("WebStreamResolver")

/**
 * 网页直播"取流器"：用一个隐藏 WebView 加载官方直播页，拦截页面真正请求的 m3u8，
 * 拿到后立刻回调给上层交给原生 Media3 播放器播放。
 *
 * 之所以不直接用 WebView 播放：实测央视网 / 央视频 / 新蓝网 / 芒果TV 的网页播放器
 * 全屏按钮都藏在 shadow DOM 里或是动态绘制的，JS 点击 / 按键都无法触达，且网页软解
 * 在低端电视盒子上卡顿明显。而这些页面请求的 m3u8 鉴权信息都在 URL 里，可被原生播放器
 * 直接播放，因此改为"网页取流 + 原生播放"，彻底解决全屏 / 卡顿 / 切台慢。
 */
class WebStreamResolver(private val context: Context) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private var webView: WebView? = null
    private var onResult: ((String?) -> Unit)? = null
    private var settled = false
    private val timeoutRunnable = Runnable { finish(null) }

    /** 这些 URL 里带 .m3u8 但不是真正的主播放流（统计 / 探测请求） */
    private fun isRealStream(url: String): Boolean {
        if (!url.contains(".m3u8", ignoreCase = true)) return false
        val lower = url.lowercase()
        if (lower.contains("p.data.cctv.com/play.")) return false
        if (lower.contains("analysis")) return false
        return true
    }

    @SuppressLint("SetJavaScriptEnabled")
    fun resolve(pageUrl: String, onResult: (String?) -> Unit) {
        cancel()
        this.onResult = onResult
        settled = false

        val view = WebView(context).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.databaseEnabled = true
            settings.javaScriptCanOpenWindowsAutomatically = true
            settings.useWideViewPort = true
            settings.loadWithOverviewMode = true
            settings.mediaPlaybackRequiresUserGesture = false
            settings.mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
            settings.cacheMode = WebSettings.LOAD_NO_CACHE
            settings.userAgentString =
                "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
                    "(KHTML, like Gecko) Chrome/129.0.0.0 Safari/537.36"
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView?, url: String?): Boolean = false

                override fun onLoadResource(view: WebView?, url: String?) {
                    super.onLoadResource(view, url)
                    if (!settled && url != null && isRealStream(url)) {
                        resolverLog.i("捕获到网页直播流: ${url.take(160)}")
                        finish(url)
                    }
                }

                override fun shouldInterceptRequest(
                    view: WebView?,
                    request: WebResourceRequest?,
                ): android.webkit.WebResourceResponse? {
                    val url = request?.url?.toString() ?: return null
                    if (!settled && isRealStream(url)) {
                        mainHandler.post { finish(url) }
                    }
                    return null
                }
            }
        }
        webView = view
        mainHandler.postDelayed(timeoutRunnable, 20_000L)
        try {
            view.loadUrl(pageUrl)
            resolverLog.i("开始取流: $pageUrl")
        } catch (e: Exception) {
            resolverLog.e("取流加载失败: ${e.message}")
            finish(null)
        }
    }

    private fun finish(streamUrl: String?) {
        if (settled) return
        settled = true
        mainHandler.removeCallbacks(timeoutRunnable)
        val cb = onResult
        onResult = null
        cb?.invoke(streamUrl)
        releaseWebView()
    }

    fun cancel() {
        mainHandler.removeCallbacks(timeoutRunnable)
        onResult = null
        settled = true
        releaseWebView()
    }

    private fun releaseWebView() {
        webView?.let { view ->
            mainHandler.post {
                try {
                    view.stopLoading()
                    view.destroy()
                } catch (_: Exception) {
                }
            }
        }
        webView = null
    }
}
