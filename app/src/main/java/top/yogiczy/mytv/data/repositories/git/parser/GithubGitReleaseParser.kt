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
        val apkAsset = assets.firstOrNull { asset ->
            val name = asset.jsonObject["name"]?.jsonPrimitive?.content ?: ""
            name.endsWith(".apk", ignoreCase = true)
        } ?: assets.firstOrNull()

        return GitRelease(
            version = json.getValue("tag_name").jsonPrimitive.content.removePrefix("v"),
            // 更新文件直接映射到本仓库 Release 资产，不再经过失效的 ghproxy 代理
            downloadUrl = apkAsset?.jsonObject?.get("browser_download_url")?.jsonPrimitive?.content
                ?: throw Exception("Release 中没有可下载的 APK 资产"),
            description = json.getValue("body").jsonPrimitive.content
        )
    }
}