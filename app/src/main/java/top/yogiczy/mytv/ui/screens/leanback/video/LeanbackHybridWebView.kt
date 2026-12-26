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
 * 混合线路：用系统 WebView 播放央视网 / 央视频 / 芒果TV / 新蓝网 / 深圳TV / 广东台等官方网页直播。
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

private fun jsEscape(value: String): String =
    value.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", " ")

/** 拦截统计 / 广告脚本，降低低性能电视盒子的网页加载负担（不拦任何 CDN / 视频资源）。 */
private val BLOCKED_URL_PARTS = listOf(
    "hm.baidu.com",
    "cnzz.com",
    "umeng.com",
    "google-analytics",
    "googlesyndication",
    "doubleclick",
)

private fun emptyResponse(): WebResourceResponse =
    WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))

/**
 * 注入脚本：自动播放 + 分站点全屏。
 * 关键点（来自生产项目验证）：
 *  - 递归扫描 shadow DOM，央视频 / 新蓝网播放器常挂在 shadowRoot 内；
 *  - 全屏优先用原生触摸（dispatchTouchEvent），很多播放器不响应 JS .click()；
 *  - 央视频要等画面稳定播放（readyState>=3 且 currentTime>1）后再触发，避免卡画面；
 *  - 央视网 CNT 播放器监听 F 键，连续按 F 进入全屏；
 *  - MutationObserver 监听动态插入的 video。
 */
private fun buildAutoPlayJs(extra: String): String {
    val escaped = jsEscape(extra)
    return """(function(){
if(window.__iptvHybridReady){return;}
window.__iptvHybridReady=true;
var extra="$escaped";
var bridge=window.IPTVBridge;
var fsAttempts=0;
var strategy='generic';
var href=String(location.href||'').toLowerCase();
if(href.indexOf('yangshipin.cn')>=0||href.indexOf('yangshipin')>=0)strategy='yangshipin';
else if(href.indexOf('mgtv.com')>=0)strategy='mgtv';
else if(href.indexOf('gdtv.cn')>=0)strategy='gdtv';
else if(href.indexOf('cctv.com')>=0||href.indexOf('cntv.cn')>=0)strategy='cctv';
else if(href.indexOf('cztv.com')>=0)strategy='cztv';
else if(href.indexOf('sztv.com.cn')>=0)strategy='sztv';

function cls(e){
  if(!e||!e.className)return '';
  if(typeof e.className==='string')return e.className;
  if(e.className.baseVal)return e.className.baseVal;
  return String(e.className);
}
function visible(e){
  try{
    var r=e.getBoundingClientRect(),s=getComputedStyle(e);
    return r.width>2&&r.height>2&&s.display!=='none'&&s.visibility!=='hidden'&&Number(s.opacity)>0.05;
  }catch(err){return false;}
}
function text(e){return (e.innerText||e.textContent||'').replace(/\s+/g,' ').trim();}
function inFullscreen(){return !!(document.fullscreenElement||document.webkitFullscreenElement||window.__iptvNativeFullscreen);}
function clickEl(e){try{e.click();return true;}catch(err){return false;}}
function touchEl(e){
  if(!bridge||!bridge.touch||!visible(e))return false;
  try{var r=e.getBoundingClientRect();bridge.touch(r.left+r.width/2,r.top+r.height/2,window.innerWidth,window.innerHeight);return true;}
  catch(err){return false;}
}
function pressF(){if(!bridge||!bridge.pressFullscreenKey||fsAttempts>=14)return;fsAttempts++;bridge.pressFullscreenKey();}

/* 在所有元素（含 shadowRoot）里按 class 关键字找可见元素 */
function findByClass(names){
  function scan(list){
    for(var i=0;i<list.length;i++){
      var e=list[i],c=cls(e);
      for(var k=0;k<names.length;k++){if(c.indexOf(names[k])>=0&&visible(e))return e;}
      if(e.shadowRoot){var hit=scan(e.shadowRoot.querySelectorAll('*'));if(hit)return hit;}
    }
    return null;
  }
  return scan(document.getElementsByTagName('*'));
}

/* 选台：#wvtv=分类 频道名 */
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
    for(var i=0;i<nodes.length;i++){
      var el=nodes[i];if(!visible(el))continue;var t=text(el);if(!t)continue;
      if(t===name||(t.indexOf(name)>=0&&t.length<=name.length+4)){if(!best||t.length<text(best).length)best=el;}
    }
    if(best)clickEl(best);
  },catEl?900:0);
}

/* 全屏触发去重 */
function markFs(){if(window.__iptvFsTriggered)return false;window.__iptvFsTriggered=true;return true;}

/* 央视网：连续按 F（CNT 播放器监听 keydown f） */
function scheduleF(){
  if(!markFs())return;
  var n=0;
  var t=setInterval(function(){
    n++;
    if(inFullscreen()){clearInterval(t);return;}
    pressF();
    if(n>=14)clearInterval(t);
  },900);
}

/* 广东台：找 prism-fullscreen-btn，用真实触摸点击 */
function scheduleGdtv(){
  if(!markFs())return;
  var n=0;
  var t=setInterval(function(){
    n++;
    if(inFullscreen()){clearInterval(t);return;}
    var btn=findByClass(['prism-fullscreen-btn','fullscreen-btn']);
    if(btn&&touchEl(btn)){clearInterval(t);return;}
    if(n>=24){clearInterval(t);pressF();}
  },500);
}

/* 芒果TV：触摸播放器层 */
function scheduleMgtv(){
  if(!markFs())return;
  var n=0;
  var t=setInterval(function(){
    n++;
    if(inFullscreen()){clearInterval(t);return;}
    var el=findByClass(['mango-kerne-layer','kernel-container','mango-player']);
    if(el&&touchEl(el)){clearInterval(t);return;}
    if(n>=30)clearInterval(t);
  },500);
}

/* 央视频：先等画面稳定，再触摸播放器容器触发全屏 */
function scheduleYangshipin(video){
  if(window.__iptvStableWait)return;
  window.__iptvStableWait=true;
  var stable=0,n=0;
  var t=setInterval(function(){
    n++;
    var v=video||window.__iptvVideo;
    if(!v){if(n>=50){clearInterval(t);forceYangshipin();}return;}
    var ready=v.readyState||0,cur=v.currentTime||0;
    if(ready>=3&&cur>1)stable++;else stable=0;
    if(stable>=3){
      clearInterval(t);
      setTimeout(forceYangshipin,1200);
      return;
    }
    if(n>=60){clearInterval(t);forceYangshipin();}
  },500);
}
function forceYangshipin(){
  if(!markFs())return;
  var n=0;
  var t=setInterval(function(){
    n++;
    if(inFullscreen()){clearInterval(t);return;}
    var el=findByClass(['video-con','c-container','video-js','vjs-big-play-button']);
    if(el&&touchEl(el)){clearInterval(t);return;}
    if(n>=20){clearInterval(t);pressF();}
  },600);
}

/* 新蓝网 / 深圳TV / 通用：找全屏按钮真实触摸，否则按 F */
function scheduleGeneric(){
  if(!markFs())return;
  var n=0;
  var t=setInterval(function(){
    n++;
    if(inFullscreen()){clearInterval(t);return;}
    var btn=findByClass(['prism-fullscreen-btn','vjs-fullscreen-control','fullscreen-btn','fullScreen','full-screen','fullscreen']);
    if(btn&&touchEl(btn)){clearInterval(t);return;}
    if(n>=12){clearInterval(t);pressF();}
  },800);
}

function onPlaying(v){
  if(window.__iptvFsTriggered||window.__iptvStableWait)return;
  if(strategy==='cctv')scheduleF();
  else if(strategy==='gdtv')scheduleGdtv();
  else if(strategy==='mgtv')scheduleMgtv();
  else if(strategy==='yangshipin')scheduleYangshipin(v);
  else scheduleGeneric();
}

/* 递归扫描 video（含 shadow DOM） */
function scanVideos(node){
  if(!node)return;
  if(node.tagName==='VIDEO')setupVideo(node);
  if(node.getElementsByTagName){
    var vs=node.getElementsByTagName('video');
    for(var i=0;i<vs.length;i++)setupVideo(vs[i]);
  }
  if(node.shadowRoot)scanVideos(node.shadowRoot);
}
function setupVideo(v){
  if(!v||v.__iptvSetup)return;
  v.__iptvSetup=true;
  window.__iptvVideo=v;
  try{v.muted=false;v.volume=1;v.autoplay=true;v.defaultMuted=false;v.play();}catch(err){}
  /* 不强制 object-fit fill：部分站点会导致有声音无画面，交给全屏容器处理 */
  v.addEventListener('play',function(){onPlaying(v);});
  v.addEventListener('playing',function(){onPlaying(v);});
  if(!v.paused&&!v.ended)onPlaying(v);
}

function scan(){
  scanVideos(document.documentElement);
  selectChannel();
  /* 央视网 CNT 播放器 video 可能检测不到，直接按 F 兜底 */
  if(strategy==='cctv'&&!window.__iptvFsTriggered){scheduleF();}
}

setTimeout(scan,300);
setInterval(scan,1200);
if(window.MutationObserver){
  var observer=new MutationObserver(function(list){
    for(var i=0;i<list.length;i++){
      var nodes=list[i].addedNodes;
      for(var j=0;j<nodes.length;j++)scanVideos(nodes[j]);
    }
  });
  observer.observe(document.documentElement||document.body,{childList:true,subtree:true});
}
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
                // 优先用缓存：同频道二次进入近乎秒开，显著降低缓冲等待
                settings.cacheMode = WebSettings.LOAD_CACHE_ELSE_NETWORK
                // 以桌面浏览器身份访问，避免网页判定为移动端而跳转 App 下载页
                settings.userAgentString =
                    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
                        "(KHTML, like Gecko) Chrome/129.0.0.0 Safari/537.36"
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
                // 换台时重置注入标记，允许重新选台 / 重新触发全屏
                webView.evaluateJavascript(
                    "window.__iptvHybridReady=false;window.__iptvChannelSelected=false;" +
                        "window.__iptvFsTriggered=false;window.__iptvStableWait=false;" +
                        "window.__iptvVideo=null;",
                    null,
                )
                webView.stopLoading()
                webView.loadUrl(target.url)
            }
        },
    )
}
