package com.poohu.app.data.hupu

import com.poohu.app.data.model.HomeTab
import com.poohu.app.data.model.Post
import com.poohu.app.data.model.PostAuthor
import com.poohu.app.data.model.PostCategory
import com.poohu.app.data.repository.FeedRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ConcurrentHashMap
import kotlin.random.Random

/**
 * 首页真实信息流。
 *
 * 数据来自虎扑社区 SSR 列表页（`window.$$data=` 里的 `pageData.threads`）：
 * - `/` 是虎扑全站混合流；
 * - `/all-nba`、`/all-cba`、`/all-soccer` 等是各板块热帖流。
 *
 * 「推荐」每次固定抓全站混合流，再随机搭两个板块，并行抓取后交错合并并去重，
 * 既能覆盖全站内容，下拉刷新也会换一批。
 * 固定分区（NBA/CBA/足球/步行街/装备）不做随机轮转或打乱，直接按 SSR 列表原顺序展示。
 */
class HupuFeedRepository : FeedRepository {

    /** 虎扑 WAF 下发的验证 Cookie（如 acw_tc），后续请求必须带上才能拿到正常页面 */
    private val wafCookies = ConcurrentHashMap<String, String>()

    override suspend fun getPosts(tab: HomeTab): List<Post> = withContext(Dispatchers.IO) {
        val paths = if (tab == HomeTab.RECOMMEND) {
            listOf(ROOT_PATH) + MIXED_BOARD_POOL.shuffled().take(MIXED_EXTRA_BOARDS)
        } else {
            tabBoards(tab)
        }
        val lists = coroutineScope {
            paths.map { path ->
                async { runCatching { fetchBoard(path) }.getOrElse { emptyList() } }
            }.awaitAll()
        }.filter { it.isNotEmpty() }
        if (lists.isEmpty()) {
            throw IOException("虎扑内容加载失败，请检查网络后重试")
        }
        if (tab == HomeTab.RECOMMEND) {
            // 推荐保留随机轮转与交错打乱，让刷新能换一批内容
            val rotated = lists.map { rotateForDisplay(it) }
            interleave(rotated).distinctBy { it.id }
        } else {
            // 固定分区严格保持虎扑 SSR 页面顺序；足球多板块时按板块顺序拼接后去重
            lists.flatten().distinctBy { it.id }
        }
    }

    override suspend fun getPostAuthor(postId: Long): PostAuthor? = withContext(Dispatchers.IO) {
        if (postId <= 0) return@withContext null
        val json = runCatching {
            fetchText(
                url = "https://bbs.hupu.com/api/v2/threads?tid=$postId",
                accept = "application/json, text/plain, */*",
            )
        }.getOrNull()
        if (json.isNullOrBlank()) return@withContext null
        withContext(Dispatchers.Default) { parsePostAuthor(json) }
    }

    private fun parsePostAuthor(json: String): PostAuthor? {
        val root = runCatching { JSONObject(json) }.getOrNull() ?: return null
        if (root.optInt("code", 0) != 200) return null
        val author = root.optJSONObject("data")
            ?.optJSONObject("thread")
            ?.optJSONObject("author")
            ?: return null
        val name = clean(author.optString("puname")).ifEmpty { clean(author.optString("nickname")) }
        if (name.isEmpty()) return null
        val avatar = clean(author.optString("header")).ifEmpty { clean(author.optString("avatar")) }
        return PostAuthor(name = name, avatar = avatar)
    }

    private fun tabBoards(tab: HomeTab): List<String> = when (tab) {
        HomeTab.RECOMMEND -> listOf(ROOT_PATH)
        HomeTab.NBA -> listOf("/all-nba")
        HomeTab.CBA -> listOf("/all-cba")
        HomeTab.FOOTBALL -> listOf("/all-soccer", "/all-csl")
        HomeTab.WALKING_STREET -> listOf("/all-gambia")
        HomeTab.GEAR -> listOf("/all-gear")
    }

    private suspend fun fetchBoard(path: String): List<Post> = withContext(Dispatchers.IO) {
        val html = fetchText(
            url = "https://bbs.hupu.com$path",
            accept = "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8",
        )
        if (html.isBlank()) return@withContext emptyList()
        withContext(Dispatchers.Default) { parseBoardThreads(html, path) }
    }

    private fun fetchText(url: String, accept: String): String {
        repeat(2) { attempt ->
            val connection = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 8_000
                readTimeout = 12_000
                setRequestProperty("User-Agent", DESKTOP_UA)
                setRequestProperty("Accept", accept)
                setRequestProperty("Accept-Language", "zh-CN,zh;q=0.9")
                setRequestProperty("Referer", "https://bbs.hupu.com/")
                cookieHeader().takeIf { it.isNotEmpty() }?.let { setRequestProperty("Cookie", it) }
            }
            val body = try {
                val code = connection.responseCode
                storeResponseCookies(connection)
                if (code in 200..299) {
                    connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                } else {
                    ""
                }
            } finally {
                connection.disconnect()
            }
            if (!isWafChallenge(body) || attempt == 1) return body
            // 首次命中阿里云 WAF：响应已下发 acw_tc 等 Cookie，带上 Cookie 再请求一次
        }
        return ""
    }

    private fun cookieHeader(): String =
        wafCookies.entries.joinToString("; ") { "${it.key}=${it.value}" }

    private fun storeResponseCookies(connection: HttpURLConnection) {
        val fields = connection.headerFields ?: return
        for ((name, values) in fields) {
            if (!name.equals("Set-Cookie", ignoreCase = true)) continue
            values?.forEach { raw ->
                val first = raw.substringBefore(';').trim()
                val idx = first.indexOf('=')
                if (idx > 0) {
                    val key = first.substring(0, idx).trim()
                    val value = first.substring(idx + 1).trim()
                    if (key.isNotEmpty() && value.isNotEmpty()) wafCookies[key] = value
                }
            }
        }
    }

    private fun isWafChallenge(body: String): Boolean =
        body.contains("aliyun_waf", ignoreCase = true) ||
            body.contains("aliyunCaptcha", ignoreCase = true)

    private fun parseBoardThreads(html: String, path: String): List<Post> {
        val root = extractDollarData(html) ?: return emptyList()
        val pageData = root.optJSONObject("pageData") ?: return emptyList()
        val boardCategory = clean(pageData.optJSONObject("category")?.optString("name").orEmpty())
        val threads = pageData.optJSONArray("threads") ?: return emptyList()
        val result = ArrayList<Post>(threads.length())
        for (i in 0 until threads.length()) {
            val item = threads.optJSONObject(i) ?: continue
            val tid = clean(item.optString("tid"))
            val id = tid.toLongOrNull() ?: continue
            val title = cleanText(item.optString("title"))
            if (title.isEmpty()) continue
            val topicName = clean(item.optJSONObject("topic")?.optString("name").orEmpty())
                .ifEmpty { boardCategory.ifEmpty { "虎扑社区" } }
            val replies = item.optInt("replies", 0).coerceAtLeast(0)
            val lights = item.optInt("lights", 0).coerceAtLeast(0)
            result.add(
                Post(
                    id = id,
                    category = mapCategory(boardCategory, topicName, path),
                    title = title,
                    excerpt = cleanDesc(item.optString("desc")),
                    author = "",
                    publishedAt = "",
                    views = 0,
                    replies = replies,
                    likes = lights,
                    isPinned = false,
                    isHot = replies >= HOT_REPLY_THRESHOLD,
                    topic = topicName,
                ),
            )
        }
        return result
    }

    private fun mapCategory(boardCategory: String, topicName: String, path: String): PostCategory {
        when (path) {
            "/all-nba", "/all-cba" -> return PostCategory.BASKETBALL
            "/all-soccer", "/all-csl" -> return PostCategory.FOOTBALL
            "/all-gear" -> return PostCategory.GEAR
            "/all-gambia" -> return PostCategory.WALKING_STREET
        }
        val text = "$boardCategory $topicName".lowercase()
        return when {
            text.contains("装备") || text.contains("球鞋") || text.contains("跑鞋") -> PostCategory.GEAR
            text.contains("篮球") || text.contains("nba") || text.contains("cba") ||
                text.contains("首钢") || text.contains("华南虎") || text.contains("广厦") ||
                text.contains("男篮") || text.contains("女篮") -> PostCategory.BASKETBALL
            text.contains("足球") || text.contains("英超") || text.contains("西甲") ||
                text.contains("意甲") || text.contains("德甲") || text.contains("法甲") ||
                text.contains("中超") || text.contains("国足") || text.contains("欧冠") ||
                text.contains("亚冠") || text.contains("世预赛") -> PostCategory.FOOTBALL
            else -> PostCategory.WALKING_STREET
        }
    }

    /** 从 `window.$$data={...};` 中按平衡括号提取完整 JSON。 */
    private fun extractDollarData(html: String): JSONObject? {
        val keyIdx = html.indexOf("window.\$\$data=")
        if (keyIdx < 0) return null
        val start = html.indexOf('{', keyIdx)
        if (start < 0) return null
        var depth = 0
        var inString = false
        var escaped = false
        for (i in start until html.length) {
            val c = html[i]
            if (escaped) {
                escaped = false
                continue
            }
            when {
                c == '\\' && inString -> escaped = true
                c == '"' -> inString = !inString
                !inString && c == '{' -> depth++
                !inString && c == '}' -> {
                    depth--
                    if (depth == 0) {
                        return runCatching { JSONObject(html.substring(start, i + 1)) }.getOrNull()
                    }
                }
            }
        }
        return null
    }

    private fun clean(value: String?): String {
        val text = value?.trim().orEmpty()
        return if (text == "null" || text == "NULL") "" else text
    }

    private fun cleanText(raw: String?): String {
        var text = clean(raw)
        if (text.isEmpty()) return ""
        text = text.replace(Regex("(?i)<br\\s*/?>"), " ")
            .replace(Regex("<[^>]+>"), " ")
        text = decodeEntities(text)
        return text.replace(Regex("\\s+"), " ").trim()
    }

    private fun cleanDesc(raw: String?): String {
        var text = cleanText(raw)
        if (text.isEmpty()) return ""
        if (text.startsWith("{\"team\"")) return ""
        while (text.startsWith("[图片]")) {
            text = text.removePrefix("[图片]").trim()
        }
        if (text.isEmpty() || text == "[图片]") return ""
        return text
    }

    private fun decodeEntities(text: String): String {
        if (text.indexOf('&') < 0) return text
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
        return out
    }

    /** 环形平移：不改变帖子的相对热度顺序，只让每次刷新打头的帖子不同。 */
    private fun rotateForDisplay(list: List<Post>): List<Post> {
        if (list.size <= 1) return list
        val offset = Random.nextInt(list.size)
        return list.drop(offset) + list.take(offset)
    }

    /** 各板块轮流取一条并合并，每轮顺序再打乱，避免首屏被单一板块占满。 */
    private fun interleave(lists: List<List<Post>>): List<Post> {
        val out = ArrayList<Post>()
        val maxSize = lists.maxOfOrNull { it.size } ?: 0
        for (i in 0 until maxSize) {
            val round = lists.filter { i < it.size }.map { it[i] }
            out.addAll(round.shuffled())
        }
        return out
    }

    companion object {
        private const val ROOT_PATH = "/"
        private const val MIXED_EXTRA_BOARDS = 2
        private const val HOT_REPLY_THRESHOLD = 1_000
        private val MIXED_BOARD_POOL = listOf(
            "/all-nba",
            "/all-cba",
            "/all-lol",
            "/all-gg",
            "/all-soccer",
            "/all-csl",
            "/all-sports",
            "/all-ent",
            "/all-gear",
        )
        private const val DESKTOP_UA =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
                "(KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"
    }
}