package com.poohu.app.ui.matchdetail

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.poohu.app.data.hupu.HupuCommunityRepository
import com.poohu.app.data.model.MatchRatingDetail
import com.poohu.app.ui.appContainer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class MatchDetailUiState(
    val isLoading: Boolean = true,
    val detail: MatchRatingDetail? = null,
    val errorMessage: String? = null,
)

class MatchDetailViewModel(
    private val outBizType: String,
    private val outBizNo: String,
    private val repository: HupuCommunityRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(MatchDetailUiState())
    val uiState: StateFlow<MatchDetailUiState> = _uiState.asStateFlow()

    init {
        load()
    }

    fun retry() = load()

    fun dismissError() {
        _uiState.update { it.copy(errorMessage = null) }
    }

    private fun load() {
        _uiState.update { it.copy(isLoading = true, errorMessage = null) }
        viewModelScope.launch {
            try {
                val detail = repository.matchRatings(outBizType, outBizNo)
                _uiState.update { it.copy(isLoading = false, detail = detail) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(isLoading = false, errorMessage = e.message ?: "比赛评分加载失败")
                }
            }
        }
    }

    companion object {
        fun factory(outBizType: String, outBizNo: String): ViewModelProvider.Factory =
            viewModelFactory {
                initializer {
                    MatchDetailViewModel(
                        outBizType = outBizType,
                        outBizNo = outBizNo,
                        repository = appContainer().communityRepository,
                    )
                }
            }
    }
}