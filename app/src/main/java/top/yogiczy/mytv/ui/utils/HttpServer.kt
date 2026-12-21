package top.yogiczy.mytv.ui.utils

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.os.Debug
import android.widget.Toast
import com.koushikdutta.async.AsyncServer
import com.koushikdutta.async.http.body.JSONObjectBody
import com.koushikdutta.async.http.body.MultipartFormDataBody
import com.koushikdutta.async.http.server.AsyncHttpServer
import com.koushikdutta.async.http.server.AsyncHttpServerRequest
import com.koushikdutta.async.http.server.AsyncHttpServerResponse
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import top.yogiczy.mytv.AppGlobal
import top.yogiczy.mytv.R
import top.yogiczy.mytv.data.repositories.epg.EpgRepository
import top.yogiczy.mytv.data.repositories.iptv.IptvRepository
import top.yogiczy.mytv.data.utils.Constants
import top.yogiczy.mytv.ui.screens.leanback.video.player.PlayerDiagnostics
import top.yogiczy.mytv.utils.ApkInstaller
import top.yogiczy.mytv.utils.Loggable
import top.yogiczy.mytv.utils.Logger
import java.io.File
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.SocketException

object HttpServer : Loggable() {
    private const val SERVER_PORT = 10481

    private val uploadedApkFile = File(AppGlobal.cacheDir, "uploaded_apk.apk").apply {
        deleteOnExit()
    }

    private var showToast: (String) -> Unit = { }
    private lateinit var appContext: Context
    private val startTimeMs = System.currentTimeMillis()

    // 设置被 WebUI 推送修改后自增；TV 设置页监听它即可实时刷新，无需重启
    private val _settingsRevision = MutableStateFlow(0)
    val settingsRevision: StateFlow<Int> = _settingsRevision

    val serverUrl: String by lazy {
        "http://${getLocalIpAddress()}:${SERVER_PORT}"
    }

    fun start(context: Context, showToast: (String) -> Unit) {
        appContext = context.applicationContext
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val server = AsyncHttpServer()
                server.listen(AsyncServer.getDefault(), SERVER_PORT)

                server.get("/") { _, response ->
                    handleRawResource(response, context, "text/html", R.raw.index)
                }
                server.get("/index_css.css") { _, response ->
                    handleRawResource(response, context, "text/css", R.raw.index_css)
                }
                server.get("/index_js.js") { _, response ->
                    handleRawResource(response, context, "text/javascript", R.raw.index_js)
                }

                server.get("/api/settings") { _, response ->
                    handleGetSettings(response)
                }

                server.post("/api/settings") { request, response ->
                    handleSetSettings(request, response)
                }

                server.post("/api/upload/apk") { request, response ->
                    handleUploadApk(request, response, context)
                }

                server.get("/api/diag") { _, response -> handleDiagnostics(response) }

                server.post("/api/upload/m3u") { request, response ->
                    handleUploadM3u(request, response, context)
                }

                server.get("/api/backup") { _, response -> handleBackup(response) }

                server.post("/api/restore") { request, response ->
                    handleRestore(request, response)
                }

                HttpServer.showToast = showToast
                log.i("服务已启动: 0.0.0.0:${SERVER_PORT}")
            } catch (ex: Exception) {
                log.e("服务启动失败: ${ex.message}", ex)
                launch(Dispatchers.Main) {
                    Toast.makeText(context, "设置服务启动失败", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun wrapResponse(response: AsyncHttpServerResponse) = response.apply {
        headers.set(
            "Access-Control-Allow-Methods", "POST, GET, DELETE, PUT, OPTIONS"
        )
        headers.set("Access-Control-Allow-Origin", "*")
        headers.set(
            "Access-Control-Allow-Headers", "Origin, Content-Type, X-Auth-Token"
        )
    }

    private fun handleRawResource(
        response: AsyncHttpServerResponse,
        context: Context,
        contentType: String,
        id: Int,
    ) {
        wrapResponse(response).apply {
            setContentType(contentType)
            send(context.resources.openRawResource(id).readBytes().decodeToString())
        }
    }

    private fun handleGetSettings(response: AsyncHttpServerResponse) {
        // 直播源 M3U 内嵌的 x-tvg-url 作为可发现的节目单地址返回给网页端
        val discoveredEpgUrl = runBlocking { IptvRepository().discoverEpgUrl() } ?: ""
        wrapResponse(response).apply {
            setContentType("application/json")
            send(
                Json.encodeToString(
                    AllSettings(
                        appTitle = Constants.APP_TITLE,
                        appRepo = Constants.APP_REPO,
                        appVersion = runCatching {
                            @Suppress("DEPRECATION")
                            appContext.packageManager.getPackageInfo(appContext.packageName, 0).versionName
                        }.getOrNull() ?: "",
                        iptvSourceUrl = SP.iptvSourceUrl,
                        epgUseEmbedded = SP.epgUseEmbedded,
                        epgXmlUrl = SP.epgXmlUrl,
                        videoPlayerUserAgent = SP.videoPlayerUserAgent,
                        discoveredEpgUrl = discoveredEpgUrl,
                        logHistory = Logger.history,
                    )
                )
            )
        }
    }

    private fun handleSetSettings(
        request: AsyncHttpServerRequest,
        response: AsyncHttpServerResponse,
    ) {
        val body = request.getBody<JSONObjectBody>().get()

        // 网页端按字段单独推送，未提交的字段保持原样，避免直播源/EPG/UA 互相覆盖
        body.opt("iptvSourceUrl")?.toString()?.let { input ->
            // 输入框不回显当前值，留空推送即恢复默认；不能直接写空串，否则直播源加载失败
            val iptvSourceUrl = input.ifBlank { Constants.IPTV_SOURCE_URL }
            if (SP.iptvSourceUrl != iptvSourceUrl) {
                SP.iptvSourceUrl = iptvSourceUrl
                // 记录到历史，推送成功后 TV 端「历史直播源」可直接看到带编号的自定义源
                if (iptvSourceUrl != Constants.IPTV_SOURCE_URL) {
                    SP.iptvSourceUrlHistoryList = SP.iptvSourceUrlHistoryList + iptvSourceUrl
                }
                IptvRepository().clearCache()
            }
        }

        body.opt("epgUseEmbedded")?.toString()?.toBooleanStrictOrNull()?.let { epgUseEmbedded ->
            SP.epgUseEmbedded = epgUseEmbedded
            EpgRepository().clearCache()
        }

        body.opt("epgXmlUrl")?.toString()?.let { input ->
            // 同上：输入框留空推送即恢复默认
            val epgXmlUrl = input.ifBlank { Constants.EPG_XML_URL }
            if (SP.epgXmlUrl != epgXmlUrl) {
                SP.epgXmlUrl = epgXmlUrl
                if (epgXmlUrl != Constants.EPG_XML_URL) {
                    SP.epgXmlUrlHistoryList = SP.epgXmlUrlHistoryList + epgXmlUrl
                }
                EpgRepository().clearCache()
            }
        }

        body.opt("videoPlayerUserAgent")?.toString()?.let { videoPlayerUserAgent ->
            SP.videoPlayerUserAgent = videoPlayerUserAgent
        }

        // 通知设置页立即重读 SP，直播源/节目单推送后 TV 界面即时显示新值
        _settingsRevision.value++

        wrapResponse(response).send("success")
    }

    private fun handleUploadApk(
        request: AsyncHttpServerRequest,
        response: AsyncHttpServerResponse,
        context: Context,
    ) {
        val body = request.getBody<MultipartFormDataBody>()

        val os = uploadedApkFile.outputStream()
        val contentLength = request.headers["Content-Length"]?.toLong() ?: 1
        var hasReceived = 0L

        body.setMultipartCallback { part ->
            if (part.isFile) {
                body.setDataCallback { _, bb ->
                    val byteArray = bb.allByteArray
                    hasReceived += byteArray.size
                    showToast("正在接收文件: ${(hasReceived * 100f / contentLength).toInt()}%")
                    os.write(byteArray)
                }
            }
        }

        body.setEndCallback {
            showToast("文件接收完成")
            body.dataEmitter.close()
            os.flush()
            os.close()
            ApkInstaller.installApk(context, uploadedApkFile.path)
        }

        wrapResponse(response).send("success")
    }

    private fun handleDiagnostics(response: AsyncHttpServerResponse) {
        val activityManager = appContext.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val memoryInfo = ActivityManager.MemoryInfo().also { activityManager?.getMemoryInfo(it) }
        val runtime = Runtime.getRuntime()

        val diag = DiagnosticsInfo(
            appVersion = "${Build.VERSION.RELEASE} / SDK ${Build.VERSION.SDK_INT}",
            device = "${Build.BRAND} ${Build.MODEL}",
            uptimeSeconds = (System.currentTimeMillis() - startTimeMs) / 1000,
            javaHeapUsedMb = (runtime.totalMemory() - runtime.freeMemory()) / 1024 / 1024,
            nativeHeapUsedMb = Debug.getNativeHeapAllocatedSize() / 1024 / 1024,
            availableMemoryMb = memoryInfo.availMem / 1024 / 1024,
            lowMemory = memoryInfo.lowMemory,
            cacheFiles = AppGlobal.cacheDir.listFiles()?.size ?: 0,
            cacheSizeMb = (AppGlobal.cacheDir.listFiles()?.sumOf { it.length() } ?: 0L) / 1024 / 1024,
            logCount = Logger.history.size,
            player = PlayerDiagnostics.get(),
        )

        wrapResponse(response).apply {
            setContentType("application/json")
            send(Json.encodeToString(diag))
        }
    }

    private fun handleUploadM3u(
        request: AsyncHttpServerRequest,
        response: AsyncHttpServerResponse,
        context: Context,
    ) {
        val body = request.getBody<MultipartFormDataBody>()
        val target = File(AppGlobal.cacheDir, "uploaded_source.m3u")
        val os = target.outputStream()

        body.setMultipartCallback { part ->
            if (part.isFile) {
                body.setDataCallback { _, bb -> os.write(bb.allByteArray) }
            }
        }
        body.setEndCallback {
            runCatching {
                os.flush()
                os.close()
                SP.iptvSourceUrl = "local:${target.name}"
                IptvRepository().clearCache()
                CoroutineScope(Dispatchers.Main).launch {
                    Toast.makeText(context, "本地直播源已推送，请重启应用", Toast.LENGTH_SHORT).show()
                }
            }.onFailure { ex ->
                log.e("保存本地直播源失败", ex)
            }
        }

        wrapResponse(response).send("success")
    }

    private fun handleBackup(response: AsyncHttpServerResponse) {
        val prefs = SP.getInstance(appContext).all
            .mapValues { it.value?.toString() ?: "" }
        wrapResponse(response).apply {
            setContentType("application/json")
            send(Json.encodeToString(prefs))
        }
    }

    private fun handleRestore(request: AsyncHttpServerRequest, response: AsyncHttpServerResponse) {
        val body = request.getBody<JSONObjectBody>().get()
        val editor = SP.getInstance(appContext).edit()
        val current = SP.getInstance(appContext).all

        body.keys().forEach { key ->
            val raw = body.get(key).toString()
            when (val original = current[key]) {
                is Boolean -> editor.putBoolean(key, raw.toBooleanStrictOrNull() ?: original)
                is Int -> editor.putInt(key, raw.toIntOrNull() ?: original)
                is Long -> editor.putLong(key, raw.toLongOrNull() ?: original)
                is Float -> editor.putFloat(key, raw.toFloatOrNull() ?: original)
                is Set<*> -> editor.putStringSet(
                    key,
                    raw.trim('[', ']').split(',').map { it.trim().trim('"') }.toSet()
                )
                else -> editor.putString(key, raw)
            }
        }
        editor.apply()

        wrapResponse(response).send("success")
    }

    private fun getLocalIpAddress(): String {
        val defaultIp = "0.0.0.0"

        try {
            val en = NetworkInterface.getNetworkInterfaces()
            while (en.hasMoreElements()) {
                val intf = en.nextElement()
                val enumIpAddr = intf.inetAddresses
                while (enumIpAddr.hasMoreElements()) {
                    val inetAddress = enumIpAddr.nextElement()
                    if (!inetAddress.isLoopbackAddress && inetAddress is Inet4Address) {
                        return inetAddress.hostAddress ?: defaultIp
                    }
                }
            }
            return defaultIp
        } catch (ex: SocketException) {
            log.e("IP Address: ${ex.message}", ex)
            return defaultIp
        }
    }
}

@Serializable
private data class AllSettings(
    val appTitle: String,
    val appRepo: String,
    val appVersion: String = "",
    val iptvSourceUrl: String,
    val epgUseEmbedded: Boolean = false,
    val epgXmlUrl: String,
    val videoPlayerUserAgent: String,
    val discoveredEpgUrl: String = "",

    val logHistory: List<Logger.HistoryItem>,
)

@Serializable
private data class DiagnosticsInfo(
    val appVersion: String,
    val device: String,
    val uptimeSeconds: Long,
    val javaHeapUsedMb: Long,
    val nativeHeapUsedMb: Long,
    val availableMemoryMb: Long,
    val lowMemory: Boolean,
    val cacheFiles: Int,
    val cacheSizeMb: Long,
    val logCount: Int,
    val player: PlayerDiagnostics.Snapshot,
)