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
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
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
 * 「推荐」的做法：把全站热帖和若干板块页抓成一个约 200~300 条的池子缓存起来，
 * 每次刷新/加载更多都从这个池子里往后切一批（30 条），走完一轮就重建池子。
 * 同时每次刷新再从步行街的游标接口取 10 条全新帖子混进去——这是目前唯一支持真翻页的接口，
 * 用来保证刷新后总有没见过的内容。
 * 固定分区（NBA/CBA/足球/步行街/装备）不做随机轮转或打乱，直接按 SSR 列表原顺序展示。
 */
class HupuFeedRepository : FeedRepository {

    /** 虎扑 WAF 下发的验证 Cookie（如 acw_tc），后续请求必须带上才能拿到正常页面 */
    private val wafCookies = ConcurrentHashMap<String, String>()

    /** 推荐页池子：全站热帖 + 若干板块合并后的候选集合 */
    @Volatile
    private var recommendPool: List<Post> = emptyList()
    @Volatile
    private var recommendPoolAt = 0L
    private val poolMutex = Mutex()

    /** 推荐页游标：下一次从池子的第几条开始切窗口 */
    private val cursorMutex = Mutex()
    private var recommendCursor = 0

    /** 步行街游标接口的下一页位置，保证每次刷新都能拿到新帖 */
    private val walkingMutex = Mutex()
    private var walkingCursor = ""

    override suspend fun getPosts(tab: HomeTab): List<Post> = withContext(Dispatchers.IO) {
        when (tab) {
            HomeTab.RECOMMEND -> recommendBatch(withFresh = true)
            else -> fixedTabPosts(tab)
        }
    }

    override suspend fun getMorePosts(tab: HomeTab): List<Post> = withContext(Dispatchers.IO) {
        if (tab != HomeTab.RECOMMEND) return@withContext emptyList()
        recommendBatch(withFresh = false)
    }

    /** 推荐：取池子里的下一窗口，首屏/刷新额外混入步行街的最新帖。 */
    private suspend fun recommendBatch(withFresh: Boolean): List<Post> {
        val pool = ensureRecommendPool()
        val window = takeRecommendWindow(pool)
        if (!withFresh) return window
        val fresh = runCatching { fetchWalkingStreetFresh() }.getOrElse { emptyList() }
        if (fresh.isEmpty()) return window
        // 新鲜内容插在前几条之后，既有热帖打头，也能明显看到新帖
        val merged = ArrayList<Post>(window.size + fresh.size)
        val seen = HashSet<Long>()
        window.take(FRESH_INSERT_AFTER).forEach { if (seen.add(it.id)) merged.add(it) }
        fresh.forEach { if (seen.add(it.id)) merged.add(it) }
        window.drop(FRESH_INSERT_AFTER).forEach { if (seen.add(it.id)) merged.add(it) }
        return merged
    }

    /**
     * 取池子：缓存 10 分钟内直接复用；一轮窗口走完（游标回到 0）或过期时重建，
     * 重建会重新随机挑板块，所以每轮内容都不一样。网络失败时继续用旧池子。
     */
    private suspend fun ensureRecommendPool(): List<Post> {
        val now = System.currentTimeMillis()
        if (recommendPool.isNotEmpty() && now - recommendPoolAt < POOL_TTL_MS) return recommendPool
        // 同一时间只允许一次池子重建，避免启动/连续刷新并发打满请求被虎扑限流
        return poolMutex.withLock {
            val lockedNow = System.currentTimeMillis()
            if (recommendPool.isNotEmpty() && lockedNow - recommendPoolAt < POOL_TTL_MS) {
                return@withLock recommendPool
            }
            val paths = listOf(ROOT_PATH) + MIXED_BOARD_POOL.shuffled().take(MIXED_EXTRA_BOARDS)
            val lists = coroutineScope {
                paths.map { path ->
                    async { runCatching { fetchBoard(path) }.getOrElse { emptyList() } }
                }.awaitAll()
            }.filter { it.isNotEmpty() }
            if (lists.isEmpty()) {
                if (recommendPool.isNotEmpty()) return@withLock recommendPool
                throw IOException("虎扑内容加载失败，请检查网络后重试")
            }
            val merged = interleave(lists.map { rotateForDisplay(it) }).distinctBy { it.id }
            recommendPool = merged
            recommendPoolAt = lockedNow
            cursorMutex.withLock {
                recommendCursor = if (merged.isEmpty()) 0 else recommendCursor % merged.size
            }
            merged
        }
    }

    /** 从游标处切出 30 条（到尾部自动绕回），并把游标推进到下一批起点。 */
    private suspend fun takeRecommendWindow(pool: List<Post>): List<Post> {
        if (pool.isEmpty()) return emptyList()
        return cursorMutex.withLock {
            val count = minOf(WINDOW_SIZE, pool.size)
            val out = ArrayList<Post>(count)
            var index = recommendCursor % pool.size
            repeat(count) {
                out.add(pool[index])
                index = (index + 1) % pool.size
            }
            recommendCursor = index
            // 走完一轮就让池子过期，下次刷新重新抓，避免翻来覆去都是同一批
            if (recommendCursor == 0) recommendPoolAt = 0L
            out
        }
    }

    /** 步行街游标接口：每次取一页 10 条新帖，并记住下一页位置。 */
    private suspend fun fetchWalkingStreetFresh(): List<Post> {
        return walkingMutex.withLock {
            val body = fetchText(
                url = "https://m.hupu.com/api/v2/bbs/walkingStreet/threads?page=1&cursor=$walkingCursor",
                accept = "application/json, text/plain, */*",
                timeoutBudgetMs = 3_000,
            )
            if (body.isBlank()) return@withLock emptyList()
            val root = runCatching { JSONObject(body) }.getOrNull() ?: return@withLock emptyList()
            if (root.optInt("code", 0) != 200) return@withLock emptyList()
            val data = root.optJSONObject("data") ?: return@withLock emptyList()
            clean(data.optString("cursor")).takeIf { it.isNotEmpty() }?.let { walkingCursor = it }
            val items = data.optJSONArray("threadList") ?: return@withLock emptyList()
            val result = ArrayList<Post>(items.length())
            for (i in 0 until items.length()) {
                val item = items.optJSONObject(i) ?: continue
                val id = clean(item.optString("tid")).toLongOrNull() ?: continue
                val title = cleanText(item.optString("title"))
                if (title.isEmpty()) continue
                val replies = item.optInt("replies", 0).coerceAtLeast(0)
                result.add(
                    Post(
                        id = id,
                        category = PostCategory.WALKING_STREET,
                        title = title,
                        excerpt = "",
                        author = clean(item.optString("userName")),
                        avatar = clean(item.optString("userHeader")),
                        publishedAt = clean(item.optString("time")),
                        views = 0,
                        replies = replies,
                        likes = item.optInt("recommendCount", 0).coerceAtLeast(0),
                        isPinned = false,
                        isHot = replies >= HOT_REPLY_THRESHOLD,
                        topic = clean(item.optString("topicName")).ifEmpty { "步行街" },
                        cover = walkingThumb(item.optJSONArray("picList")),
                    ),
                )
            }
            result
        }
    }

    /** 固定分区：严格按虎扑原始顺序返回（体育分区走官方频道资讯流，其余走社区 SSR 列表）。 */
    private suspend fun fixedTabPosts(tab: HomeTab): List<Post> {
        if (tab == HomeTab.NBA || tab == HomeTab.CBA || tab == HomeTab.FOOTBALL) {
            val posts = fetchLeagueNews(tab)
            if (posts.isEmpty()) {
                throw IOException("虎扑资讯加载失败，请检查网络后重试")
            }
            return posts
        }
        val paths = tabBoards(tab)
        val lists = coroutineScope {
            paths.map { path ->
                async { runCatching { fetchBoard(path) }.getOrElse { emptyList() } }
            }.awaitAll()
        }.filter { it.isNotEmpty() }
        if (lists.isEmpty()) {
            throw IOException("虎扑内容加载失败，请检查网络后重试")
        }
        // 足球多板块时按板块顺序拼接后去重
        return lists.flatten().distinctBy { it.id }
    }

    /**
     * 体育分区资讯：同时取官方频道页和虎扑实时资讯接口，合并后按「置顶 + 最新」展示。
     *
     * 官方频道页（`m.hupu.com/nba` 等）是服务端 pageCache 生成的快照，实测会比官方 App 晚
     * 几分钟到十几分钟；PC 首页的 `/home/v1/news` 接口几乎是实时的，但没有发布时间和置顶标记，
     * 所以用频道页补齐置顶、时间和其余旧条目，用实时接口把频道页缓存还没刷出来的新帖顶上来。
     */
    private suspend fun fetchLeagueNews(tab: HomeTab): List<Post> = withContext(Dispatchers.IO) {
        val channel = when (tab) {
            HomeTab.NBA -> "nba"
            HomeTab.CBA -> "cba"
            HomeTab.FOOTBALL -> "soccer"
            else -> return@withContext emptyList()
        }
        val (channelPosts, realtimePosts) = coroutineScope {
            val channelDeferred = async {
                runCatching { fetchChannelNews(channel, tab) }.getOrElse { emptyList() }
            }
            val realtimeDeferred = async {
                runCatching { fetchRealtimeNews(tab) }.getOrElse { emptyList() }
            }
            channelDeferred.await() to realtimeDeferred.await()
        }
        if (channelPosts.isEmpty() && realtimePosts.isEmpty()) return@withContext emptyList()
        mergeLeagueNews(channelPosts, realtimePosts)
    }

    private suspend fun fetchChannelNews(channel: String, tab: HomeTab): List<Post> {
        val html = fetchText(
            url = "https://m.hupu.com/$channel",
            accept = "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8",
            readTimeoutMs = 7_000,
            timeoutBudgetMs = 10_000,
        )
        if (html.isBlank()) return emptyList()
        return withContext(Dispatchers.Default) { parseLeagueNews(html, tab) }
    }

    /** 虎扑 PC 首页实时资讯接口：按发布时间倒序返回全站最新资讯，按分区筛出篮球/足球相关条目。 */
    private suspend fun fetchRealtimeNews(tab: HomeTab): List<Post> {
        val pages = if (tab == HomeTab.FOOTBALL) FOOTBALL_API_PAGES else BASKETBALL_API_PAGES
        val bodies = coroutineScope {
            (1..pages).map { page ->
                async {
                    fetchText(
                        url = "https://www.hupu.com/home/v1/news?pageNo=$page&pageSize=50",
                        accept = "application/json, text/plain, */*",
                        readTimeoutMs = 4_000,
                        timeoutBudgetMs = 5_000,
                    )
                }
            }.awaitAll()
        }
        val isFootball = tab == HomeTab.FOOTBALL
        val category = if (isFootball) PostCategory.FOOTBALL else PostCategory.BASKETBALL
        val topic = if (isFootball) "足球资讯" else "篮球资讯"
        val result = LinkedHashMap<Long, Post>()
        withContext(Dispatchers.Default) {
            for (body in bodies) {
                if (body.isBlank()) continue
                val root = runCatching { JSONObject(body) }.getOrNull() ?: continue
                val items = root.optJSONArray("data") ?: continue
                for (i in 0 until items.length()) {
                    val item = items.optJSONObject(i) ?: continue
                    val topicName = clean(item.optString("topicName"))
                    val topicMatches = when (tab) {
                        HomeTab.FOOTBALL -> isFootballTopic(topicName)
                        HomeTab.CBA -> isCbaTopic(topicName)
                        else -> isBasketballTopic(topicName)
                    }
                    if (!topicMatches) continue
                    val id = clean(item.optString("tid")).toLongOrNull() ?: continue
                    if (result.containsKey(id)) continue
                    val title = cleanText(item.optString("title"))
                    if (title.isEmpty()) continue
                    val replies = item.optInt("replies", 0).coerceAtLeast(0)
                    result[id] = Post(
                        id = id,
                        category = category,
                        title = title,
                        excerpt = "",
                        author = "",
                        publishedAt = "",
                        views = 0,
                        replies = replies,
                        likes = item.optInt("lights", 0).coerceAtLeast(0),
                        isPinned = false,
                        isHot = replies >= HOT_REPLY_THRESHOLD,
                        topic = topic,
                        cover = HupuUrls.thumbnailUrl(clean(item.optString("img"))).orEmpty(),
                    )
                }
            }
        }
        return result.values.toList()
    }

    private fun isBasketballTopic(topic: String): Boolean =
        topic.contains("篮球") || topic.contains("NBA", ignoreCase = true) ||
            topic.contains("CBA", ignoreCase = true)

    private fun isCbaTopic(topic: String): Boolean = topic.contains("CBA", ignoreCase = true)

    private fun isFootballTopic(topic: String): Boolean {
        if (topic.contains("足球")) return true
        return listOf("英超", "西甲", "意甲", "德甲", "法甲", "欧冠", "亚冠", "中超", "国足", "世界杯", "欧洲杯", "美洲杯")
            .any { topic.contains(it) }
    }

    private suspend fun mergeLeagueNews(channelPosts: List<Post>, realtimePosts: List<Post>): List<Post> {
        val channelById = channelPosts.associateBy { it.id }
        val merged = ArrayList<Post>(LEAGUE_NEWS_LIMIT)
        val seen = HashSet<Long>()
        channelPosts.filter { it.isPinned }.forEach { post ->
            if (merged.size < LEAGUE_NEWS_LIMIT && seen.add(post.id)) merged.add(post)
        }
        realtimePosts.forEach { post ->
            if (merged.size < LEAGUE_NEWS_LIMIT && seen.add(post.id)) {
                val channelPost = channelById[post.id]
                merged.add(
                    if (channelPost != null && channelPost.publishedAt.isNotBlank()) {
                        post.copy(publishedAt = channelPost.publishedAt)
                    } else {
                        post
                    },
                )
            }
        }
        // 实时接口条数不够时，用频道页剩下的条目补齐
        if (merged.size < LEAGUE_NEWS_LIMIT) {
            channelPosts.forEach { post ->
                if (merged.size < LEAGUE_NEWS_LIMIT && seen.add(post.id)) merged.add(post)
            }
        }
        val missingTimeIds = merged.filter { it.publishedAt.isBlank() }.map { it.id }
        if (missingTimeIds.isEmpty()) return merged
        val times = fetchThreadTimes(missingTimeIds)
        if (times.isEmpty()) return merged
        return merged.map { post ->
            val time = times[post.id]
            if (post.publishedAt.isBlank() && time != null) post.copy(publishedAt = time) else post
        }
    }

    /** 实时接口不返回发布时间，对频道页里还没有的帖子补抓一次详情页顶部的发布时间。 */
    private suspend fun fetchThreadTimes(ids: List<Long>): Map<Long, String> {
        val limited = ids.take(MAX_THREAD_TIME_FETCHES)
        val result = withTimeoutOrNull(THREAD_TIME_BUDGET_MS) {
            val semaphore = Semaphore(THREAD_TIME_CONCURRENCY)
            coroutineScope {
                limited.map { id ->
                    async {
                        semaphore.withPermit {
                            val html = fetchText(
                                url = "https://bbs.hupu.com/$id.html",
                                accept = "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8",
                                readTimeoutMs = 1_500,
                                timeoutBudgetMs = 2_000,
                            )
                            id to parseThreadPublishedAt(html)
                        }
                    }
                }.awaitAll()
            }.filter { it.second.isNotBlank() }.toMap()
        }
        return result ?: emptyMap()
    }

    private fun parseThreadPublishedAt(html: String): String {
        if (html.isBlank()) return ""
        val exact = Regex("post-user-comp-info-top-time[^>]*>(\\d{4}-\\d{2}-\\d{2} \\d{2}:\\d{2}:\\d{2})").find(html)
        val raw = exact?.groupValues?.get(1)
            ?: Regex("\\d{4}-\\d{2}-\\d{2} \\d{2}:\\d{2}:\\d{2}").find(html)?.value
            ?: return ""
        return if (raw.length >= 16) raw.substring(5, 16) else raw
    }

    private fun parseLeagueNews(html: String, tab: HomeTab): List<Post> {
        val root = extractNextData(html) ?: return emptyList()
        val pageProps = root.optJSONObject("props")?.optJSONObject("pageProps") ?: return emptyList()
        val items = pageProps.optJSONArray("newsData") ?: pageProps.optJSONArray("news") ?: return emptyList()
        val isFootball = tab == HomeTab.FOOTBALL
        val category = if (isFootball) PostCategory.FOOTBALL else PostCategory.BASKETBALL
        val topic = if (isFootball) "足球资讯" else "篮球资讯"
        val result = ArrayList<Post>(items.length())
        for (i in 0 until items.length()) {
            val item = items.optJSONObject(i) ?: continue
            // 没有 tid 的是活动/评分推广链接，点不进帖子详情，直接跳过
            val id = clean(item.optString("tid")).toLongOrNull() ?: continue
            val title = cleanText(item.optString("title"))
            if (title.isEmpty()) continue
            val replies = item.optInt("replies", 0).coerceAtLeast(0)
            val lights = item.optInt("lights", 0).coerceAtLeast(0)
            val rawTime = clean(item.optString("publishTime"))
            val publishedAt = if (rawTime.length >= 16) rawTime.substring(5, 16) else rawTime
            result.add(
                Post(
                    id = id,
                    category = category,
                    title = title,
                    excerpt = "",
                    author = "",
                    publishedAt = publishedAt,
                    views = 0,
                    replies = replies,
                    likes = lights,
                    isPinned = hasPinnedBadge(item.optJSONArray("badge")),
                    isHot = replies >= HOT_REPLY_THRESHOLD,
                    topic = topic,
                    cover = HupuUrls.thumbnailUrl(clean(item.optString("img"))).orEmpty(),
                ),
            )
        }
        return result
    }

    private fun hasPinnedBadge(badges: JSONArray?): Boolean {
        if (badges == null) return false
        for (i in 0 until badges.length()) {
            val badge = badges.optJSONObject(i) ?: continue
            if (clean(badge.optString("name")) == "置顶") return true
        }
        return false
    }

    /** 从 Next.js 页面的 `<script id="__NEXT_DATA__">` 中提取页面数据 JSON。 */
    private fun extractNextData(html: String): JSONObject? {
        val marker = "<script id=\"__NEXT_DATA__\""
        val start = html.indexOf(marker)
        if (start < 0) return null
        val openEnd = html.indexOf('>', start)
        if (openEnd < 0) return null
        val close = html.indexOf("</script>", openEnd)
        if (close < 0) return null
        val body = html.substring(openEnd + 1, close).trim()
        return runCatching { JSONObject(body) }.getOrNull()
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

    private fun fetchText(
        url: String,
        accept: String,
        readTimeoutMs: Int = 4_500,
        timeoutBudgetMs: Int = 8_000,
    ): String {
        val deadline = System.currentTimeMillis() + timeoutBudgetMs
        var attempt = 0
        while (attempt < MAX_ATTEMPTS) {
            val remaining = deadline - System.currentTimeMillis()
            if (remaining <= 0L) break
            // 连接 + 读取两段超时之和不超过剩余预算，保证整个请求有硬上限
            val connectBudget = minOf(CONNECT_TIMEOUT_MS.toLong(), remaining / 2)
                .toInt().coerceAtLeast(500)
            val readBudget = minOf(readTimeoutMs.toLong(), remaining - connectBudget)
                .toInt().coerceAtLeast(500)
            val connection = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = connectBudget
                readTimeout = readBudget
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
            } catch (e: IOException) {
                // 超时/连接被重置：在总时间预算内稍等重试
                ""
            } finally {
                connection.disconnect()
            }
            if (body.isNotBlank() && !isWafChallenge(body)) return body
            if (body.isNotBlank() && attempt == MAX_ATTEMPTS - 1) return body
            attempt++
            if (attempt < MAX_ATTEMPTS) {
                // 命中阿里云 WAF 时响应已下发 acw_tc 等 Cookie，带上 Cookie 直接重试
                val sleepMs = minOf(300L, deadline - System.currentTimeMillis())
                if (sleepMs > 0L) Thread.sleep(sleepMs)
            }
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
                    cover = clean(item.optString("cover")).let { HupuUrls.imageUrl(it).orEmpty() },
                ),
            )
        }
        return result
    }

    /** 步行街游标接口的缩略图：取 picList 第一张，换成虎扑列表同款 4:3 小图。 */
    private fun walkingThumb(picList: JSONArray?): String {
        val first = picList?.optJSONObject(0) ?: return ""
        return HupuUrls.thumbnailUrl(clean(first.optString("url"))).orEmpty()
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
        private const val CONNECT_TIMEOUT_MS = 3_000
        private const val MAX_ATTEMPTS = 2
        private const val ROOT_PATH = "/"
        /** 推荐池子额外抓几个板块（含全站热帖共 4 个页面，约 280 条候选） */
        private const val MIXED_EXTRA_BOARDS = 3
        private const val HOT_REPLY_THRESHOLD = 1_000
        /** 推荐每次返回的条数 */
        private const val WINDOW_SIZE = 30
        /** 体育分区资讯每页展示的条数（与官方频道页一致） */
        private const val LEAGUE_NEWS_LIMIT = 35
        private const val BASKETBALL_API_PAGES = 3
        private const val FOOTBALL_API_PAGES = 4
        private const val MAX_THREAD_TIME_FETCHES = 16
        private const val THREAD_TIME_CONCURRENCY = 8
        private const val THREAD_TIME_BUDGET_MS = 2_500L
        /** 步行街新帖插在第几条之后 */
        private const val FRESH_INSERT_AFTER = 3
        /** 池子复用时长；走完一轮会提前失效 */
        private const val POOL_TTL_MS = 10 * 60 * 1000L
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