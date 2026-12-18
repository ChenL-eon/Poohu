package com.poohu.app.data.hupu

import android.text.Html
import com.poohu.app.data.model.HupuSpaceUser
import com.poohu.app.data.model.SpaceReplyItem
import com.poohu.app.data.model.SpaceThreadItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 虎扑 PC 个人中心数据源（bbs.hupu.com/pcmapi/pc/space/v1）。
 * 接口路径与响应字段参考 Huzai（https://github.com/Kanezikiiu/Huzai，GPL-3.0）的实测实现：
 * - getReddot 获取当前登录用户的 euid / 昵称 / 头像
 * - getThreadList / getReplyList / getFavoritesList 分页拉取我的帖子、回复、收藏
 * 这些接口需要登录 Cookie，并使用桌面 UA。
 */
class HupuSpaceRepository(
    private val cookieSession: HupuCookieSession,
) {
    suspend fun currentUser(): HupuSpaceUser = withContext(Dispatchers.IO) {
        val root = getJson("getReddot")
        ensureSuccess(root, "获取虎扑账号信息失败")
        val data = root.optJSONObject("data") ?: throw HupuApiException("虎扑账号数据为空")
        val userInfo = data.optJSONObject("userInfo")
        val euid = clean(data.optString("euid"))
            .ifEmpty { clean(userInfo?.optString("euid").orEmpty()) }
            .ifEmpty { clean(data.optString("uid")) }
        if (euid.isEmpty()) throw HupuApiException("未获取到虎扑用户 ID，请重新登录")
        HupuSpaceUser(
            euid = euid,
            name = clean(userInfo?.optString("username").orEmpty())
                .ifEmpty { clean(data.optString("username")) },
            avatar = clean(userInfo?.optString("header").orEmpty())
                .ifEmpty { clean(data.optString("header")) },
        )
    }

    suspend fun threads(euid: String, page: Int): List<SpaceThreadItem> =
        withContext(Dispatchers.IO) {
            val root = getJson("getThreadList?euid=${enc(euid)}&page=$page&pageSize=$THREAD_PAGE_SIZE")
            ensureSuccess(root, "我的帖子加载失败")
            parseThreadArray(root.optJSONArray("data"))
        }

    suspend fun favorites(euid: String, page: Int): List<SpaceThreadItem> =
        withContext(Dispatchers.IO) {
            val root = getJson("getFavoritesList?euid=${enc(euid)}&page=$page&pageSize=$THREAD_PAGE_SIZE")
            ensureSuccess(root, "我的收藏加载失败")
            val data = root.optJSONObject("data") ?: return@withContext emptyList()
            parseThreadArray(data.optJSONArray("content"))
        }

    /** 返回（当前页回复列表，下一页 maxTime 游标）。 */
    suspend fun replies(
        euid: String,
        page: Int,
        maxTime: Long,
    ): Pair<List<SpaceReplyItem>, Long> = withContext(Dispatchers.IO) {
        val root = getJson(
            "getReplyList?euid=${enc(euid)}&maxTime=$maxTime&page=$page&pageSize=$REPLY_PAGE_SIZE",
        )
        ensureSuccess(root, "我的回复加载失败")
        val data = root.optJSONObject("data") ?: return@withContext emptyList<SpaceReplyItem>() to maxTime
        val array = data.optJSONArray("replyWithQuoteDtoList") ?: JSONArray()
        val list = ArrayList<SpaceReplyItem>(array.length())
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            list.add(
                SpaceReplyItem(
                    pid = clean(obj.optString("pid")),
                    tid = clean(obj.optString("tid")),
                    title = decodeText(clean(obj.optString("title")))
                        .ifEmpty { decodeText(clean(obj.optString("topicName"))) },
                    content = stripHtml(clean(obj.optString("content"))),
                    formatTime = clean(obj.optString("formatTime")),
                    lights = obj.optInt("lightCount", 0),
                    cover = coverFrom(obj),
                ),
            )
        }
        list to data.optLong("maxTime", maxTime)
    }

    private fun parseThreadArray(array: JSONArray?): List<SpaceThreadItem> {
        if (array == null) return emptyList()
        val out = ArrayList<SpaceThreadItem>(array.length())
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            val tid = clean(obj.optString("tid"))
            if (tid.isEmpty()) continue
            val createdAt = obj.optLong("create_time", 0L).takeIf { it > 0L }?.let {
                DATE_FORMATTER.get()?.format(Date(it * 1000L))
            }.orEmpty().ifEmpty { clean(obj.optString("create_time_str")) }
            out.add(
                SpaceThreadItem(
                    tid = tid,
                    title = decodeText(clean(obj.optString("title"))).ifEmpty { "（无标题）" },
                    forumName = clean(obj.optString("forum_name")),
                    topicName = clean(obj.optString("topic_name")),
                    replies = obj.optInt("replies", 0),
                    recommendNum = obj.optInt("recommend_num", 0),
                    createdAtText = createdAt,
                    summary = stripHtml(clean(obj.optString("summary"))),
                    cover = coverFrom(obj),
                ),
            )
        }
        return out
    }

    private fun coverFrom(obj: JSONObject): String? {
        val arr = obj.optJSONArray("pics") ?: obj.optJSONArray("picInfos")
        if (arr != null && arr.length() > 0) {
            val url = clean(arr.optJSONObject(0)?.optString("url").orEmpty())
                .ifEmpty { clean(arr.optString(0)) }
            if (url.startsWith("http://") || url.startsWith("https://")) {
                return HupuUrls.imageUrl(url)
            }
        }
        val cover = clean(obj.optString("cover"))
        return if (cover.startsWith("http://") || cover.startsWith("https://")) {
            HupuUrls.imageUrl(cover)
        } else {
            null
        }
    }

    private fun getJson(path: String): JSONObject {
        val cookie = cookieSession.cookieHeader()
        if (!cookieSession.isLoggedIn.value || cookie.isBlank()) {
            throw HupuAuthRequiredException()
        }
        val connection = (URL("$SPACE_API/$path").openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 12_000
            readTimeout = 18_000
            setRequestProperty("Accept", "application/json, text/plain, */*")
            setRequestProperty("User-Agent", DESKTOP_UA)
            setRequestProperty("Cookie", cookie)
            setRequestProperty("Referer", "https://my.hupu.com/")
        }
        return try {
            val code = connection.responseCode
            val text = (if (code in 200..299) connection.inputStream else connection.errorStream)
                ?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                .orEmpty()
            if (code == 401 || code == 403) throw HupuAuthRequiredException()
            if (code !in 200..299) throw HupuApiException("虎扑接口返回 HTTP $code")
            runCatching { JSONObject(text) }.getOrElse {
                throw HupuApiException("虎扑返回数据解析失败")
            }
        } catch (e: HupuAuthRequiredException) {
            throw e
        } catch (e: HupuApiException) {
            throw e
        } catch (e: IOException) {
            throw HupuApiException("网络连接失败，请检查网络后重试")
        } finally {
            connection.disconnect()
        }
    }

    private fun ensureSuccess(root: JSONObject, fallback: String) {
        if (root.optInt("code", -1) == 1) return
        val msg = clean(root.optString("msg"))
            .ifEmpty { clean(root.optString("message")) }
            .ifEmpty { clean(root.optString("error")) }
        val code = root.optInt("code", -1)
        if (code == 401 || code == 403 || code == 401000 ||
            msg.contains("登录") || msg.contains("未登陆")
        ) {
            throw HupuAuthRequiredException()
        }
        throw HupuApiException(msg.ifEmpty { fallback })
    }

    /** 标题里的尖括号是正文内容（如「<红豆咖啡时光>」），只还原实体，不能当 HTML 标签剥离。 */
    private fun decodeText(text: String): String {
        if (text.isEmpty()) return ""
        var out = text
            .replace("&lt;", "<", ignoreCase = true)
            .replace("&gt;", ">", ignoreCase = true)
            .replace("&quot;", "\"", ignoreCase = true)
            .replace("&#39;", "'", ignoreCase = true)
            .replace("&apos;", "'", ignoreCase = true)
            .replace("&nbsp;", " ", ignoreCase = true)
            .replace("&amp;", "&", ignoreCase = true)
        out = Regex("&#(\\d+);").replace(out) { m ->
            m.groupValues[1].toIntOrNull()?.let { code -> String(Character.toChars(code)) } ?: m.value
        }
        out = Regex("&#x([0-9a-fA-F]+);").replace(out) { m ->
            m.groupValues[1].toIntOrNull(16)?.let { code -> String(Character.toChars(code)) } ?: m.value
        }
        return out.trim()
    }

    private fun stripHtml(text: String): String {
        if (text.isBlank()) return ""
        if (!text.contains('<') && !text.contains('&')) return text.trim()
        // 先保护转义后的尖括号，避免被 Html.fromHtml 当成标签吞掉（如「<红豆咖啡时光>」）
        val protected = text
            .replace("&lt;", "\u0001", ignoreCase = true)
            .replace("&#60;", "\u0001", ignoreCase = true)
            .replace("&gt;", "\u0002", ignoreCase = true)
            .replace("&#62;", "\u0002", ignoreCase = true)
        return runCatching {
            Html.fromHtml(protected, Html.FROM_HTML_MODE_LEGACY)
                .toString()
                .replace('\u0001', '<')
                .replace('\u0002', '>')
                .trim()
        }.getOrDefault(text.replace(Regex("<[^>]+>"), "").trim())
    }

    private fun clean(value: String?): String {
        val text = value?.trim().orEmpty()
        return if (text == "null" || text == "NULL") "" else text
    }

    private fun enc(value: String): String =
        java.net.URLEncoder.encode(value, Charsets.UTF_8.name())

    companion object {
        private const val SPACE_API = "https://bbs.hupu.com/pcmapi/pc/space/v1"
        private const val DESKTOP_UA =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
                "(KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"
        const val THREAD_PAGE_SIZE = 30
        const val REPLY_PAGE_SIZE = 10
        private val DATE_FORMATTER = ThreadLocal.withInitial {
            SimpleDateFormat("yyyy-MM-dd", Locale.CHINA)
        }
    }
}