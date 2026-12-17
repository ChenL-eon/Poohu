package com.poohu.app.data.remote

import com.poohu.app.data.repository.UpdateRepository
import com.poohu.app.data.update.AppUpdate
import com.poohu.app.data.update.VersionComparator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/**
 * 从 GitHub Releases 检查更新。
 *
 * 不引入 Retrofit/OkHttp，直接用 HttpURLConnection + org.json（Android 自带），
 * 只为这一个公开只读接口增加依赖不划算。
 *
 * 注意：仓库目前发布的都是预发布版（prerelease），GitHub 的 /releases/latest 会跳过预发布版（全是预发布时直接 404），
 * 所以这里拉列表接口，取最新一条非草稿 release 作为候选版本。
 */
class GitHubUpdateRepository(
    private val owner: String = "ChenL-eon",
    private val repo: String = "Poohu",
) : UpdateRepository {

    override suspend fun checkForUpdate(currentVersion: String): AppUpdate? = withContext(Dispatchers.IO) {
        val url = URL("https://api.github.com/repos/$owner/$repo/releases?per_page=20")
        val connection = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 10_000
            readTimeout = 10_000
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("User-Agent", "Poohu/$currentVersion")
        }
        try {
            val code = connection.responseCode
            if (code != HttpURLConnection.HTTP_OK) throw IOException("GitHub 返回 HTTP $code")
            val body = connection.inputStream.bufferedReader().use { it.readText() }
            findNewerRelease(body, currentVersion)
        } finally {
            connection.disconnect()
        }
    }

    /** 解析 releases 列表 JSON（按创建时间倒序），返回第一条比 [currentVersion] 新的非草稿版本。 */
    internal fun findNewerRelease(json: String, currentVersion: String): AppUpdate? {
        val releases = JSONArray(json)
        for (i in 0 until releases.length()) {
            val item = releases.getJSONObject(i)
            if (item.optBoolean("draft", false)) continue
            val tag = item.optString("tag_name").trim()
            if (tag.isEmpty()) continue
            val version = tag.removePrefix("v").removePrefix("V")
            if (VersionComparator.compare(version, currentVersion) <= 0) continue

            var apkUrl: String? = null
            val assets = item.optJSONArray("assets")
            if (assets != null) {
                for (j in 0 until assets.length()) {
                    val asset = assets.getJSONObject(j)
                    if (asset.optString("name").endsWith(".apk", ignoreCase = true)) {
                        apkUrl = asset.optString("browser_download_url").ifBlank { null }
                        break
                    }
                }
            }
            return AppUpdate(
                version = version,
                title = item.optString("name").ifBlank { tag },
                notes = item.optString("body").trim(),
                releaseUrl = item.optString("html_url"),
                apkUrl = apkUrl,
            )
        }
        return null
    }
}