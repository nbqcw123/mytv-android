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
import java.io.ByteArrayInputStream

private val resolverLog = Logger.create("WebStreamResolver")

/**
 * 注入到隐藏取流 WebView 的静音脚本：取流 WebView 虽不可见，但网页自动播放仍会漏出声音，
 * 造成"声音先出来"。这里覆盖 video.play 强制静音，并用定时器兜住动态创建的 video。
 */
private const val SILENCE_JS = """
(function(){
  if (window.__wvtSilenced) return;
  window.__wvtSilenced = true;
  try {
    var origPlay = HTMLMediaElement.prototype.play;
    HTMLMediaElement.prototype.play = function(){
      try { this.muted = true; this.volume = 0; this.defaultMuted = true; } catch(e) {}
      try { return origPlay.apply(this, arguments); } catch(e) { return Promise.resolve(); }
    };
  } catch(e) {}
  setInterval(function(){
    try {
      var vs = document.querySelectorAll('video');
      for (var i = 0; i < vs.length; i++) { vs[i].muted = true; vs[i].volume = 0; }
    } catch(e) {}
  }, 150);
})();
"""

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

    /** 取流阶段不需要图片，按 URL 后缀判断以兼容低版本 Android */
    private fun isImageResource(url: String): Boolean {
        val path = url.substringBefore("?").lowercase()
        return listOf(".png", ".jpg", ".jpeg", ".gif", ".webp", ".bmp", ".svg", ".ico")
            .any { path.endsWith(it) }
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
            // 取流只需要网页 JS 发出的 m3u8 请求，屏蔽图片等资源可显著缩短首屏时间
            settings.blockNetworkImage = true
            settings.loadsImagesAutomatically = false
            settings.userAgentString =
                "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
                    "(KHTML, like Gecko) Chrome/129.0.0.0 Safari/537.36"
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView?, url: String?): Boolean = false

                override fun onPageStarted(view: WebView?, url: String?, favicon: android.graphics.Bitmap?) {
                    super.onPageStarted(view, url, favicon)
                    // 文档创建早期注入静音脚本，抢在网页播放器自动播放之前
                    view?.evaluateJavascript(SILENCE_JS, null)
                }

                override fun onPageFinished(view: WebView?, url: String?) {
                    super.onPageFinished(view, url)
                    // 文档就绪后再注入一次兜底（脚本幂等），确保进入正确上下文
                    view?.evaluateJavascript(SILENCE_JS, null)
                }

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
                    // 图片等静态资源直接丢弃，减少取流阶段的带宽与解码开销
                    if (request.method == "GET" && isImageResource(url)) {
                        return android.webkit.WebResourceResponse("image/png", "utf-8", ByteArrayInputStream(ByteArray(0)))
                    }
                    return null
                }
            }
        }
        webView = view
        mainHandler.postDelayed(timeoutRunnable, 12_000L)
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
