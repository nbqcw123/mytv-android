package top.yogiczy.mytv.data.repositories.git

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import top.yogiczy.mytv.data.repositories.git.parser.GithubGitReleaseParser
import top.yogiczy.mytv.data.utils.Constants
import top.yogiczy.mytv.utils.Loggable
import java.util.concurrent.TimeUnit

class GitRepository : Loggable() {

    suspend fun latestRelease(url: String) = withContext(Dispatchers.IO) {
        // 主源失败时逐个回退，避免 TV 端因 api.github.com 不可达而检测不到更新
        val candidates = (listOf(url) + Constants.GIT_RELEASE_LATEST_URLS).distinct()
        val client = OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .build()

        var lastEx: Exception? = null
        for (candidate in candidates) {
            // jsdelivr 对分支文件有缓存，加时间戳绕过
            val url = if (candidate.contains("cdn.jsdelivr.net")) {
                "$candidate?t=${System.currentTimeMillis()}"
            } else {
                candidate
            }
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", "mytv-android")
                .build()
            try {
                client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        throw Exception("HTTP ${response.code}")
                    }
                    val body = response.body?.string()
                        ?: throw Exception("响应为空")
                    val release = GithubGitReleaseParser().parse(body)
                    log.d("获取最新发行版成功: $candidate -> ${release.version}")
                    return@withContext release
                }
            } catch (ex: Exception) {
                log.e("检测源失败: $candidate", ex)
                lastEx = ex
            }
        }
        throw Exception("获取最新发行版失败，请检查网络连接", lastEx)
    }
}
