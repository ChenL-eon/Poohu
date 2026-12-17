package com.poohu.app.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.poohu.app.data.model.Post
import com.poohu.app.data.model.PostCategory
import com.poohu.app.data.repository.FeedRepository
import com.poohu.app.ui.appContainer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class HomeUiState(
    val isLoading: Boolean = true,
    /** null 表示「推荐」（全部分类混合） */
    val selectedCategory: PostCategory? = null,
    val posts: List<Post> = emptyList(),
    val isRefreshing: Boolean = false,
    val errorMessage: String? = null,
)

class HomeViewModel(private val repository: FeedRepository) : ViewModel() {

    private val _uiState = MutableStateFlow(HomeUiState())
    val uiState: StateFlow<HomeUiState> = _uiState.asStateFlow()

    /** 切换分类时取消上一次未完成的加载，避免慢请求覆盖新分类的数据 */
    private var loadJob: Job? = null

    init {
        loadPosts(showLoading = true)
    }

    fun selectCategory(category: PostCategory?) {
        if (_uiState.value.selectedCategory == category) return
        _uiState.update { it.copy(selectedCategory = category) }
        loadPosts(showLoading = true)
    }

    fun refresh() {
        if (_uiState.value.isRefreshing) return
        _uiState.update { it.copy(isRefreshing = true) }
        viewModelScope.launch {
            try {
                val posts = repository.getPosts(_uiState.value.selectedCategory)
                _uiState.update { it.copy(posts = posts, isRefreshing = false, errorMessage = null) }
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

    private fun loadPosts(showLoading: Boolean) {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            _uiState.update { it.copy(isLoading = showLoading, errorMessage = null) }
            try {
                val posts = repository.getPosts(_uiState.value.selectedCategory)
                _uiState.update { it.copy(isLoading = false, posts = posts) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update { it.copy(isLoading = false, errorMessage = "加载失败，请稍后再试") }
            }
        }
    }

    companion object {
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                HomeViewModel(appContainer().feedRepository)
            }
        }
    }
}