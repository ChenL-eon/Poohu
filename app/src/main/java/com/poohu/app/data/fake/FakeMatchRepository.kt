package com.poohu.app.data.fake

import com.poohu.app.data.model.Match
import com.poohu.app.data.model.MatchStatus
import com.poohu.app.data.model.Sport
import com.poohu.app.data.model.Team
import com.poohu.app.data.repository.MatchRepository
import kotlinx.coroutines.delay

/**
 * 比赛页假数据源：比分、场次均为演示用，不代表真实赛果。
 */
class FakeMatchRepository : MatchRepository {

    override suspend fun getMatches(): List<Match> {
        delay(350)
        return SAMPLE_MATCHES
    }
}

private fun team(name: String, abbr: String, colorArgb: Long) = Team(name, abbr, colorArgb)

private val SAMPLE_MATCHES = listOf(
    Match(
        id = "1",
        sport = Sport.BASKETBALL,
        league = "NBA",
        home = team("湖人", "LAL", 0xFF552583),
        away = team("勇士", "GSW", 0xFF1D428A),
        status = MatchStatus.LIVE,
        homeScore = 102,
        awayScore = 98,
        dateLabel = "今天",
        startTime = "10:30",
        phase = "第4节 08:12",
        venue = "Crypto.com 球馆",
    ),
    Match(
        id = "2",
        sport = Sport.BASKETBALL,
        league = "CBA",
        home = team("辽宁", "LIA", 0xFF1F6FB2),
        away = team("广东", "GD", 0xFFD62828),
        status = MatchStatus.LIVE,
        homeScore = 78,
        awayScore = 74,
        dateLabel = "今天",
        startTime = "19:35",
        phase = "第3节 05:40",
        venue = "辽宁体育馆",
    ),
    Match(
        id = "3",
        sport = Sport.BASKETBALL,
        league = "NBA",
        home = team("凯尔特人", "BOS", 0xFF007A33),
        away = team("掘金", "DEN", 0xFF0E2240),
        status = MatchStatus.FINISHED,
        homeScore = 112,
        awayScore = 108,
        dateLabel = "今天",
        startTime = "08:00",
    ),
    Match(
        id = "4",
        sport = Sport.FOOTBALL,
        league = "英超",
        home = team("阿森纳", "ARS", 0xFFEF0107),
        away = team("切尔西", "CHE", 0xFF034694),
        status = MatchStatus.FINISHED,
        homeScore = 2,
        awayScore = 1,
        dateLabel = "今天",
        startTime = "03:00",
    ),
    Match(
        id = "5",
        sport = Sport.BASKETBALL,
        league = "NBA",
        home = team("雷霆", "OKC", 0xFF007AC1),
        away = team("独行侠", "DAL", 0xFF00538C),
        status = MatchStatus.UPCOMING,
        dateLabel = "明天",
        startTime = "09:00",
        venue = "Paycom 中心",
    ),
    Match(
        id = "6",
        sport = Sport.BASKETBALL,
        league = "NBA",
        home = team("雄鹿", "MIL", 0xFF00471B),
        away = team("火箭", "HOU", 0xFFCE1141),
        status = MatchStatus.UPCOMING,
        dateLabel = "明天",
        startTime = "09:30",
    ),
    Match(
        id = "7",
        sport = Sport.FOOTBALL,
        league = "英超",
        home = team("曼城", "MCI", 0xFF6CABDD),
        away = team("利物浦", "LIV", 0xFFC8102E),
        status = MatchStatus.UPCOMING,
        dateLabel = "明天",
        startTime = "01:30",
        venue = "伊蒂哈德球场",
    ),
    Match(
        id = "8",
        sport = Sport.BASKETBALL,
        league = "CBA",
        home = team("浙江", "ZHE", 0xFFE63946),
        away = team("北京", "BEI", 0xFF1D3557),
        status = MatchStatus.UPCOMING,
        dateLabel = "明天",
        startTime = "19:35",
    ),
    Match(
        id = "9",
        sport = Sport.FOOTBALL,
        league = "中超",
        home = team("上海海港", "SHP", 0xFFC8102E),
        away = team("山东泰山", "SDT", 0xFFFF7A00),
        status = MatchStatus.UPCOMING,
        dateLabel = "12-19 周六",
        startTime = "15:30",
        venue = "浦东足球场",
    ),
    Match(
        id = "10",
        sport = Sport.FOOTBALL,
        league = "西甲",
        home = team("皇家马德里", "RMA", 0xFFB08D3F),
        away = team("巴塞罗那", "BAR", 0xFFA50044),
        status = MatchStatus.UPCOMING,
        dateLabel = "12-19 周六",
        startTime = "23:00",
    ),
)