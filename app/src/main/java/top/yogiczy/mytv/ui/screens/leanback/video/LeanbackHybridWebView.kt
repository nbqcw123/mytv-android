package top.yogiczy.mytv.ui.screens.leanback.video

import android.annotation.SuppressLint
import android.app.Activity
import android.content.ContextWrapper
import android.graphics.Color as AndroidColor
import android.os.SystemClock
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.viewinterop.AndroidView
import top.yogiczy.mytv.utils.Logger
import java.io.ByteArrayInputStream

/**
 * 混合线路：用系统 WebView 播放央视网 / 央视频 / 芒果TV / 新蓝网等官方网页直播。
 * 线路地址格式：webview://https://...
 * 需要自动选台时追加：#wvtv=分类 频道名（加载前会剥离，不会发给网站）
 */
private val hybridLog = Logger.create("HybridWebView")

private data class HybridTarget(val url: String, val extra: String)

private fun parseHybridTarget(raw: String): HybridTarget {
    val value = raw.removePrefix("webview://")
    val marker = "#wvtv="
    val index = value.indexOf(marker)
    return if (index >= 0) {
        HybridTarget(value.substring(0, index), value.substring(index + marker.length).trim())
    } else {
        HybridTarget(value, "")
    }
}

/** 拦截统计 / 广告脚本，降低低性能电视盒子的网页加载负担。 */
private val BLOCKED_URL_PARTS = listOf(
    "hm.baidu.com",
    "cnzz.com",
    "umeng.com",
    "gator.volces.com",
    "lf3-data.volccdn.com",
    "__aplus",
    "googlesyndication",
    "doubleclick",
    "google-analytics",
)

private fun emptyResponse(): WebResourceResponse =
    WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))

/** 注入脚本：自动播放、静音解除、自动选台、自动全屏。 */
private fun buildAutoPlayJs(extra: String): String {
    val escaped = extra.replace("\\", "\\\\").replace("\"", "\\\"")
    return """(function(){
if(window.__iptvHybridReady){return;}
window.__iptvHybridReady=true;
var extra="$escaped";
var fsTries=0;
var bridge=window.IPTVBridge;
function visible(el){try{var r=el.getBoundingClientRect();var s=window.getComputedStyle(el);return r.width>4&&r.height>4&&s.display!=='none'&&s.visibility!=='hidden'&&Number(s.opacity)>0.05;}catch(e){return false;}}
function text(el){return (el.innerText||el.textContent||'').replace(/\s+/g,' ').trim();}
function inFullscreen(){return !!(document.fullscreenElement||document.webkitFullscreenElement||window.__iptvNativeFullscreen);}
function clickEl(el){try{el.click();return true;}catch(e){return false;}}
function selectChannel(){
if(!extra||window.__iptvChannelSelected)return;
window.__iptvChannelSelected=true;
var parts=extra.split(' ');
var category=parts.length>1?parts[0]:'';
var name=parts.length>1?parts.slice(1).join(' '):parts[0];
var all=document.querySelectorAll('a,button,span,div,li,p');
var catEl=null;
for(var i=0;i<all.length;i++){var el=all[i];if(visible(el)&&text(el)===category){catEl=el;break;}}
if(catEl)clickEl(catEl);
setTimeout(function(){
var nodes=document.querySelectorAll('a,button,span,div,li,p');
var best=null;
for(var i=0;i<nodes.length;i++){var el=nodes[i];if(!visible(el))continue;var t=text(el);if(!t)continue;if(t===name||(t.indexOf(name)>=0&&t.length<=name.length+4)){if(!best||t.length<text(best).length)best=el;}}
if(best)clickEl(best);
},catEl?1000:0);
}
function findFullscreenButton(){
var sels=['[class*="prism-fullscreen-btn"]','[class*="vjs-fullscreen-control"]','[class*="fullscreen-btn"]','[class*="fullScreen"]','[class*="full-screen"]','[class*="fullscreen"]','[title*="全屏"]','[aria-label*="全屏"]','[aria-label*="fullscreen"]'];
for(var s=0;s<sels.length;s++){var list=document.querySelectorAll(sels[s]);for(var i=0;i<list.length;i++){if(visible(list[i]))return list[i];}}
return null;
}
function requestFullscreen(){
if(inFullscreen())return;
var video=window.__iptvVideo||document.querySelector('video');
var btn=findFullscreenButton();
if(btn&&clickEl(btn)){fsTries++;return;}
if(video){var req=video.requestFullscreen||video.webkitRequestFullscreen||video.msRequestFullscreen;if(req){try{req.call(video);fsTries++;return;}catch(e){}}}
if(bridge&&bridge.pressFullscreenKey&&fsTries<12){bridge.pressFullscreenKey();fsTries++;}
}
function touchElement(el){if(!bridge||!bridge.touch)return false;var r=el.getBoundingClientRect();bridge.touch(r.left+r.width/2,r.top+r.height/2,window.innerWidth,window.innerHeight);return true;}
function touchMgtvPlayer(){
if(String(location.href||'').indexOf('mgtv.com')<0||window.__iptvMgtvTouched)return;
var list=document.querySelectorAll('[class*="mango-kerne-layer"],[class*="kernel-container"]');
for(var i=0;i<list.length;i++){if(visible(list[i])){window.__iptvMgtvTouched=true;touchElement(list[i]);return;}}
}
function setupVideo(video){
if(!video||video.__iptvSetup)return;
video.__iptvSetup=true;
window.__iptvVideo=video;
try{video.muted=false;video.volume=1;video.autoplay=true;video.defaultMuted=false;video.style.objectFit='fill';video.play();}catch(e){}
video.addEventListener('play',function(){setTimeout(requestFullscreen,1500);});
video.addEventListener('playing',function(){setTimeout(requestFullscreen,1200);});
if(!video.paused)setTimeout(requestFullscreen,1200);
}
function scan(){
var videos=document.querySelectorAll('video');
for(var i=0;i<videos.length;i++)setupVideo(videos[i]);
selectChannel();
touchMgtvPlayer();
if(window.__iptvVideo&&!inFullscreen()&&fsTries<12&&window.__iptvVideo.readyState>=2){requestFullscreen();}
}
setTimeout(scan,300);
setInterval(scan,1200);
})();"""
}

@SuppressLint("SetJavaScriptEnabled", "JavascriptInterface")
@Composable
fun LeanbackHybridWebView(
    modifier: Modifier = Modifier,
    url: String,
) {
    val webViewRef = remember { mutableStateOf<WebView?>(null) }
    val fullscreenContainerRef = remember { mutableStateOf<FrameLayout?>(null) }
    val exitFullscreenRef = remember { mutableStateOf<(() -> Unit)?>(null) }
    val isFullscreen = remember { mutableStateOf(false) }
    val currentUrlState = remember { mutableStateOf(url) }

    BackHandler(enabled = isFullscreen.value) {
        exitFullscreenRef.value?.invoke()
    }

    DisposableEffect(Unit) {
        onDispose {
            exitFullscreenRef.value?.invoke()
            webViewRef.value?.let { webView ->
                webView.stopLoading()
                webView.destroy()
            }
            webViewRef.value = null
            fullscreenContainerRef.value?.let { container ->
                (container.parent as? ViewGroup)?.removeView(container)
            }
            fullscreenContainerRef.value = null
            exitFullscreenRef.value = null
        }
    }

    AndroidView(
        modifier = modifier.background(Color.Black),
        factory = { context ->
            val activity = context as? Activity ?: (context as? ContextWrapper)?.baseContext as? Activity
            val container = FrameLayout(context).apply {
                visibility = View.GONE
                setBackgroundColor(AndroidColor.BLACK)
                isFocusableInTouchMode = true
            }
            fullscreenContainerRef.value = container
            (activity?.window?.decorView as? ViewGroup)?.addView(
                container,
                FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT,
                ),
            )

            var customView: View? = null
            var customViewCallback: WebChromeClient.CustomViewCallback? = null

            fun hideCustomView() {
                if (customView == null) return
                container.removeAllViews()
                container.visibility = View.GONE
                customViewCallback?.onCustomViewHidden()
                customView = null
                customViewCallback = null
                isFullscreen.value = false
                webViewRef.value?.evaluateJavascript("window.__iptvNativeFullscreen=false", null)
                hybridLog.i("混合模式：退出网页全屏")
            }

            exitFullscreenRef.value = { hideCustomView() }

            val webView = WebView(context).apply {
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

                addJavascriptInterface(object {
                    @JavascriptInterface
                    fun pressFullscreenKey() {
                        post {
                            requestFocus()
                            val downTime = SystemClock.uptimeMillis()
                            dispatchKeyEvent(
                                KeyEvent(downTime, downTime, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_F, 0),
                            )
                            dispatchKeyEvent(
                                KeyEvent(
                                    downTime,
                                    SystemClock.uptimeMillis(),
                                    KeyEvent.ACTION_UP,
                                    KeyEvent.KEYCODE_F,
                                    0,
                                ),
                            )
                        }
                    }

                    @JavascriptInterface
                    fun touch(cssX: Float, cssY: Float, cssWidth: Float, cssHeight: Float) {
                        post {
                            val scaleX = if (cssWidth > 0) width.toFloat() / cssWidth else 1f
                            val scaleY = if (cssHeight > 0) height.toFloat() / cssHeight else 1f
                            val x = cssX * scaleX
                            val y = cssY * scaleY
                            val downTime = SystemClock.uptimeMillis()
                            dispatchTouchEvent(
                                MotionEvent.obtain(downTime, downTime, MotionEvent.ACTION_DOWN, x, y, 0),
                            )
                            dispatchTouchEvent(
                                MotionEvent.obtain(
                                    downTime,
                                    SystemClock.uptimeMillis(),
                                    MotionEvent.ACTION_UP,
                                    x,
                                    y,
                                    0,
                                ),
                            )
                        }
                    }
                }, "IPTVBridge")

                webViewClient = object : WebViewClient() {
                    override fun shouldInterceptRequest(
                        view: WebView?,
                        request: WebResourceRequest?,
                    ): WebResourceResponse? {
                        val target = request?.url?.toString() ?: return null
                        if (BLOCKED_URL_PARTS.any { target.contains(it, ignoreCase = true) }) {
                            return emptyResponse()
                        }
                        return null
                    }

                    override fun onPageFinished(view: WebView?, pageUrl: String?) {
                        super.onPageFinished(view, pageUrl)
                        val extra = parseHybridTarget(currentUrlState.value).extra
                        view?.evaluateJavascript(buildAutoPlayJs(extra), null)
                        hybridLog.i("混合模式：网页版加载完成 $pageUrl")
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

                webChromeClient = object : WebChromeClient() {
                    override fun onShowCustomView(view: View?, callback: CustomViewCallback?) {
                        if (view == null) return
                        if (customView != null) {
                            callback?.onCustomViewHidden()
                            return
                        }
                        customView = view
                        customViewCallback = callback
                        container.removeAllViews()
                        container.addView(
                            view,
                            FrameLayout.LayoutParams(
                                FrameLayout.LayoutParams.MATCH_PARENT,
                                FrameLayout.LayoutParams.MATCH_PARENT,
                            ),
                        )
                        container.visibility = View.VISIBLE
                        container.bringToFront()
                        container.systemUiVisibility = (
                            View.SYSTEM_UI_FLAG_FULLSCREEN
                                or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                                or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                                or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                            )
                        activity?.window?.addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN)
                        isFullscreen.value = true
                        webViewRef.value?.evaluateJavascript("window.__iptvNativeFullscreen=true", null)
                        hybridLog.i("混合模式：进入网页全屏")
                    }

                    override fun onHideCustomView() {
                        hideCustomView()
                    }

                    override fun onProgressChanged(view: WebView?, newProgress: Int) {
                        super.onProgressChanged(view, newProgress)
                        if (newProgress == 100) {
                            view?.evaluateJavascript(
                                buildAutoPlayJs(parseHybridTarget(currentUrlState.value).extra),
                                null,
                            )
                        }
                    }
                }
            }
            webViewRef.value = webView
            webView
        },
        update = { webView ->
            currentUrlState.value = url
            val target = parseHybridTarget(url)
            if (webView.url != target.url) {
                hybridLog.i("混合模式：调用网页直播 ${target.url}")
                webView.stopLoading()
                webView.loadUrl(target.url)
            }
        },
    )
}
