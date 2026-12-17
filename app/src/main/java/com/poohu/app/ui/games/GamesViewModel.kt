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
    val errorMessage: String? = null,
)

class GamesViewModel(private val repository: MatchRepository) : ViewModel() {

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
                        errorMessage = null,
                        sections = buildSections(matches, it.selectedSport),
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update { it.copy(isRefreshing = false, errorMessage = "刷新失败，请稍后再试") }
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
                        sections = buildSections(matches, it.selectedSport),
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update { it.copy(isLoading = false, errorMessage = "加载失败，请稍后再试") }
            }
        }
    }

    /**
     * 分组顺序：进行中 → 未开始（按日期分组，保持数据源里的先后）→ 已结束（最近的排前面）。
     */
    private fun buildSections(matches: List<Match>, sport: Sport?): List<MatchSection> {
        val filtered = if (sport == null) matches else matches.filter { it.sport == sport }
        val live = filtered.filter { it.status == MatchStatus.LIVE }
        val upcoming = filtered
            .filter { it.status == MatchStatus.UPCOMING }
            .groupBy { it.dateLabel }
        val finished = filtered
            .filter { it.status == MatchStatus.FINISHED }
            .sortedByDescending { it.startTime }

        return buildList {
            if (live.isNotEmpty()) add(MatchSection("进行中", live))
            upcoming.forEach { (dateLabel, list) ->
                add(MatchSection(dateLabel, list.sortedBy { it.startTime }))
            }
            if (finished.isNotEmpty()) add(MatchSection("已结束", finished))
        }
    }

    companion object {
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                GamesViewModel(appContainer().matchRepository)
            }
        }
    }
}