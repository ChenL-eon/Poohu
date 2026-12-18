package com.poohu.app.data.hupu

import com.poohu.app.data.model.Match
import com.poohu.app.data.model.MatchStatus
import com.poohu.app.data.model.Sport
import com.poohu.app.data.model.Team
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** 从虎扑赛程接口抽取出的单场比赛原始信息（与业务模型解耦，再按项目映射成 [Match]）。 */
data class HupuRawMatch(
    val id: String,
    val league: String,
    val introduction: String,
    val statusCode: String?,
    val statusDesc: String?,
    val startTimeMillis: Long,
    val homeName: String?,
    val homeScore: String?,
    val awayName: String?,
    val awayScore: String?,
    val homeLogo: String? = null,
    val awayLogo: String? = null,
    val detailUrl: String? = null,
)

/**
 * 解析虎扑赛程接口 `result.dayGameData[].matchData[]`。
 * 只取展示需要的字段，未知字段一律忽略，接口新增字段不会影响解析。
 */
object HupuScheduleParser {

    fun parseSchedule(json: String): List<HupuRawMatch> {
        val root = JSONObject(json)
        val result = root.optJSONObject("result") ?: error("虎扑赛程响应缺少 result")
        val days = result.optJSONArray("dayGameData") ?: return emptyList()
        val matches = ArrayList<HupuRawMatch>()
        for (i in 0 until days.length()) {
            val day = days.optJSONObject(i) ?: continue
            val matchData = day.optJSONArray("matchData") ?: continue
            for (j in 0 until matchData.length()) {
                val item = matchData.optJSONObject(j) ?: continue
                parseMatch(item)?.let(matches::add)
            }
        }
        return matches
    }

    private fun parseMatch(item: JSONObject): HupuRawMatch? {
        val matchId = item.optString("matchId").trim()
        val uniqueKey = item.optString("uniqueKey").trim()
        val businessType = item.optString("businessType").trim()
        val id = uniqueKey.ifEmpty {
            if (businessType.isNotEmpty() && matchId.isNotEmpty()) "$businessType:$matchId" else matchId
        }
        if (id.isEmpty()) return null

        val members = item.optJSONObject("againstInfo")?.optJSONArray("memberInfos")
        val teams = ArrayList<JSONObject>(2)
        if (members != null) {
            for (i in 0 until members.length()) members.optJSONObject(i)?.let(teams::add)
        }
        if (teams.isEmpty()) return null

        val intro = item.optString("matchIntroduction").trim()
        val scoreItemKey = item.optJSONObject("scoreItemKey")
        val outBizType = scoreItemKey?.optString("outBizType")?.trim().orEmpty()
        val outBizNo = scoreItemKey?.optString("outBizNo")?.trim().orEmpty()
        val detailUrl = if (outBizType.isNotEmpty() && outBizNo.isNotEmpty()) {
            HupuUrls.detailUrl(outBizType, outBizNo)
        } else {
            null
        }
        return HupuRawMatch(
            id = id,
            league = intro,
            introduction = intro,
            statusCode = item.optString("matchStatus").trim().ifEmpty { null },
            statusDesc = item.optString("matchStatusDesc").trim().ifEmpty { null },
            startTimeMillis = item.optString("matchStartTimeStamp").toLongOrNull()
                ?: item.optLong("matchStartTimeStamp", 0L),
            homeName = teams.getOrNull(0)?.optString("memberName")?.trim()?.ifEmpty { null },
            homeScore = teams.getOrNull(0).scoreOrNull(),
            awayName = teams.getOrNull(1)?.optString("memberName")?.trim()?.ifEmpty { null },
            awayScore = teams.getOrNull(1).scoreOrNull(),
            homeLogo = HupuUrls.imageUrl(teams.getOrNull(0)?.optString("memberLogo")),
            awayLogo = HupuUrls.imageUrl(teams.getOrNull(1)?.optString("memberLogo")),
            detailUrl = detailUrl,
        )
    }

    private fun JSONObject?.scoreOrNull(): String? {
        val value = this?.optString("memberBaseScore")?.trim().orEmpty()
        return value.takeUnless { it.isEmpty() || it == "-" }
    }

    fun statusOf(raw: HupuRawMatch): MatchStatus = when (raw.statusCode?.uppercase()) {
        "LIVE", "ONGOING", "PROCESSING", "INPROGRESS" -> MatchStatus.LIVE
        "COMPLETED", "CANCELLED" -> MatchStatus.FINISHED
        else -> {
            val text = raw.statusDesc.orEmpty()
            when {
                text.contains("进行") || text.contains("直播") -> MatchStatus.LIVE
                text.contains("结束") || text.contains("完赛") || text.contains("取消") -> MatchStatus.FINISHED
                else -> MatchStatus.UPCOMING
            }
        }
    }

    /** 把原始记录映射成比赛页使用的 [Match]，日期标签按设备本地时区相对今天生成。 */
    fun toMatch(raw: HupuRawMatch, sport: Sport, today: LocalDate = LocalDate.now()): Match {
        val status = statusOf(raw)
        val dateTime = if (raw.startTimeMillis > 0L) {
            Instant.ofEpochMilli(raw.startTimeMillis).atZone(ZoneId.systemDefault()).toLocalDateTime()
        } else {
            null
        }
        val showScore = status != MatchStatus.UPCOMING
        return Match(
            id = raw.id,
            sport = sport,
            league = raw.league.ifBlank { "比赛" },
            competition = competitionOf(raw.league),
            home = teamOf(raw.homeName ?: "待定", raw.homeLogo),
            away = teamOf(raw.awayName ?: "待定", raw.awayLogo),
            status = status,
            homeScore = raw.homeScore?.toIntOrNull()?.takeIf { showScore },
            awayScore = raw.awayScore?.toIntOrNull()?.takeIf { showScore },
            dateLabel = dateTime?.toLocalDate()?.let { formatDateLabel(it, today) }.orEmpty(),
            startTime = dateTime?.toLocalTime()?.format(TIME_FORMAT).orEmpty(),
            phase = if (status == MatchStatus.LIVE) raw.statusDesc else null,
            venue = null,
            startTimeMillis = raw.startTimeMillis,
            detailUrl = raw.detailUrl,
        )
    }

    /** 把虎扑的赛事介绍文案（如「NBA常规赛」「英超联赛」）归类成筛选用的赛事名。 */
    fun competitionOf(league: String): String {
        val text = league.trim()
        if (text.isEmpty()) return "其他"
        return COMPETITION_RULES.firstOrNull { (_, regex) -> regex.containsMatchIn(text) }?.first
            ?: text
    }

    private val COMPETITION_RULES = listOf(
        "NBA" to Regex("NBA", RegexOption.IGNORE_CASE),
        "CBA" to Regex("CBA", RegexOption.IGNORE_CASE),
        "英超" to Regex("英超|Premier League", RegexOption.IGNORE_CASE),
        "世界杯" to Regex("世界杯"),
        "中超" to Regex("中超"),
        "西甲" to Regex("西甲"),
        "意甲" to Regex("意甲"),
        "德甲" to Regex("德甲"),
        "法甲" to Regex("法甲"),
        "欧冠" to Regex("欧冠"),
        "欧联" to Regex("欧联"),
        "亚冠" to Regex("亚冠"),
    )

    fun formatDateLabel(date: LocalDate, today: LocalDate): String = when (date) {
        today -> "今天"
        today.plusDays(1) -> "明天"
        today.minusDays(1) -> "昨天"
        else -> date.format(DATE_FORMAT)
    }

    private fun teamOf(name: String, logoUrl: String?): Team = Team(
        name = name,
        abbr = abbrOf(name),
        colorArgb = colorOf(name),
        logoUrl = logoUrl,
    )

    /** 中文队名取前两个汉字，英文缩写取前三个字母。 */
    private fun abbrOf(name: String): String {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return "?"
        val ascii = trimmed.all { it.code < 128 }
        return if (ascii) trimmed.take(3).uppercase(Locale.US) else trimmed.take(2)
    }

    private fun colorOf(name: String): Long {
        val index = (name.hashCode() and 0x7FFFFFFF) % TEAM_COLORS.size
        return TEAM_COLORS[index]
    }

    private val TEAM_COLORS = longArrayOf(
        0xFF552583, 0xFF1D428A, 0xFF007A33, 0xFFCE1141, 0xFF006BB6,
        0xFFEF0107, 0xFF6CABDD, 0xFFC8102E, 0xFFDA291C, 0xFF004D98,
        0xFF1F6FB2, 0xFFE63946, 0xFF2A6F97, 0xFF6A4C93, 0xFFB08D3F,
    )

    private val TIME_FORMAT = DateTimeFormatter.ofPattern("HH:mm", Locale.CHINA)
    private val DATE_FORMAT = DateTimeFormatter.ofPattern("MM-dd EEE", Locale.CHINA)
}