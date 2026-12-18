package com.poohu.app.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.poohu.app.data.model.Post
import com.poohu.app.data.model.PostAuthor
import com.poohu.app.data.model.PostCategory
import com.poohu.app.data.repository.FeedRepository
import com.poohu.app.data.repository.SettingsRepository
import com.poohu.app.ui.appContainer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.util.concurrent.ConcurrentHashMap

data class HomeUiState(
    val isLoading: Boolean = true,
    /** null 表示「推荐」（全部分类混合） */
    val selectedCategory: PostCategory? = null,
    val posts: List<Post> = emptyList(),
    val isRefreshing: Boolean = false,
    val errorMessage: String? = null,
    /** 来自设置页：列表卡片是否显示摘要 */
    val showExcerpt: Boolean = true,
)

class HomeViewModel(
    private val repository: FeedRepository,
    private val settingsRepository: SettingsRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(HomeUiState())
    val uiState: StateFlow<HomeUiState> = _uiState.asStateFlow()

    /** 切换分类时取消上一次未完成的加载，避免慢请求覆盖新分类的数据 */
    private var loadJob: Job? = null

    /** 已补取的作者信息（内存缓存，刷新/切分类后不重复请求） */
    private val authorCache = ConcurrentHashMap<Long, PostAuthor>()
    private val requestedAuthors = ConcurrentHashMap.newKeySet<Long>()
    private val authorSemaphore = Semaphore(2)

    init {
        loadPosts(showLoading = true)
        // 设置页改动「显示摘要」后，已存在的主页 ViewModel 也能立刻生效
        viewModelScope.launch {
            settingsRepository.settings.collect { settings ->
                _uiState.update { it.copy(showExcerpt = settings.showExcerpt) }
            }
        }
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
                val posts = enrichAuthors(repository.getPosts(_uiState.value.selectedCategory))
                _uiState.update { it.copy(posts = posts, isRefreshing = false, errorMessage = null) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(isRefreshing = false, errorMessage = errorMessageOf(e, "刷新失败，请稍后再试"))
                }
            }
        }
    }

    fun retry() {
        loadPosts(showLoading = true)
    }

    fun dismissError() {
        _uiState.update { it.copy(errorMessage = null) }
    }

    private fun loadPosts(showLoading: Boolean) {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            _uiState.update { it.copy(isLoading = showLoading, errorMessage = null) }
            try {
                val posts = enrichAuthors(repository.getPosts(_uiState.value.selectedCategory))
                _uiState.update { it.copy(isLoading = false, posts = posts) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(isLoading = false, errorMessage = errorMessageOf(e, "加载失败，请稍后再试"))
                }
            }
        }
    }

    /**
     * 首页列表 SSR 不带作者，只有卡片出现在屏幕上时（由界面回调）才按 tid 补取，
     * 限制并发并做内存缓存，避免首屏为上百条帖子发上百次请求。
     */
    fun requestAuthor(postId: Long) {
        if (postId <= 0 || authorCache.containsKey(postId)) return
        if (!requestedAuthors.add(postId)) return
        viewModelScope.launch {
            authorSemaphore.withPermit {
                try {
                    val author = repository.getPostAuthor(postId)
                    if (author == null) {
                        requestedAuthors.remove(postId)
                        return@withPermit
                    }
                    authorCache[postId] = author
                    _uiState.update { state ->
                        if (state.posts.none { it.id == postId }) {
                            state
                        } else {
                            state.copy(
                                posts = state.posts.map { post ->
                                    if (post.id == postId) {
                                        post.copy(author = author.name, avatar = author.avatar)
                                    } else {
                                        post
                                    }
                                },
                            )
                        }
                    }
                    // 稍微放慢一点，避免连续请求过快被虎扑限流
                    delay(80)
                } catch (e: CancellationException) {
                    requestedAuthors.remove(postId)
                    throw e
                } catch (e: Exception) {
                    requestedAuthors.remove(postId)
                }
            }
        }
    }

    private fun enrichAuthors(posts: List<Post>): List<Post> = posts.map { post ->
        val cached = authorCache[post.id]
        if (cached != null) post.copy(author = cached.name, avatar = cached.avatar) else post
    }

    private fun errorMessageOf(e: Exception, fallback: String): String =
        e.message?.takeIf { it.isNotBlank() } ?: fallback

    companion object {
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val container = appContainer()
                HomeViewModel(container.feedRepository, container.settingsRepository)
            }
        }
    }
}