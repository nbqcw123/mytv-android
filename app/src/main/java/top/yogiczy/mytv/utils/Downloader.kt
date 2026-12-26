package top.yogiczy.mytv.utils

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Request
import okio.BufferedSource
import okio.ForwardingSource
import okio.buffer
import top.yogiczy.mytv.data.utils.Constants
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit

object Downloader : Loggable() {
    // 下载超时：代理链路常不可达，短连接超时让失败快速回退源站；读取超时给慢网留足时间
    private const val CONNECT_TIMEOUT_MS = 8_000L
    private const val READ_TIMEOUT_MS = 30_000L
    private const val WRITE_TIMEOUT_MS = 30_000L

    // 测速参数：并行拉取小块 APK 数据，按吞吐排序后下载
    private const val SPEED_TEST_CONNECT_TIMEOUT_MS = 5_000L
    private const val SPEED_TEST_READ_TIMEOUT_MS = 8_000L
    private const val SPEED_TEST_BYTES = 256 * 1024L

    private val MIRROR_PREFIXES = listOf(
        Constants.GITHUB_PROXY,
        "https://gh-proxy.com/",
        "https://ghfast.top/",
        "https://ghproxy.net/",
        "https://github.moeyy.xyz/",
    )

    private data class SpeedResult(val url: String, val bytesPerMs: Double)

    suspend fun downloadTo(
        url: String,
        filePath: String,
        onProgressCb: ((Int) -> Unit)?,
        onSpeedTestDone: (() -> Unit)? = null,
    ) = withContext(Dispatchers.IO) {
        val ranked = rankCandidates(buildCandidates(url))
        withContext(Dispatchers.Main) { onSpeedTestDone?.invoke() }

        var lastError: Exception? = null
        for (candidate in ranked) {
            try {
                log.d("使用更新节点: ${label(candidate)}")
                downloadOnce(candidate, filePath, onProgressCb)
                return@withContext
            } catch (ex: Exception) {
                log.e("下载地址失败: ${label(candidate)}", ex)
                lastError = ex
            }
        }
        throw Exception("下载文件失败，请检查网络连接", lastError)
    }

    /** 由下载链接生成候选节点：原代理、其它镜像、源站直链 */
    private fun buildCandidates(url: String): List<String> {
        val raw = MIRROR_PREFIXES.firstOrNull { url.startsWith(it) }
            ?.let { url.removePrefix(it) }
            ?: url

        val candidates = mutableListOf<String>()
        if (url != raw) candidates.add(url)
        MIRROR_PREFIXES.forEach { candidates.add(it + raw) }
        if (raw !in candidates) candidates.add(raw)
        return candidates.distinct()
    }

    /** 并行测速，结果按吞吐降序；失败的节点放到最后作为兜底 */
    private suspend fun rankCandidates(candidates: List<String>): List<String> =
        withContext(Dispatchers.IO) {
            log.d("开始测速更新节点，候选 ${candidates.size} 个")
            val results = candidates.map { candidate ->
                async {
                    var client: OkHttpClient? = null
                    try {
                        client = OkHttpClient.Builder()
                            .connectTimeout(SPEED_TEST_CONNECT_TIMEOUT_MS, TimeUnit.MILLISECONDS)
                            .readTimeout(SPEED_TEST_READ_TIMEOUT_MS, TimeUnit.MILLISECONDS)
                            .build()
                        val request = Request.Builder()
                            .url(candidate)
                            .header("Range", "bytes=0-${SPEED_TEST_BYTES - 1}")
                            .header("User-Agent", "mytv-android")
                            .build()
                        client.newCall(request).execute().use { response ->
                            if (!response.isSuccessful) return@async null
                            val body = response.body ?: return@async null
                            val start = System.currentTimeMillis()
                            val bytes = body.source().readByteArray(SPEED_TEST_BYTES)
                            val elapsed = (System.currentTimeMillis() - start).coerceAtLeast(1)
                            if (bytes.size < 1024) return@async null
                            if (bytes[0] != 'P'.toByte() || bytes[1] != 'K'.toByte()) return@async null
                            val speed = bytes.size.toDouble() / elapsed
                            log.d("测速 ${label(candidate)}: ${bytes.size}B/${elapsed}ms")
                            SpeedResult(candidate, speed)
                        }
                    } catch (ex: Exception) {
                        log.d("测速失败 ${label(candidate)}: ${ex.message}")
                        null
                    } finally {
                        client?.connectionPool?.evictAll()
                    }
                }
            }.awaitAll().filterNotNull()

            val ranked = results.sortedByDescending { it.bytesPerMs }.map { it.url }
            val rest = candidates.filterNot { it in ranked }
            log.d("测速完成，最快节点: ${ranked.firstOrNull()?.let { label(it) } ?: "无"}；顺序: ${(ranked + rest).joinToString { label(it) }}")
            ranked + rest
        }

    private fun label(url: String): String = url.removePrefix("https://").take(48)

    private fun downloadOnce(url: String, filePath: String, onProgressCb: ((Int) -> Unit)?) {
        log.d("下载文件: $url")
        val interceptor = Interceptor { chain ->
            val originalResponse = chain.proceed(chain.request())
            originalResponse.newBuilder()
                .body(DownloadResponseBody(originalResponse, onProgressCb)).build()
        }

        val client = OkHttpClient.Builder()
            .connectTimeout(CONNECT_TIMEOUT_MS, TimeUnit.MILLISECONDS)
            .readTimeout(READ_TIMEOUT_MS, TimeUnit.MILLISECONDS)
            .writeTimeout(WRITE_TIMEOUT_MS, TimeUnit.MILLISECONDS)
            .addNetworkInterceptor(interceptor)
            .build()
        val request = okhttp3.Request.Builder().url(url).build()

        with(client.newCall(request).execute()) {
            if (!isSuccessful) {
                throw Exception("下载文件失败: $code")
            }

            val file = File(filePath)
            FileOutputStream(file).use { fos -> fos.write(body!!.bytes()) }
        }
    }

    private class DownloadResponseBody(
        private val originalResponse: okhttp3.Response,
        private val onProgressCb: ((Int) -> Unit)?,
    ) : okhttp3.ResponseBody() {
        override fun contentLength() = originalResponse.body!!.contentLength()

        override fun contentType() = originalResponse.body?.contentType()

        override fun source(): BufferedSource {
            return object : ForwardingSource(originalResponse.body!!.source()) {
                var totalBytesRead = 0L

                override fun read(sink: okio.Buffer, byteCount: Long): Long {
                    val bytesRead = super.read(sink, byteCount)
                    if (bytesRead == -1L) return -1L
                    totalBytesRead += bytesRead
                    // contentLength 可能返回 -1（分块传输），避免算出负数进度
                    val length = contentLength()
                    if (length > 0) {
                        val progress = (totalBytesRead * 100 / length).toInt().coerceIn(0, 100)
                        // 进度写的是 Compose 状态，切到主线程更新，避免下载线程并发写状态
                        CoroutineScope(Dispatchers.Main).launch {
                            onProgressCb?.invoke(progress)
                        }
                    }
                    return bytesRead
                }
            }.buffer()
        }
    }
}
