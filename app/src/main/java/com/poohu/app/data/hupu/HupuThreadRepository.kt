package com.poohu.app.data.hupu

import com.poohu.app.data.model.HupuFloorReplies
import com.poohu.app.data.model.HupuSubReply
import com.poohu.app.data.model.HupuThreadDetail
import com.poohu.app.data.model.HupuThreadReply
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

/**
 * 原生帖子详情数据源。
 *
 * 读取：虎扑 PC 帖子页（bbs.hupu.com/{tid}.html 与 /{tid}-{page}.html）的
 * `__NEXT_DATA__` 里带有完整主楼 HTML 与按页划分的回复列表；
 * 楼中楼走 m.hupu.com/api/v2/bbs-reply-detail/{tid}-{pid}。
 *
 * 写接口（发回复、点亮/取消点亮、收藏/取消收藏）需要登录 Cookie，
 * 接口路径与字段参考 Huzai（https://github.com/Kanezikiiu/Huzai，GPL-3.0）的实测实现。
 */
class HupuThreadRepository(
    private val cookieSession: HupuCookieSession,
) {
    suspend fun threadDetail(tid: String, page: Int = 1): HupuThreadDetail =
        withContext(Dispatchers.IO) {
            val safeTid = safeTid(tid)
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

    /** 查询当前登录用户是否收藏了帖子；未登录或接口未返回明确状态时返回 null。 */
    suspend fun collectState(tid: String): Boolean? = withContext(Dispatchers.IO) {
        if (!cookieSession.isLoggedIn.value) return@withContext null
        val root = runCatching {
            requestJson("GET", "$BBS_BASE/api/v2/threads/${safeTid(tid)}/collect", requireLogin = true)
        }.getOrNull() ?: return@withContext null
        val code = root.optInt("code", -1)
        if (code != 1 && code != 200) return@withContext null
        val data = root.opt("data")
        if (data is Boolean) return@withContext data
        if (data is JSONObject && (data.has("isFavor") || data.has("collected"))) {
            return@withContext data.optBoolean("isFavor", data.optBoolean("collected", false))
        }
        null
    }

    suspend fun setCollected(tid: String, collected: Boolean) = withContext(Dispatchers.IO) {
        val url = "$BBS_BASE/api/v2/threads/${safeTid(tid)}/collect"
        val root = requestJson(
            method = if (collected) "POST" else "DELETE",
            url = url,
            body = if (collected) "{}" else null,
            requireLogin = true,
        )
        ensureSuccessCode(root)
        Unit
    }

    /** 点亮回复；服务端返回 5003 表示此前已点亮，按成功处理。 */
    suspend fun lightReply(tid: String, pid: String) = withContext(Dispatchers.IO) {
        val body = JSONObject()
            .put("tid", safeTid(tid).toLongOrNull() ?: 0L)
            .put("pid", pid.trim())
            .toString()
        val root = requestJson(
            method = "POST",
            url = "$BBS_BASE/api/v2/light",
            body = body,
            requireLogin = true,
        )
        val code = root.optInt("code", -1)
        if (code != 1 && code != 200 && code != 5003) {
            throw HupuApiException(hupuErrorMessage(root))
        }
    }

    /** 取消点亮回复；PC090003 表示本就未点亮，按成功处理。 */
    suspend fun cancelLightReply(
        tid: String,
        pid: String,
        authorPuid: String,
        fid: String,
    ) = withContext(Dispatchers.IO) {
        val body = JSONObject()
            .put("tid", safeTid(tid).toLongOrNull() ?: 0L)
            .put("pid", pid.trim())
            .put("puid", authorPuid.trim())
            .put("fid", fid.toLongOrNull() ?: 0L)
            .toString()
        val root = requestJson(
            method = "POST",
            url = "$BBS_BASE/pcmapi/pc/bbs/v1/reply/cancelLight",
            body = body,
            requireLogin = true,
        )
        val code = root.optInt("code", -1)
        val internalCode = clean(root.optString("internalCode"))
        if ((code != 1 && code != 200) && internalCode != "PC090003") {
            throw HupuApiException(hupuErrorMessage(root))
        }
    }

    /**
     * 回复帖子或某条回复。quoteId 为空 / "0" 时回复主楼；
     * 传回复 pid 时新回复挂在被引用回复的楼中楼下。
     * 返回服务端生成的 pid（可能为空，调用方需生成临时 pid 兜底）。
     */
    suspend fun createReply(
        tid: String,
        topicId: String,
        fid: String,
        quoteId: String?,
        content: String,
    ): String? = withContext(Dispatchers.IO) {
        val html = buildReplyHtml(content)
        if (html.isEmpty()) throw HupuApiException("回复内容不能为空")
        val body = JSONObject()
            .put("topicId", topicId.trim())
            .put("fid", fid.toLongOrNull() ?: 0L)
            .put("quoteId", quoteId?.trim()?.toLongOrNull() ?: 0L)
            .put("content", html)
            .put("shumeiId", "")
            .put("deviceid", "")
            .put("tid", safeTid(tid))
            .toString()
        val root = requestJson(
            method = "POST",
            url = "$BBS_BASE/pcmapi/pc/bbs/v1/createReply",
            body = body,
            requireLogin = true,
        )
        ensureSuccessCode(root)
        root.optJSONObject("data")
            ?.optString("pid")
            ?.trim()
            ?.takeIf { it.isNotEmpty() && it != "null" }
    }

    /** 拉取某层楼中楼；maxpid 为上一页最后一条子回复的 pid。 */
    suspend fun floorReplies(
        tid: String,
        parentPid: String,
        maxpid: String? = null,
    ): HupuFloorReplies = withContext(Dispatchers.IO) {
        val url = buildString {
            append("https://m.hupu.com/api/v2/bbs-reply-detail/${safeTid(tid)}-${parentPid.trim()}")
            if (!maxpid.isNullOrBlank()) {
                append("?maxpid=").append(encode(maxpid.trim()))
            }
        }
        val root = requestJson(
            method = "GET",
            url = url,
            referer = "https://m.hupu.com/bbs/${safeTid(tid)}.html",
            accept = "application/json, text/plain, */*",
        )
        val code = root.optInt("code", -1)
        // 楼中楼接口部分 UA 下不返回 code 字段，只返回 data；有 code 时才按错误码校验
        if (root.has("code") && code != 1 && code != 200 && code != 0) {
            throw HupuApiException(hupuErrorMessage(root))
        }
        val data = root.optJSONObject("data")
            ?: throw HupuApiException(
                if (root.has("code")) hupuErrorMessage(root) else "楼中楼数据为空",
            )
        val array = data.optJSONArray("replies") ?: JSONArray()
        val replies = ArrayList<HupuSubReply>(array.length())
        for (i in 0 until array.length()) {
            val item = array.optJSONObject(i) ?: continue
            val pid = item.optString("pid").trim()
            if (pid.isEmpty() || pid == "null") continue
            val user = item.optJSONObject("user")
            val quote = item.optJSONObject("quote")
            val contentHtml = item.optString("content").ifBlank { item.optString("dealContent") }
            val nested = item.optInt("replies", 0).let {
                if (it != 0) it else item.optString("replies").toIntOrNull() ?: 0
            }
            replies += HupuSubReply(
                pid = pid,
                authorName = displayName(user),
                authorPuid = user?.optString("puid")?.trim().orEmpty().takeUnless { it == "null" }.orEmpty(),
                avatarUrl = HupuUrls.imageUrl(user?.optString("header")),
                contentHtml = contentHtml,
                createdAtText = clean(user?.optString("createDt").orEmpty()).ifEmpty { "刚刚" },
                location = item.optString("location").takeIf { it.isNotBlank() && it != "null" },
                lights = item.optInt("lights", item.optInt("allLightCount", 0)).coerceAtLeast(0),
                nestedCount = nested.coerceAtLeast(0),
                isStarter = item.optBoolean("lz", false),
                quoteAuthor = quote?.optString("username")?.takeIf { it.isNotBlank() && it != "null" }
                    ?: quote?.optJSONObject("user")?.optString("username")?.takeIf { it.isNotBlank() },
                quoteContentHtml = quote?.optString("content")?.takeIf { it.isNotBlank() },
            )
        }
        HupuFloorReplies(
            parentPid = parentPid.trim(),
            replies = replies,
            hasMore = data.optInt("nextPage", 0) > 0,
        )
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

    private fun requestJson(
        method: String,
        url: String,
        body: String? = null,
        requireLogin: Boolean = false,
        referer: String = "$BBS_BASE/",
        accept: String = "application/json, text/plain, */*",
    ): JSONObject {
        val cookie = if (requireLogin) {
            requireLoginCookie()
        } else {
            if (cookieSession.isLoggedIn.value) cookieSession.cookieHeader().takeIf { it.isNotBlank() } else null
        }
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 12_000
            readTimeout = 18_000
            setRequestProperty("Accept", accept)
            setRequestProperty("User-Agent", DESKTOP_UA)
            setRequestProperty("Referer", referer)
            setRequestProperty("Origin", BBS_BASE)
            if (!cookie.isNullOrBlank()) setRequestProperty("Cookie", cookie)
        }
        return try {
            if (method == "POST" || method == "PUT") {
                val bytes = (body ?: "{}").toByteArray(StandardCharsets.UTF_8)
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                connection.setFixedLengthStreamingMode(bytes.size)
                connection.outputStream.use { it.write(bytes) }
            }
            val code = connection.responseCode
            val text = (if (code in 200..299) connection.inputStream else connection.errorStream)
                ?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                .orEmpty()
            if (code == 401 || code == 403) throw HupuAuthRequiredException()
            if (code !in 200..299) throw HupuApiException("虎扑接口返回 HTTP $code")
            runCatching { JSONObject(text) }.getOrElse {
                throw HupuApiException("虎扑返回了无法解析的数据")
            }
        } catch (e: HupuApiException) {
            throw e
        } catch (e: HupuAuthRequiredException) {
            throw e
        } catch (e: IOException) {
            throw HupuApiException("网络连接失败，请检查网络后重试")
        } finally {
            connection.disconnect()
        }
    }

    private fun requireLoginCookie(): String {
        val header = cookieSession.cookieHeader()
        if (!cookieSession.isLoggedIn.value || header.isBlank()) throw HupuAuthRequiredException()
        return header
    }

    private fun ensureSuccessCode(root: JSONObject) {
        val code = root.optInt("code", -1)
        if (code != 1 && code != 200) throw HupuApiException(hupuErrorMessage(root))
    }

    private fun hupuErrorMessage(root: JSONObject): String {
        val msg = clean(root.optString("msg")).ifEmpty { clean(root.optString("message")) }
            .takeUnless { it.equals("success", ignoreCase = true) }.orEmpty()
        val internalCode = clean(root.optString("internalCode"))
        return when (internalCode) {
            "PC090003" -> "该回复暂无可取消的点亮"
            "PC022002" -> "回复数据异常（缺少用户 ID）"
            "AS021999" -> "内容数据出现异常，请稍后再试"
            "RE012010" -> "请输入回帖内容"
            "PC022003" -> "请先登录"
            "RH020000" -> "回复被屏蔽，请检查内容"
            else -> msg.ifEmpty { "操作失败（code=${root.optInt("code", -1)}）" }
        }
    }

    private fun buildReplyHtml(text: String): String {
        val paras = text.trim().lines().map { it.trim() }.filter { it.isNotEmpty() }
        if (paras.isEmpty()) return ""
        return paras.joinToString("") { "<p>${escapeHtml(it)}</p>" }
    }

    private fun escapeHtml(text: String): String = buildString(text.length) {
        for (ch in text) {
            when (ch) {
                '&' -> append("&amp;")
                '<' -> append("&lt;")
                '>' -> append("&gt;")
                else -> append(ch)
            }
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
                if (pid.isEmpty() || pid == "null") continue
                val author = item.optJSONObject("author")
                val quote = item.optJSONObject("quote")
                val quoteAuthor = quote?.optJSONObject("author")?.optString("puname")
                    ?.takeIf { it.isNotBlank() }
                    ?: quote?.optString("username")?.takeIf { it.isNotBlank() && it != "null" }
                replies += HupuThreadReply(
                    pid = pid,
                    floor = (page - 1) * PAGE_SIZE + i + 1,
                    authorName = displayName(author),
                    authorPuid = author?.optString("puid")?.trim().orEmpty()
                        .takeUnless { it == "null" }.orEmpty(),
                    avatarUrl = HupuUrls.imageUrl(author?.optString("header")),
                    contentHtml = item.optString("content")
                        .ifBlank { item.optString("dealContent") },
                    createdAtText = item.optString("createdAtFormat").ifBlank { "刚刚" },
                    location = item.optString("location").takeIf { it.isNotBlank() && it != "null" },
                    lights = item.optInt("allLightCount", item.optInt("count", 0)).coerceAtLeast(0),
                    subReplyCount = item.optInt("replyNum", 0).coerceAtLeast(0),
                    isStarter = item.optBoolean("isStarter", false),
                    quoteAuthor = quoteAuthor,
                    quoteContentHtml = quote?.optString("content")?.takeIf { it.isNotBlank() },
                )
            }
        }

        val author = thread.optJSONObject("author")
        val topic = thread.optJSONObject("topic")
        val locked = thread.optInt("isLock", 0) == 1 || thread.optBoolean("isLock", false)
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
            fid = thread.optString("fid").takeIf { it.isNotBlank() && it != "null" }.orEmpty(),
            topicId = thread.optString("topicId").takeIf { it.isNotBlank() && it != "null" }.orEmpty(),
            isLocked = locked,
        )
    }

    private fun displayName(author: JSONObject?): String {
        if (author == null) return "虎扑用户"
        return author.optString("puname").takeIf { it.isNotBlank() && it != "null" }
            ?: author.optString("username").takeIf { it.isNotBlank() && it != "null" }
            ?: "虎扑用户"
    }

    private fun safeTid(tid: String): String {
        val safeTid = tid.trim().trimEnd('/').substringBefore('.')
        if (safeTid.isBlank() || !safeTid.all { it.isDigit() }) {
            throw HupuApiException("帖子编号无效")
        }
        return safeTid
    }

    private fun clean(value: String?): String =
        if (value.isNullOrBlank() || value == "null" || value == "NULL") "" else value.trim()

    private fun encode(value: String): String = URLEncoder.encode(value, StandardCharsets.UTF_8.toString())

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