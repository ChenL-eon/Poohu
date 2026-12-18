package com.poohu.app.data.hupu

import com.poohu.app.data.model.HupuThreadDetail
import com.poohu.app.data.model.HupuThreadReply
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/**
 * 原生帖子详情数据源。
 *
 * 虎扑 PC 帖子页（bbs.hupu.com/{tid}.html 与 /{tid}-{page}.html）的
 * `__NEXT_DATA__` 里带有完整主楼 HTML 与按页划分的回复列表：
 * pageProps.detail.thread / detail.replies.list。
 */
class HupuThreadRepository(
    private val cookieSession: HupuCookieSession,
) {
    suspend fun threadDetail(tid: String, page: Int = 1): HupuThreadDetail =
        withContext(Dispatchers.IO) {
            val safeTid = tid.trim().trimEnd('/').substringBefore('.')
            if (safeTid.isBlank() || !safeTid.all { it.isDigit() }) {
                throw HupuApiException("帖子编号无效")
            }
            val safePage = page.coerceAtLeast(1)
            val url = if (safePage <= 1) {
                "$BBS_BASE/$safeTid.html"
            } else {
                "$BBS_BASE/$safeTid-$safePage.html"
            }
            val html = fetchHtml(url)
            parseThreadDetail(html, safeTid, safePage)
                ?: throw HupuApiException("帖子不存在或已被删除")
        }

    private fun fetchHtml(url: String): String {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 12_000
            readTimeout = 20_000
            setRequestProperty("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
            setRequestProperty("User-Agent", DESKTOP_UA)
            setRequestProperty("Referer", "$BBS_BASE/")
            if (cookieSession.isLoggedIn.value) {
                cookieSession.cookieHeader().takeIf { it.isNotBlank() }?.let {
                    setRequestProperty("Cookie", it)
                }
            }
        }
        return try {
            val code = connection.responseCode
            if (code == 404) throw HupuApiException("帖子不存在或已被删除")
            if (code !in 200..299) throw HupuApiException("虎扑帖子页返回 HTTP $code")
            connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } catch (e: HupuApiException) {
            throw e
        } catch (e: IOException) {
            throw HupuApiException("网络连接失败，请检查网络后重试")
        } finally {
            connection.disconnect()
        }
    }

    private fun parseThreadDetail(html: String, tid: String, requestedPage: Int): HupuThreadDetail? {
        val root = extractNextData(html) ?: return null
        val pageProps = root.optJSONObject("props")?.optJSONObject("pageProps") ?: return null
        val errCode = pageProps.optJSONObject("detailErrorInfo")?.optInt("code") ?: 200
        if (errCode != 200) return null
        val detail = pageProps.optJSONObject("detail") ?: return null
        val thread = detail.optJSONObject("thread") ?: return null

        val repliesObj = detail.optJSONObject("replies")
        val page = repliesObj?.optInt("current", requestedPage)?.takeIf { it > 0 } ?: requestedPage
        val totalPages = repliesObj?.optInt("total", 1)?.coerceAtLeast(1) ?: 1
        val replyList = repliesObj?.optJSONArray("list")

        val replies = ArrayList<HupuThreadReply>()
        if (replyList != null) {
            for (i in 0 until replyList.length()) {
                val item = replyList.optJSONObject(i) ?: continue
                val pid = item.optString("pid").trim()
                if (pid.isEmpty()) continue
                val author = item.optJSONObject("author")
                val quote = item.optJSONObject("quote")
                val quoteAuthor = quote?.optJSONObject("author")?.optString("puname")
                    ?.takeIf { it.isNotBlank() }
                    ?: quote?.optString("username")?.takeIf { it.isNotBlank() }
                replies += HupuThreadReply(
                    pid = pid,
                    floor = (page - 1) * PAGE_SIZE + i + 1,
                    authorName = displayName(author),
                    avatarUrl = HupuUrls.imageUrl(author?.optString("header")),
                    contentHtml = item.optString("content")
                        .ifBlank { item.optString("dealContent") },
                    createdAtText = item.optString("createdAtFormat").ifBlank { "刚刚" },
                    location = item.optString("location").takeIf { it.isNotBlank() && it != "null" },
                    lights = item.optInt("allLightCount", item.optInt("count", 0)),
                    subReplyCount = item.optInt("replyNum", 0).coerceAtLeast(0),
                    isStarter = item.optBoolean("isStarter", false),
                    quoteAuthor = quoteAuthor,
                    quoteContentHtml = quote?.optString("content")?.takeIf { it.isNotBlank() },
                )
            }
        }

        val author = thread.optJSONObject("author")
        val topic = thread.optJSONObject("topic")
        return HupuThreadDetail(
            tid = thread.optString("tid").ifBlank { tid },
            title = thread.optString("title").ifBlank { "帖子详情" },
            topicName = topic?.optString("name").orEmpty().ifBlank { "虎扑" },
            authorName = displayName(author),
            authorAvatarUrl = HupuUrls.imageUrl(author?.optString("header")),
            createdAtText = thread.optString("createdAtFormat").ifBlank { "刚刚" },
            location = thread.optString("location").takeIf { it.isNotBlank() && it != "null" },
            viewCount = thread.optInt("read", 0).coerceAtLeast(0),
            replyCount = repliesObj?.optInt("count", 0)?.takeIf { it > 0 }
                ?: thread.optInt("replies", 0).coerceAtLeast(0),
            lightCount = thread.optInt("lights", 0).coerceAtLeast(0),
            contentHtml = thread.optString("content")
                .ifBlank { thread.optString("dealContent") },
            replies = replies,
            page = page,
            totalPages = totalPages,
        )
    }

    private fun displayName(author: JSONObject?): String {
        if (author == null) return "虎扑用户"
        return author.optString("puname").takeIf { it.isNotBlank() }
            ?: author.optString("username").takeIf { it.isNotBlank() }
            ?: "虎扑用户"
    }

    private fun extractNextData(html: String): JSONObject? {
        val marker = "<script id=\"__NEXT_DATA__\" type=\"application/json\">"
        val start = html.indexOf(marker)
        if (start < 0) return null
        val jsonStart = start + marker.length
        val end = html.indexOf("</script>", jsonStart)
        if (end < 0) return null
        return runCatching { JSONObject(html.substring(jsonStart, end)) }.getOrNull()
    }

    companion object {
        private const val BBS_BASE = "https://bbs.hupu.com"
        private const val PAGE_SIZE = 20
        private const val DESKTOP_UA =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
                "(KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"
    }
}