package com.poohu.app.data.hupu

import com.poohu.app.data.model.CommentPage
import com.poohu.app.data.model.HupuComment
import com.poohu.app.data.model.MatchRatingDetail
import com.poohu.app.data.model.RatingTarget
import com.poohu.app.data.model.RatingTargetDetail
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.UUID

/** 未登录或登录态失效时抛出，UI 层据此提示去登录。 */
class HupuAuthRequiredException : IOException("请先登录虎扑账号")

class HupuApiException(message: String) : IOException(message)

/**
 * 虎扑原生评分与社区讨论数据源。
 *
 * 只读接口（评分树、热评、最新评论、楼中楼回复）匿名即可访问；
 * 写接口（打分、发评论、回复、点赞/取消点赞）需要携带登录 Cookie。
 * 接口路径、请求体字段与响应解析参考 Miaopu（https://github.com/KiritoXDone/Miaopu，GPL-3.0）。
 */
class HupuCommunityRepository(
    private val cookieSession: HupuCookieSession,
) {
    suspend fun matchRatings(outBizType: String, outBizNo: String): MatchRatingDetail =
        withContext(Dispatchers.IO) {
            val root = requestJson("GET", scoreTreeUrl(outBizType, outBizNo))
            val data = requireData(root)
            val selfNode = data.optJSONObject("self")?.optJSONObject("node")
                ?: error("评分响应缺少比赛节点")
            val targets = ArrayList<RatingTarget>()
            val pageData = data.optJSONObject("pageResult")?.optJSONArray("data")
            if (pageData != null) {
                for (i in 0 until pageData.length()) {
                    val wrapper = pageData.optJSONObject(i) ?: continue
                    val node = wrapper.optJSONObject("node") ?: continue
                    val target = parseTarget(node) ?: continue
                    if (target.canScore || target.scoreCount > 0 || target.commentCount > 0) {
                        targets.add(target)
                    }
                }
            }
            MatchRatingDetail(
                title = str(selfNode, "name") ?: "比赛评分",
                description = firstArrayValue(selfNode.optJSONObject("infoJson"), "desc"),
                targets = targets.distinctBy { "${it.outBizType}:${it.outBizNo}" },
            )
        }

    suspend fun targetDetail(outBizType: String, outBizNo: String): RatingTargetDetail =
        withContext(Dispatchers.IO) {
            val root = requestJson("GET", scoreTreeUrl(outBizType, outBizNo))
            val data = requireData(root)
            val selfNode = data.optJSONObject("self")?.optJSONObject("node")
                ?: error("评分响应缺少评分对象")
            val target = parseTarget(selfNode) ?: error("评分对象解析失败")
            val previews = parseCommentArray(selfNode.optJSONArray("hotCommentModels"), 0)
            RatingTargetDetail(target = target, hotCommentPreviews = previews)
        }

    suspend fun comments(
        outBizType: String,
        outBizNo: String,
        publishTime: Long,
        pageSize: Int = PAGE_SIZE,
    ): CommentPage = withContext(Dispatchers.IO) {
        val root = requestJson(
            "GET",
            commentsUrl(outBizType, outBizNo, publishTime, pageSize),
        )
        parseCommentPage(requireData(root))
    }

    suspend fun hottestComments(outBizType: String, outBizNo: String): List<HupuComment> =
        withContext(Dispatchers.IO) {
            val root = requestJson("GET", hottestCommentsUrl(outBizType, outBizNo))
            val array = root.optJSONArray("data") ?: JSONArray()
            parseCommentArray(array, 0)
        }

    suspend fun moreReplies(
        outBizType: String,
        outBizNo: String,
        parentCommentId: String,
        publishTime: Long = INLINE_REPLY_INITIAL_CURSOR,
        pageSize: Int = INLINE_REPLY_PAGE_SIZE,
    ): CommentPage = withContext(Dispatchers.IO) {
        val root = requestJson(
            "GET",
            moreRepliesUrl(outBizType, outBizNo, parentCommentId, publishTime, pageSize),
        )
        parseCommentPage(requireData(root))
    }

    suspend fun saveScore(outBizType: String, outBizNo: String, score: Int) {
        require(score in VALID_SCORES) { "评分只能是 2/4/6/8/10" }
        val body = JSONObject()
            .put(
                "outBizKey",
                JSONObject()
                    .put("outBizType", outBizType)
                    .put("outBizNo", outBizNo),
            )
            .put("score", score)
            .put("source", "")
            .toString()
        writeJson(scoreSaveUrl(), body)
    }

    suspend fun publishComment(outBizType: String, outBizNo: String, content: String) {
        val text = content.trim()
        require(text.isNotEmpty()) { "评论内容不能为空" }
        val body = JSONObject()
            .put("content", text)
            .put(
                "outBizKey",
                JSONObject()
                    .put("outBizType", outBizType)
                    .put("outBizNo", outBizNo),
            )
            .put("subjectId", "")
            .put("source", "m")
            .toString()
        writeJson(commentPublishUrl(), body)
    }

    suspend fun publishReply(
        outBizType: String,
        outBizNo: String,
        parentCommentId: String,
        content: String,
    ) {
        val text = content.trim()
        require(text.isNotEmpty()) { "回复内容不能为空" }
        require(parentCommentId.isNotBlank()) { "缺少被回复的评论" }
        val body = JSONObject()
            .put(
                "outBizKey",
                JSONObject()
                    .put("outBizType", outBizType)
                    .put("outBizNo", outBizNo),
            )
            .put("parentCommentId", parentCommentId)
            .put("content", text)
            .put("images", JSONArray())
            .put("ancillaryContents", JSONArray())
            .toString()
        writeJson(replyPublishUrl(), body)
    }

    /** light=true 点赞，false 取消点赞。 */
    suspend fun setLight(
        type: String,
        no: String,
        commentId: String,
        subjectId: String,
        light: Boolean,
    ) {
        val body = JSONObject()
            .put(
                "commentKey",
                JSONObject()
                    .put("commentId", commentId)
                    .put("subjectId", subjectId),
            )
            .toString()
        val path = if (light) "comment/light" else "comment/cancelLight"
        writeJson("$COMMENT_LIGHT_BASE/bplcommentapi/bpl/$path", body)
    }

    private suspend fun writeJson(url: String, body: String) = withContext(Dispatchers.IO) {
        val cookie = requireLoginCookie()
        requestJson("POST", url, body, cookie)
        Unit
    }

    private fun requireLoginCookie(): String {
        val header = cookieSession.cookieHeader()
        if (!cookieSession.isLoggedIn.value || header.isBlank()) throw HupuAuthRequiredException()
        return header
    }

    private fun requestJson(
        method: String,
        url: String,
        body: String? = null,
        cookie: String? = null,
    ): JSONObject {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 12_000
            readTimeout = 18_000
            setRequestProperty("Accept", "application/json")
            setRequestProperty("User-Agent", USER_AGENT)
            setRequestProperty("reqId", UUID.randomUUID().toString())
            setRequestProperty("Referer", HupuUrls.DETAIL_BASE)
            if (!cookie.isNullOrBlank()) setRequestProperty("Cookie", cookie)
        }
        try {
            if (method == "POST") {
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
            if (code !in 200..299) throw IOException("虎扑接口返回 HTTP $code")
            val root = runCatching { JSONObject(text) }.getOrElse { throw HupuApiException("虎扑返回了无法解析的数据") }
            val bizCode = root.optInt("code", -1)
            if (bizCode != 1) {
                val msg = str(root, "msg") ?: str(root, "message") ?: "请求失败"
                if (msg.contains("登录") || msg.contains("未登陆") || msg.contains("未登录")) {
                    throw HupuAuthRequiredException()
                }
                throw HupuApiException(msg)
            }
            return root
        } finally {
            connection.disconnect()
        }
    }

    private fun requireData(root: JSONObject): JSONObject =
        root.optJSONObject("data") ?: throw HupuApiException("虎扑响应缺少 data")

    private fun parseCommentPage(data: JSONObject): CommentPage {
        val comments = parseCommentArray(data.optJSONArray("comments"), 1)
        val cursor = data.optJSONObject("cursor")?.let { longOrNull(it, "publishTime") }
        return CommentPage(
            comments = comments,
            totalCount = data.optInt("commentCount", comments.size),
            nextPublishTime = cursor,
            hasMore = data.optBoolean("hasMore", false),
        )
    }

    private fun parseCommentArray(array: JSONArray?, previewDepth: Int): List<HupuComment> {
        if (array == null) return emptyList()
        val result = ArrayList<HupuComment>(array.length())
        for (i in 0 until array.length()) {
            array.optJSONObject(i)?.let { parseComment(it, previewDepth) }?.let(result::add)
        }
        return result
    }

    private fun parseComment(item: JSONObject, previewDepth: Int): HupuComment? {
        val id = str(item, "commentId") ?: return null
        val subjectId = str(item, "subjectId").orEmpty()
        val content = cleanComment(str(item, "commentContent").orEmpty())
        val media = item.optJSONArray("commentContentImages")
        val images = ArrayList<String>()
        if (media != null) {
            for (i in 0 until media.length()) {
                val obj = media.optJSONObject(i) ?: continue
                val type = str(obj, "commentContentType") ?: str(obj, "type")
                if (type.isNullOrBlank() || type.equals("IMAGE", ignoreCase = true)) {
                    val url = str(obj, "commentContent") ?: str(obj, "content") ?: str(obj, "url")
                    HupuUrls.imageUrl(url)?.let(images::add)
                }
            }
        }
        val previews = if (previewDepth > 0) {
            parseCommentArray(item.optJSONArray("subCommentList"), previewDepth - 1)
        } else {
            emptyList()
        }
        val parentId = str(item, "parentCommentId")?.takeUnless { it == "0" || it.isBlank() }
        return HupuComment(
            id = id,
            subjectId = subjectId,
            author = str(item, "commentUserName") ?: "虎扑用户",
            avatarUrl = HupuUrls.imageUrl(str(item, "commentUserHeadImg")),
            content = content,
            date = str(item, "commentDate").orEmpty(),
            location = str(item, "ipLocation")?.takeIf { it.isNotBlank() },
            score = item.optInt("score", 0),
            lightCount = item.optInt("lightCount", 0),
            hasLight = item.optBoolean("hasLight", false),
            replyCount = maxOf(
                item.optInt("descendantCount", 0),
                item.optInt("subCommentCount", 0),
            ),
            previewReplies = previews,
            parentCommentId = parentId,
            parentAuthor = str(item, "parentCommentUserName"),
            publishTime = longOrNull(item, "publishTime"),
            imageUrls = images.distinct(),
        )
    }

    private fun parseTarget(node: JSONObject): RatingTarget? {
        val type = str(node, "bizType") ?: return null
        val no = str(node, "bizId") ?: return null
        val info = node.optJSONObject("infoJson")
        val imageUrl = firstArrayValue(node.optJSONArray("image"), 0)
            ?: firstArrayValue(info, "cover_87x122")
        val labels = parseLabels(info)
        val description = firstArrayValue(info, "desc")
            ?: labels.firstOrNull()
        val scoreCount = intOrNull(node, "scorePersonCount")
            ?: node.optInt("summedScorePersonCount", 0)
        val commentCount = maxOf(
            node.optInt("commentCount", 0),
            node.optInt("summedCommentCount", 0),
        )
        val rawAvg = node.optDouble("scoreAvg", 0.0).takeUnless { it.isNaN() || it.isInfinite() } ?: 0.0
        return RatingTarget(
            outBizType = type,
            outBizNo = no,
            name = str(node, "name") ?: "评分对象",
            description = description,
            imageUrl = HupuUrls.imageUrl(imageUrl),
            scoreAverage = rawAvg,
            scoreCount = scoreCount,
            commentCount = commentCount,
            userScore = node.optInt("userScore", 0),
            canScore = node.optBoolean("canScore", false),
            canComment = node.optBoolean("canComment", false),
            scoreDistribution = parseScoreDistribution(node.optJSONObject("scoreDistribution")),
            teamId = firstArrayValue(info, "teamId"),
            category = firstArrayValue(info, "type"),
        )
    }

    private fun parseLabels(info: JSONObject?): List<String> {
        val arr = info?.optJSONArray("label") ?: return emptyList()
        val result = ArrayList<String>()
        for (i in 0 until arr.length()) {
            val text = arr.optString(i).takeIf { it.isNotBlank() }
                ?: arr.optJSONObject(i)?.let { str(it, "text") }
            text?.let(result::add)
        }
        return result
    }

    private fun parseScoreDistribution(obj: JSONObject?): Map<Int, Int> {
        if (obj == null) return emptyMap()
        val result = LinkedHashMap<Int, Int>()
        listOf(2, 4, 6, 8, 10).forEach { score ->
            val count = obj.optInt(score.toString(), 0)
            if (count > 0) result[score] = count
        }
        return result
    }

    private fun firstArrayValue(obj: JSONObject?, key: String): String? {
        val arr = obj?.optJSONArray(key) ?: return null
        for (i in 0 until arr.length()) {
            if (arr.isNull(i)) continue
            val value = arr.optString(i).trim()
            if (value.isNotEmpty() && value != "null" && value != "{}") return value
        }
        return null
    }

    private fun firstArrayValue(arr: JSONArray?, index: Int): String? {
        if (arr == null || index !in 0 until arr.length() || arr.isNull(index)) return null
        return arr.optString(index).trim().takeIf { it.isNotEmpty() && it != "null" }
    }

    private fun str(obj: JSONObject?, key: String): String? {
        if (obj == null || !obj.has(key) || obj.isNull(key)) return null
        return obj.optString(key).trim().takeIf { it.isNotEmpty() && it != "null" }
    }

    private fun intOrNull(obj: JSONObject, key: String): Int? {
        if (!obj.has(key) || obj.isNull(key)) return null
        return obj.optInt(key, 0)
    }

    private fun longOrNull(obj: JSONObject, key: String): Long? {
        if (!obj.has(key) || obj.isNull(key)) return null
        val value = obj.optLong(key, 0L)
        return value.takeIf { it > 0L }
    }

    /** 去掉虎扑评论里携带的简单 HTML 标签，`<br>` 转为换行。 */
    private fun cleanComment(content: String): String {
        val firstLt = content.indexOf('<')
        if (firstLt < 0) return content.trim()
        val sb = StringBuilder(content.length)
        var i = 0
        val len = content.length
        while (i < len) {
            val lt = content.indexOf('<', i)
            if (lt < 0) {
                sb.append(content, i, len)
                break
            }
            if (lt > i) sb.append(content, i, lt)
            val gt = content.indexOf('>', lt + 1)
            if (gt < 0) {
                sb.append(content, lt, len)
                break
            }
            if (gt == lt + 1) {
                sb.append("<>")
                i = gt + 1
                continue
            }
            val tag = content.substring(lt + 1, gt).trim().lowercase()
            if (tag == "br" || tag == "br/" || tag == "br /") sb.append('\n')
            i = gt + 1
        }
        return sb.toString().trim()
    }

    private fun scoreTreeUrl(type: String, no: String): String =
        "$SCORE_BASE/bplcommentapi/bpl/score_tree/getCurAndSubNodeByBizKey" +
            "?outBizType=${encode(type)}&outBizNo=${encode(no)}&relation=CHILD&page=1&pageSize=100"

    private fun commentsUrl(type: String, no: String, publishTime: Long, pageSize: Int): String =
        "$SCORE_BASE/bplcommentapi/bpl/comment/list/primarySingleRow" +
            "?publishTime=$publishTime&order=desc&outBizType=${encode(type)}&outBizNo=${encode(no)}" +
            "&pageSize=$pageSize&clientCode=&cid="

    private fun hottestCommentsUrl(type: String, no: String): String =
        "$SCORE_BASE/bplcommentapi/bpl/comment/list/primarySingleRow/hottest" +
            "?outBizType=${encode(type)}&outBizNo=${encode(no)}&clientCode="

    private fun moreRepliesUrl(
        type: String,
        no: String,
        parentCommentId: String,
        publishTime: Long,
        pageSize: Int,
    ): String =
        "$SCORE_BASE/bplcommentapi/bpl/comment/list/primarySingleRow/getMore" +
            "?publishTime=$publishTime&outBizType=${encode(type)}&outBizNo=${encode(no)}" +
            "&parentCommentId=${encode(parentCommentId)}&pageSize=$pageSize&clientCode=&cid="

    private fun scoreSaveUrl(): String =
        "$SCORE_BASE/bplcommentapi/bpl/score/save"

    private fun commentPublishUrl(): String =
        "$SCORE_BASE/bplcommentapi/bpl/comment/m/publish"

    private fun replyPublishUrl(): String =
        "$REPLY_WRITE_BASE/bplcommentapi/bpl/comment/publish"

    private fun encode(value: String): String = URLEncoder.encode(value, StandardCharsets.UTF_8.toString())

    companion object {
        private const val SCORE_BASE = "https://games.mobileapi.hupu.com/1/8.2.99"
        private const val REPLY_WRITE_BASE = "https://games.mobileapi.hupu.com/1/8.2.58"
        private const val COMMENT_LIGHT_BASE = "https://games.mobileapi.hupu.com/9/8.0.99"

        private const val PAGE_SIZE = 20
        private const val INLINE_REPLY_INITIAL_CURSOR = 31_507_200_000L
        private const val INLINE_REPLY_PAGE_SIZE = 20
        private val VALID_SCORES = setOf(2, 4, 6, 8, 10)
        private const val USER_AGENT =
            "Mozilla/5.0 (Linux; Android 14; Poohu/0.0.2) AppleWebKit/537.36 Chrome/124 Mobile Safari/537.36"
    }
}