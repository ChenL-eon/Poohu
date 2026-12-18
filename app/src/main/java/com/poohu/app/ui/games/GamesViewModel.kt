package com.poohu.app.ui.games

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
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

/** 比赛列表中一个分组，例如「进行中」「明天」「已结束」。 */
data class MatchSection(
    val title: String,
    val matches: List<Match>,
)

/** 时间范围筛选：全部 / 未结束（进行中 + 未来）/ 往期（已结束）。 */
enum class MatchTimeFilter(val label: String) {
    ALL("全部"),
    ACTIVE("未结束"),
    FINISHED("往期"),
}

data class GamesUiState(
    val isLoading: Boolean = true,
    /** null 表示「全部」 */
    val selectedSport: Sport? = null,
    /** 当前运动项目下可选的赛事（如篮球 → NBA、CBA） */
    val competitions: List<String> = emptyList(),
    /** null 表示该运动项目下「全部赛事」 */
    val selectedCompetition: String? = null,
    val selectedTimeFilter: MatchTimeFilter = MatchTimeFilter.ALL,
    val sections: List<MatchSection> = emptyList(),
    val isRefreshing: Boolean = false,
    /** 真实赛程不可用、当前展示的是 FakeMatchRepository 演示数据 */
    val isDemoData: Boolean = false,
    val errorMessage: String? = null,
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
                    state.selectedTimeFilter,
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
                    state.selectedTimeFilter,
                ),
            )
        }
    }

    fun selectTimeFilter(filter: MatchTimeFilter) {
        if (_uiState.value.selectedTimeFilter == filter) return
        _uiState.update { state ->
            state.copy(
                selectedTimeFilter = filter,
                sections = buildSections(
                    allMatches,
                    state.selectedSport,
                    state.selectedCompetition,
                    filter,
                ),
            )
        }
    }

    fun refresh() {
        if (_uiState.value.isRefreshing) return
        _uiState.update { it.copy(isRefreshing = true) }
        viewModelScope.launch {
            try {
                val matches = repository.getMatches()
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
                        sections = buildSections(matches, state.selectedSport, competition, state.selectedTimeFilter),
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

    fun dismissError() {
        _uiState.update { it.copy(errorMessage = null) }
    }

    private fun load() {
        viewModelScope.launch {
            try {
                val matches = repository.getMatches()
                allMatches = matches
                _uiState.update { state ->
                    val competitions = competitionsOf(matches, state.selectedSport)
                    val competition = state.selectedCompetition?.takeIf { it in competitions }
                    state.copy(
                        isLoading = false,
                        isDemoData = false,
                        competitions = competitions,
                        selectedCompetition = competition,
                        sections = buildSections(matches, state.selectedSport, competition, state.selectedTimeFilter),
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
                        sections = buildSections(demo, state.selectedSport, competition, state.selectedTimeFilter),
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
     * 分组顺序：进行中 → 未开始（按日期分组，组内按开赛时间）→ 已结束（最近的排前面）。
     */
    private fun buildSections(
        matches: List<Match>,
        sport: Sport?,
        competition: String?,
        timeFilter: MatchTimeFilter,
    ): List<MatchSection> {
        val filtered = matches.asSequence()
            .filter { sport == null || it.sport == sport }
            .filter { competition == null || it.competition.ifBlank { "其他" } == competition }
            .filter {
                when (timeFilter) {
                    MatchTimeFilter.ALL -> true
                    MatchTimeFilter.ACTIVE -> it.status != MatchStatus.FINISHED
                    MatchTimeFilter.FINISHED -> it.status == MatchStatus.FINISHED
                }
            }
            .toList()
        val live = filtered.filter { it.status == MatchStatus.LIVE }.sortedBy { it.startTimeMillis }
        val upcomingGroups = filtered
            .filter { it.status == MatchStatus.UPCOMING }
            .groupBy { it.dateLabel }
            .entries
            .sortedBy { entry ->
                entry.value.minOfOrNull { it.startTimeMillis } ?: Long.MAX_VALUE
            }
        val finishedGroups = filtered
            .filter { it.status == MatchStatus.FINISHED }
            .groupBy { it.dateLabel.ifBlank { "已结束" } }
            .entries
            .sortedByDescending { entry ->
                entry.value.maxOfOrNull { it.startTimeMillis } ?: Long.MIN_VALUE
            }

        return buildList {
            if (live.isNotEmpty()) add(MatchSection("进行中", live))
            upcomingGroups.forEach { (dateLabel, list) ->
                add(MatchSection(dateLabel, list.sortedBy { it.startTimeMillis }))
            }
            finishedGroups.forEach { (dateLabel, list) ->
                add(
                    MatchSection(
                        title = "${dateLabel} · 已结束",
                        matches = list.sortedByDescending { it.startTimeMillis },
                    ),
                )
            }
        }
    }

    companion object {
        private val COMPETITION_ORDER = listOf(
            "NBA", "CBA", "WNBA", "英超", "世界杯", "中超", "西甲", "意甲", "德甲", "法甲", "欧冠",
        )

        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val container = appContainer()
                GamesViewModel(container.matchRepository, container.fallbackMatchRepository)
            }
        }
    }
}