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

/** 比赛列表里的一个分组，例如「进行中」「明天」「已结束」。 */
data class MatchSection(
    val title: String,
    val matches: List<Match>,
)

data class GamesUiState(
    val isLoading: Boolean = true,
    /** null 表示「全部」 */
    val selectedSport: Sport? = null,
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

    /** 原始比赛列表，切换运动项目筛选时不需要重新请求 */
    private var allMatches: List<Match> = emptyList()

    init {
        load()
    }

    fun selectSport(sport: Sport?) {
        if (_uiState.value.selectedSport == sport) return
        _uiState.update {
            it.copy(
                selectedSport = sport,
                sections = buildSections(allMatches, sport),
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
                _uiState.update {
                    it.copy(
                        isRefreshing = false,
                        isDemoData = false,
                        errorMessage = null,
                        sections = buildSections(matches, it.selectedSport),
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
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        isDemoData = false,
                        sections = buildSections(matches, it.selectedSport),
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // 真实赛程不可用（网络/接口变动）时退回演示数据，至少保证页面有内容可看
                val demo = runCatching { fallbackRepository.getMatches() }.getOrElse { emptyList() }
                allMatches = demo
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        isDemoData = true,
                        errorMessage = "真实赛程加载失败，已显示演示数据",
                        sections = buildSections(demo, it.selectedSport),
                    )
                }
            }
        }
    }

    /**
     * 分组顺序：进行中 → 未开始（按日期分组，组内按开赛时间）→ 已结束（最近的排前面）。
     */
    private fun buildSections(matches: List<Match>, sport: Sport?): List<MatchSection> {
        val filtered = if (sport == null) matches else matches.filter { it.sport == sport }
        val live = filtered.filter { it.status == MatchStatus.LIVE }.sortedBy { it.startTimeMillis }
        val upcoming = filtered
            .filter { it.status == MatchStatus.UPCOMING }
            .groupBy { it.dateLabel }
        val finished = filtered
            .filter { it.status == MatchStatus.FINISHED }
            .sortedByDescending { if (it.startTimeMillis > 0L) it.startTimeMillis else Long.MIN_VALUE }

        return buildList {
            if (live.isNotEmpty()) add(MatchSection("进行中", live))
            upcoming.forEach { (dateLabel, list) ->
                add(MatchSection(dateLabel, list.sortedBy { it.startTimeMillis }))
            }
            if (finished.isNotEmpty()) add(MatchSection("已结束", finished))
        }
    }

    companion object {
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val container = appContainer()
                GamesViewModel(container.matchRepository, container.fallbackMatchRepository)
            }
        }
    }
}