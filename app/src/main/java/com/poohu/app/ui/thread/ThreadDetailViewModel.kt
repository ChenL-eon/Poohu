package com.poohu.app.ui.thread

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.poohu.app.data.hupu.HupuApiException
import com.poohu.app.data.hupu.HupuThreadRepository
import com.poohu.app.data.model.HupuThreadDetail
import com.poohu.app.data.model.HupuThreadReply
import com.poohu.app.ui.appContainer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ThreadDetailUiState(
    val isLoading: Boolean = true,
    val isRefreshing: Boolean = false,
    val isLoadingMore: Boolean = false,
    val detail: HupuThreadDetail? = null,
    val replies: List<HupuThreadReply> = emptyList(),
    val loadedPages: Int = 0,
    val totalPages: Int = 1,
    val hasMore: Boolean = false,
    val errorMessage: String? = null,
)

class ThreadDetailViewModel(
    private val tid: String,
    private val repository: HupuThreadRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(ThreadDetailUiState())
    val uiState: StateFlow<ThreadDetailUiState> = _uiState.asStateFlow()

    private var loading = false

    init {
        load(page = 1, refresh = false)
    }

    fun refresh() {
        if (_uiState.value.isRefreshing) return
        load(page = 1, refresh = true)
    }

    fun retry() {
        load(page = 1, refresh = _uiState.value.detail != null)
    }

    fun loadNext() {
        val state = _uiState.value
        if (loading || state.isLoadingMore || !state.hasMore) return
        load(page = state.loadedPages + 1, append = true)
    }

    fun dismissError() {
        _uiState.update { it.copy(errorMessage = null) }
    }

    private fun load(page: Int, refresh: Boolean = false, append: Boolean = false) {
        if (loading) return
        loading = true
        _uiState.update { state ->
            state.copy(
                isLoading = !refresh && !append && state.detail == null,
                isRefreshing = refresh,
                isLoadingMore = append,
                errorMessage = null,
            )
        }
        viewModelScope.launch {
            try {
                val detail = repository.threadDetail(tid, page)
                _uiState.update { state ->
                    if (!append) {
                        state.copy(
                            isLoading = false,
                            isRefreshing = false,
                            isLoadingMore = false,
                            detail = detail,
                            replies = detail.replies,
                            loadedPages = page,
                            totalPages = detail.totalPages,
                            hasMore = page < detail.totalPages,
                            errorMessage = null,
                        )
                    } else {
                        val existing = state.replies.mapTo(HashSet()) { it.pid }
                        val merged = state.replies + detail.replies.filter { it.pid !in existing }
                        val currentDetail = state.detail
                        state.copy(
                            isLoading = false,
                            isRefreshing = false,
                            isLoadingMore = false,
                            detail = currentDetail?.copy(
                                replyCount = maxOf(currentDetail.replyCount, detail.replyCount),
                                totalPages = detail.totalPages,
                            ),
                            replies = merged,
                            loadedPages = page,
                            totalPages = detail.totalPages,
                            hasMore = page < detail.totalPages,
                            errorMessage = null,
                        )
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val message = when (e) {
                    is HupuApiException -> e.message ?: "加载失败，请稍后重试"
                    else -> e.message?.takeIf { it.isNotBlank() } ?: "加载失败，请稍后重试"
                }
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        isRefreshing = false,
                        isLoadingMore = false,
                        errorMessage = message,
                    )
                }
            } finally {
                loading = false
            }
        }
    }

    companion object {
        fun factory(tid: String): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                ThreadDetailViewModel(
                    tid = tid,
                    repository = appContainer().threadRepository,
                )
            }
        }
    }
}