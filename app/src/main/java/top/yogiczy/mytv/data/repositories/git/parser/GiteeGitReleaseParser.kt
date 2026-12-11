package top.yogiczy.mytv.data.repositories.git.parser

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import top.yogiczy.mytv.data.entities.GitRelease

class GiteeGitReleaseParser : GitReleaseParser {
    override fun isSupport(url: String): Boolean {
        return url.contains("gitee.com")
    }

    override suspend fun parse(data: String): GitRelease {
        val json = Json.parseToJsonElement(data).jsonObject

        val assets = json.getValue("assets").jsonArray
        // 单包：一个 APK 同时包含 TV / Pad / 手机界面，用设置里的「显示模式」切换
        val apkAsset = assets.firstOrNull { asset ->
            val name = asset.jsonObject["name"]?.jsonPrimitive?.content ?: ""
            name.endsWith(".apk", ignoreCase = true)
        } ?: assets.firstOrNull()

        return GitRelease(
            version = json.getValue("tag_name").jsonPrimitive.content.substring(1),
            downloadUrl = apkAsset?.jsonObject?.get("browser_download_url")?.jsonPrimitive?.content
                ?: throw Exception("Release 中没有可下载的 APK 资产"),
            description = json.getValue("body").jsonPrimitive.content
        )
    }
}