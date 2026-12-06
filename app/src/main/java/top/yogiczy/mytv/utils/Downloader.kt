package top.yogiczy.mytv.utils

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Interceptor
import okhttp3.OkHttpClient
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

    suspend fun downloadTo(url: String, filePath: String, onProgressCb: ((Int) -> Unit)?) =
        withContext(Dispatchers.IO) {
            // 代理链接优先，失败时回退源站直链，避免代理失效导致更新彻底不可用
            val candidates = mutableListOf(url)
            if (url.startsWith(Constants.GITHUB_PROXY)) {
                candidates.add(url.removePrefix(Constants.GITHUB_PROXY))
            }

            var lastError: Exception? = null
            for (candidate in candidates) {
                try {
                    downloadOnce(candidate, filePath, onProgressCb)
                    return@withContext
                } catch (ex: Exception) {
                    log.e("下载地址失败: $candidate", ex)
                    lastError = ex
                }
            }
            throw Exception("下载文件失败，请检查网络连接", lastError)
        }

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
