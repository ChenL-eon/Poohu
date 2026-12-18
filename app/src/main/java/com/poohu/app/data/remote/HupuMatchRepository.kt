package com.poohu.app.data.remote

import com.poohu.app.data.hupu.HupuRawMatch
import com.poohu.app.data.hupu.HupuScheduleParser
import com.poohu.app.data.hupu.HupuUrls
import com.poohu.app.data.model.Match
import com.poohu.app.data.model.Sport
import com.poohu.app.data.repository.MatchRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID

/**
 * 真实的虎扑赛程数据源：调用虎扑公开只读接口 getScheduleListByTagForH5，不需要登录 Cookie。
 *
 * 做法参考 Miaopu（GPL-3.0）：
 * - 篮球：businessId = nba / cba
 * - 足球：businessId = epl / worldcup
 * - 再用公共热点接口 commonhotsports 补齐，并按 matchIntroduction 关键字过滤后归类到篮球 / 足球
 * - 任一来源失败不影响其它来源；全部失败才抛错，由上层回退演示数据
 */
class HupuMatchRepository : MatchRepository {

    private data class Channel(val businessId: String, val sport: Sport)

    private data class CachedRaw(val receivedAtMillis: Long, val matches: List<HupuRawMatch>)

    private val commonMutex = Mutex()

    @Volatile
    private var commonCache: CachedRaw? = null

    override suspend fun getMatches(): List<Match> = coroutineScope {
        val today = LocalDate.now()
        val tasks = buildList {
            CHANNELS.forEach { channel ->
                add(async { resultOf { loadChannel(channel, today) } })
            }
            add(async { resultOf { loadCommon(today) } })
        }
        val results = tasks.map { it.await() }
        val successes = results.mapNotNull { it.getOrNull() }
        if (successes.isEmpty()) {
            throw results.firstNotNullOfOrNull { it.exceptionOrNull() } ?: IOException("赛程加载失败")
        }
        successes.flatten()
            .filter { inWindow(it.startTimeMillis, today) }
            .sortedBy { it.startTimeMillis }
            .distinctBy { it.id }
    }

    private suspend fun loadChannel(channel: Channel, today: LocalDate): List<Match> {
        val json = fetch(HupuUrls.scheduleUrl(channel.businessId))
        val raw = withContext(Dispatchers.Default) { HupuScheduleParser.parseSchedule(json) }
        return raw.map { HupuScheduleParser.toMatch(it, channel.sport, today) }
    }

    private suspend fun loadCommon(today: LocalDate): List<Match> {
        val raw = loadCommonRaw()
        val matches = ArrayList<Match>()
        raw.forEach { item ->
            val intro = item.introduction
            when {
                BASKETBALL_COMMON_FILTER.containsMatchIn(intro) ->
                    matches.add(HupuScheduleParser.toMatch(item, Sport.BASKETBALL, today))
                FOOTBALL_COMMON_FILTER.containsMatchIn(intro) ->
                    matches.add(HupuScheduleParser.toMatch(item, Sport.FOOTBALL, today))
            }
        }
        return matches
    }

    private suspend fun loadCommonRaw(): List<HupuRawMatch> {
        val now = System.currentTimeMillis()
        commonCache?.takeIf { now - it.receivedAtMillis <= COMMON_CACHE_MILLIS }?.let { return it.matches }
        return commonMutex.withLock {
            val lockedNow = System.currentTimeMillis()
            commonCache?.takeIf { lockedNow - it.receivedAtMillis <= COMMON_CACHE_MILLIS }?.let {
                return@withLock it.matches
            }
            val json = fetch(HupuUrls.scheduleUrl(COMMON_BUSINESS_ID))
            val parsed = withContext(Dispatchers.Default) { HupuScheduleParser.parseSchedule(json) }
            commonCache = CachedRaw(lockedNow, parsed)
            parsed
        }
    }

    private suspend fun fetch(url: String): String = withContext(Dispatchers.IO) {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 10_000
            readTimeout = 15_000
            setRequestProperty("Accept", "application/json")
            setRequestProperty("User-Agent", USER_AGENT)
            setRequestProperty("reqId", UUID.randomUUID().toString())
            setRequestProperty("Referer", HupuUrls.DETAIL_BASE)
        }
        try {
            val code = connection.responseCode
            if (code !in 200..299) throw IOException("虎扑赛程接口返回 HTTP $code")
            connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally {
            connection.disconnect()
        }
    }

    private suspend fun <T> resultOf(block: suspend () -> T): Result<T> = try {
        Result.success(block())
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Result.failure(e)
    }

    /** 只展示今天前 2 天到未来 7 天的比赛，避免把接口返回的整月赛程全部铺开。 */
    private fun inWindow(startTimeMillis: Long, today: LocalDate): Boolean {
        if (startTimeMillis <= 0L) return true
        val date = Instant.ofEpochMilli(startTimeMillis).atZone(ZoneId.systemDefault()).toLocalDate()
        return !date.isBefore(today.minusDays(PAST_DAYS)) && !date.isAfter(today.plusDays(FUTURE_DAYS))
    }

    private companion object {
        const val COMMON_BUSINESS_ID = "commonhotsports"
        const val COMMON_CACHE_MILLIS = 60_000L
        /** 展示接口返回的全部赛程（通常是当前月份），窗口放宽到前后一个月 */
        const val PAST_DAYS = 31L
        const val FUTURE_DAYS = 31L
        const val USER_AGENT =
            "Mozilla/5.0 (Linux; Android 14; Poohu/1.0) AppleWebKit/537.36 Chrome/124 Mobile Safari/537.36"

        val CHANNELS = listOf(
            Channel("nba", Sport.BASKETBALL),
            Channel("cba", Sport.BASKETBALL),
            Channel("epl", Sport.FOOTBALL),
            Channel("worldcup", Sport.FOOTBALL),
        )

        val BASKETBALL_COMMON_FILTER =
            Regex("NBA|CBA|中国篮球|男篮|女篮|WNBA|CUBAL|CUBA|篮球", RegexOption.IGNORE_CASE)
        val FOOTBALL_COMMON_FILTER = Regex(
            "英超|Premier League|西甲|意甲|德甲|法甲|中超|欧冠|欧联|亚冠|足总杯|德国杯|世俱杯|英冠|中甲|足球世界杯",
            RegexOption.IGNORE_CASE,
        )
    }
}