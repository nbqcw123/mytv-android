package top.yogiczy.mytv.data.repositories.git.parser

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import top.yogiczy.mytv.data.entities.GitRelease
import top.yogiczy.mytv.data.utils.Constants

class GithubGitReleaseParser : GitReleaseParser {
    override fun isSupport(url: String): Boolean {
        return url.contains("github.com")
    }

    override suspend fun parse(data: String): GitRelease {
        val json = Json.parseToJsonElement(data).jsonObject
        val assets = json.getValue("assets").jsonArray
        // 单包：一个 APK 同时包含 TV / Pad / 手机界面，用设置里的「显示模式」切换
        val apkAsset = assets.firstOrNull { asset ->
            val name = asset.jsonObject["name"]?.jsonPrimitive?.content ?: ""
            name.endsWith(".apk", ignoreCase = true)
        } ?: assets.firstOrNull()

        val rawUrl = apkAsset?.jsonObject?.get("browser_download_url")?.jsonPrimitive?.content
            ?: throw Exception("Release 中没有可下载的 APK 资产")

        return GitRelease(
            version = json.getValue("tag_name").jsonPrimitive.content.removePrefix("v"),
            // APK 下载走加速代理；代理失败时 Downloader 会自动回退到源站直链
            downloadUrl = Constants.GITHUB_PROXY + rawUrl,
            description = json.getValue("body").jsonPrimitive.content
        )
    }
}