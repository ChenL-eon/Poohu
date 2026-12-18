package com.poohu.app.ui.games

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.poohu.app.data.model.HomeTab
import com.poohu.app.data.model.Match
import com.poohu.app.data.model.MatchStatus
import com.poohu.app.data.model.Sport
import com.poohu.app.data.repository.MatchRepository
import com.poohu.app.ui.appContainer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException

/** 比赛列表中一个分组，例如「进行中」「明天」「已结束」。 */
data class MatchSection(
    val title: String,
    val matches: List<Match>,
)

/** 从首页「更多比赛」跳转比赛页时带入的筛选条件。 */
data class GamesFilter(
    val sport: Sport?,
    val competition: String?,
)

data class GamesUiState(
    val isLoading: Boolean = true,
    /** null 表示「全部」 */
    val selectedSport: Sport? = null,
    /** 当前运动项目下可选的赛事（如篮球 → NBA、CBA） */
    val competitions: List<String> = emptyList(),
    /** null 表示该运动项目下「全部赛事」 */
    val selectedCompetition: String? = null,
    val sections: List<MatchSection> = emptyList(),
    val isRefreshing: Boolean = false,
    /** 真实赛程不可用、当前展示的是 FakeMatchRepository 演示数据 */
    val isDemoData: Boolean = false,
    val errorMessage: String? = null,
    /** 每次由外部筛选跳入时递增，用于让列表重新定位到今天 */
    val anchorRequestId: Int = 0,
)

class GamesViewModel(
    private val repository: MatchRepository,
    private val fallbackRepository: MatchRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(GamesUiState())
    val uiState: StateFlow<GamesUiState> = _uiState.asStateFlow()

    /** 原始比赛列表，切换筛选条件时不需要重新请求 */
    private var allMatches: List<Match> = emptyList()

    init {
        load()
    }

    fun selectSport(sport: Sport?) {
        if (_uiState.value.selectedSport == sport) return
        _uiState.update { state ->
            val competitions = competitionsOf(allMatches, sport)
            state.copy(
                selectedSport = sport,
                competitions = competitions,
                selectedCompetition = null,
                sections = buildSections(
                    allMatches,
                    sport,
                    null,
                ),
            )
        }
    }

    fun selectCompetition(competition: String?) {
        if (_uiState.value.selectedCompetition == competition) return
        _uiState.update { state ->
            state.copy(
                selectedCompetition = competition,
                sections = buildSections(
                    allMatches,
                    state.selectedSport,
                    competition,
                ),
            )
        }
    }

    /** 应用首页带入的运动项目 / 赛事筛选，数据未加载完成时会在加载完成后自动生效。 */
    fun applyFilter(filter: GamesFilter) {
        _uiState.update { state ->
            val targetCompetition = filter.competition?.takeIf { it.isNotBlank() }
            val competitions = competitionsOf(allMatches, filter.sport)
                .ifEmpty { state.competitions.takeIf { state.selectedSport == filter.sport }.orEmpty() }
            state.copy(
                selectedSport = filter.sport,
                competitions = competitions,
                selectedCompetition = targetCompetition,
                sections = if (allMatches.isEmpty()) {
                    state.sections
                } else {
                    buildSections(allMatches, filter.sport, targetCompetition)
                },
                anchorRequestId = state.anchorRequestId + 1,
            )
        }
    }

    fun refresh() {
        if (_uiState.value.isLoading || _uiState.value.isRefreshing) return
        _uiState.update { it.copy(isRefreshing = true) }
        viewModelScope.launch {
            try {
                val matches = fetchMatches()
                allMatches = matches
                _uiState.update { state ->
                    val competitions = competitionsOf(matches, state.selectedSport)
                    val competition = state.selectedCompetition?.takeIf { it in competitions }
                    state.copy(
                        isRefreshing = false,
                        isDemoData = false,
                        errorMessage = null,
                        competitions = competitions,
                        selectedCompetition = competition,
                        sections = buildSections(matches, state.selectedSport, competition),
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isRefreshing = false,
                        errorMessage = if (it.isDemoData) {
                            "真实赛程仍不可用，请检查网络后重试"
                        } else {
                            "刷新失败，已保留当前赛程"
                        },
                    )
                }
            }
        }
    }

    private suspend fun fetchMatches(): List<Match> {
        val matches = withTimeoutOrNull(MATCH_TIMEOUT_MS) { repository.getMatches() }
        return matches ?: throw IOException("赛程加载超时，请检查网络后重试")
    }

    fun dismissError() {
        _uiState.update { it.copy(errorMessage = null) }
    }

    private fun load() {
        viewModelScope.launch {
            try {
                val matches = fetchMatches()
                allMatches = matches
                _uiState.update { state ->
                    val competitions = competitionsOf(matches, state.selectedSport)
                    val competition = state.selectedCompetition?.takeIf { it in competitions }
                    state.copy(
                        isLoading = false,
                        isDemoData = false,
                        competitions = competitions,
                        selectedCompetition = competition,
                        sections = buildSections(matches, state.selectedSport, competition),
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // 真实赛程不可用（网络/接口变动）时退回演示数据，至少保证页面有内容可看
                val demo = runCatching { fallbackRepository.getMatches() }.getOrElse { emptyList() }
                allMatches = demo
                _uiState.update { state ->
                    val competitions = competitionsOf(demo, state.selectedSport)
                    val competition = state.selectedCompetition?.takeIf { it in competitions }
                    state.copy(
                        isLoading = false,
                        isDemoData = true,
                        errorMessage = "真实赛程加载失败，已显示演示数据",
                        competitions = competitions,
                        selectedCompetition = competition,
                        sections = buildSections(demo, state.selectedSport, competition),
                    )
                }
            }
        }
    }

    /** 某个运动项目下实际出现的赛事归类，常见赛事按固定顺序排在前面，其余按名称排序。 */
    private fun competitionsOf(matches: List<Match>, sport: Sport?): List<String> {
        if (sport == null) return emptyList()
        val present = matches.asSequence()
            .filter { it.sport == sport }
            .map { it.competition.ifBlank { "其他" } }
            .distinct()
            .toList()
        val preferred = COMPETITION_ORDER.filter { it in present }
        val others = present.filter { it !in COMPETITION_ORDER }.sorted()
        return preferred + others
    }

    /**
     * 按日期从早到晚排列：往期比赛在上方，今天居中，未来赛程在下方；
     * 同一天内进行中优先，其次按开赛时间排序。页面首次加载会直接定位到「今天」。
     */
    private fun buildSections(
        matches: List<Match>,
        sport: Sport?,
        competition: String?,
    ): List<MatchSection> {
        val filtered = matches.asSequence()
            .filter { sport == null || it.sport == sport }
            .filter { competition == null || it.competition.ifBlank { "其他" } == competition }
            .toList()
        val dateGroups = filtered
            .groupBy { it.dateLabel.ifBlank { "日期待定" } }
            .entries
            .sortedBy { entry ->
                entry.value.minOfOrNull { it.startTimeMillis } ?: Long.MAX_VALUE
            }
        return dateGroups.map { (dateLabel, list) ->
            val allFinished = list.all { it.status == MatchStatus.FINISHED }
            val title = if (allFinished && dateLabel != "今天" && dateLabel != "日期待定") {
                "$dateLabel · 已结束"
            } else {
                dateLabel
            }
            MatchSection(
                title = title,
                matches = list.sortedWith(
                    compareBy<Match>({ statusOrder(it.status) }, { it.startTimeMillis }),
                ),
            )
        }
    }

    private fun statusOrder(status: MatchStatus): Int = when (status) {
        MatchStatus.LIVE -> 0
        MatchStatus.UPCOMING -> 1
        MatchStatus.FINISHED -> 2
    }

    companion object {
        private const val MATCH_TIMEOUT_MS = 14_000L

        private val COMPETITION_ORDER = listOf(
            "NBA", "CBA", "WNBA", "英超", "世界杯", "中超", "西甲", "意甲", "德甲", "法甲", "欧冠",
        )

        /** 首页各分区对应的比赛页筛选：NBA / CBA 精确到联赛，足球看全部足球赛事。 */
        fun forHomeTab(tab: HomeTab): GamesFilter? = when (tab) {
            HomeTab.NBA -> GamesFilter(Sport.BASKETBALL, "NBA")
            HomeTab.CBA -> GamesFilter(Sport.BASKETBALL, "CBA")
            HomeTab.FOOTBALL -> GamesFilter(Sport.FOOTBALL, null)
            else -> null
        }

        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val container = appContainer()
                GamesViewModel(container.matchRepository, container.fallbackMatchRepository)
            }
        }
    }
}