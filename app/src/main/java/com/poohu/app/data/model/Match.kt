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
    /** 圆形队徽占位上的缩写：中文取前两字，英文取前三个字母 */
    val abbr: String,
    /** 队伍主色，ARGB */
    val colorArgb: Long,
    /** 真实队徽地址（来自虎扑赛程接口的 memberLogo）；为空时退回缩写色块 */
    val logoUrl: String? = null,
)

data class Match(
    val id: String,
    val sport: Sport,
    /** 展示用的赛事名称，例如「NBA常规赛」「英超联赛」 */
    val league: String,
    /** 用于二级筛选的赛事归类，例如「NBA」「CBA」「英超」「世界杯」 */
    val competition: String = league,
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
    /** 开赛时间戳（毫秒）；演示数据没有真实时间，默认为 0 */
    val startTimeMillis: Long = 0L,
    /** 虎扑官方比赛详情页地址；演示数据为空 */
    val detailUrl: String? = null,
)