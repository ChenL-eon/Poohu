package com.poohu.app.data.model

enum class Sport(val label: String) {
    BASKETBALL("篮球"),
    FOOTBALL("足球"),
}

enum class MatchStatus(val label: String) {
    LIVE("进行中"),
    UPCOMING("未开始"),
    FINISHED("已结束"),
}

data class Team(
    val name: String,
    /** 三字母缩写，用于圆形队徽占位 */
    val abbr: String,
    /** 队伍主色，ARGB */
    val colorArgb: Long,
)

data class Match(
    val id: Long,
    val sport: Sport,
    val league: String,
    val home: Team,
    val away: Team,
    val status: MatchStatus,
    val homeScore: Int? = null,
    val awayScore: Int? = null,
    /** "今天" / "明天" / "12-19 周六" */
    val dateLabel: String,
    /** "19:35" */
    val startTime: String,
    /** 进行中的阶段，如 "第4节 08:12" */
    val phase: String? = null,
    val venue: String? = null,
)