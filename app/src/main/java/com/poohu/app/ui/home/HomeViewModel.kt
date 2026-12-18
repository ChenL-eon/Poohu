package com.poohu.app.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.poohu.app.data.model.HomeTab
import com.poohu.app.data.model.Match
import com.poohu.app.data.model.Post
import com.poohu.app.data.model.PostAuthor
import com.poohu.app.data.model.Sport
import com.poohu.app.data.repository.FeedRepository
import com.poohu.app.data.repository.MatchRepository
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
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap

data class HomeUiState(
    val isLoading: Boolean = true,
    val selectedTab: HomeTab = HomeTab.RECOMMEND,
    /** 全部标签顺序（含隐藏项） */
    val tabOrder: List<HomeTab> = HomeTab.defaultOrder,
    val hiddenTabs: Set<HomeTab> = emptySet(),
    val posts: List<Post> = emptyList(),
    /** 体育标签对应的全部赛程（含往期、今日与未来，由界面按日期切换展示） */
    val matches: List<Match> = emptyList(),
    val matchesError: String? = null,
    val isLoadingMatches: Boolean = false,
    val isRefreshing: Boolean = false,
    val errorMessage: String? = null,
    /** 是否还能往后加载更多（目前只有「推荐」支持） */
    val canLoadMore: Boolean = false,
    val isLoadingMore: Boolean = false,
    /** 来自设置页：列表卡片是否显示摘要 */
    val showExcerpt: Boolean = true,
) {
    val visibleTabs: List<HomeTab>
        get() = tabOrder.filterNot { it in hiddenTabs }.ifEmpty { tabOrder.take(1) }
}

class HomeViewModel(
    private val repository: FeedRepository,
    private val matchRepository: MatchRepository,
    private val settingsRepository: SettingsRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(HomeUiState())
    val uiState: StateFlow<HomeUiState> = _uiState.asStateFlow()

    /** 当前进行中的加载/刷新任务；切换标签或重新刷新时取消旧任务，避免旧结果覆盖新状态 */
    private var loadJob: Job? = null
    private var loadMoreJob: Job? = null

    /** 已补取的作者信息（内存缓存，刷新/切分类后不重复请求） */
    private val authorCache = ConcurrentHashMap<Long, PostAuthor>()
    private val requestedAuthors = ConcurrentHashMap.newKeySet<Long>()
    private val authorSemaphore = Semaphore(2)

    init {
        loadTab(HomeTab.RECOMMEND, showLoading = true)
        // 设置页改动「显示摘要」、首页标签顺序/显隐后，已存在的主页 ViewModel 也能立刻生效
        viewModelScope.launch {
            settingsRepository.settings.collect { settings ->
                val order = settings.homeTabOrder
                    .distinct()
                    .ifEmpty { HomeTab.defaultOrder }
                    .let { saved -> saved + HomeTab.defaultOrder.filterNot { it in saved } }
                val hidden = settings.hiddenHomeTabs
                    .intersect(order.toSet())
                    .let { if (it.size >= order.size) it - order.first() else it }
                val visible = order.filterNot { it in hidden }.ifEmpty { order.take(1) }
                val current = _uiState.value.selectedTab
                val next = if (current in visible) current else visible.first()
                _uiState.update {
                    it.copy(
                        showExcerpt = settings.showExcerpt,
                        tabOrder = order,
                        hiddenTabs = hidden,
                        selectedTab = if (next == current) current else it.selectedTab,
                    )
                }
                if (next != current) loadTab(next, showLoading = true)
            }
        }
    }

    fun selectTab(tab: HomeTab) {
        if (tab == _uiState.value.selectedTab) return
        loadTab(tab, showLoading = true)
    }

    fun moveTab(tab: HomeTab, offset: Int) {
        val state = _uiState.value
        val order = state.tabOrder.toMutableList()
        val from = order.indexOf(tab)
        val to = from + offset
        if (from < 0 || to !in order.indices) return
        val moved = order.removeAt(from)
        order.add(to, moved)
        val newOrder = order.toList()
        _uiState.update { it.copy(tabOrder = newOrder) }
        persistTabConfig(newOrder, state.hiddenTabs)
    }

    fun setTabVisible(tab: HomeTab, visible: Boolean) {
        val state = _uiState.value
        val hidden = if (visible) state.hiddenTabs - tab else state.hiddenTabs + tab
        val visibleTabs = state.tabOrder.filterNot { it in hidden }
        if (visibleTabs.isEmpty()) return
        val nextSelected = if (state.selectedTab in visibleTabs) state.selectedTab else visibleTabs.first()
        _uiState.update { it.copy(hiddenTabs = hidden) }
        persistTabConfig(state.tabOrder, hidden)
        if (nextSelected != state.selectedTab) loadTab(nextSelected, showLoading = true)
    }

    fun resetTabs() {
        val order = HomeTab.defaultOrder
        val hidden = emptySet<HomeTab>()
        val current = _uiState.value.selectedTab
        val next = if (current in order) current else order.first()
        _uiState.update { it.copy(tabOrder = order, hiddenTabs = hidden) }
        persistTabConfig(order, hidden)
        if (next != current) loadTab(next, showLoading = true)
    }

    private fun persistTabConfig(order: List<HomeTab>, hidden: Set<HomeTab>) {
        viewModelScope.launch {
            runCatching { settingsRepository.setHomeTabConfig(order, hidden) }
        }
    }

    fun refresh() {
        if (_uiState.value.isRefreshing) return
        val tab = _uiState.value.selectedTab
        loadJob?.cancel()
        loadMoreJob?.cancel()
        val showFullLoading = _uiState.value.posts.isEmpty() && _uiState.value.matches.isEmpty()
        _uiState.update {
            it.copy(
                isLoading = showFullLoading,
                isRefreshing = true,
                isLoadingMore = false,
                isLoadingMatches = tab.hasMatchSection && it.matches.isEmpty(),
                errorMessage = null,
                matchesError = null,
            )
        }
        loadJob = viewModelScope.launch {
            try {
                val postsJob = launch {
                    val postsResult = timedCall(FEED_TIMEOUT_MS, FEED_TIMEOUT_MESSAGE) {
                        repository.getPosts(tab)
                    }
                    if (_uiState.value.selectedTab != tab) return@launch
                    val newPosts = postsResult.getOrNull()?.let(::enrichAuthors)
                    val newsError = postsResult.exceptionOrNull()
                        ?.let { errorMessageOf(it, "刷新失败，请稍后再试") }
                    _uiState.update { state ->
                        state.copy(
                            isLoading = false,
                            isRefreshing = false,
                            posts = newPosts ?: state.posts,
                            canLoadMore = newPosts != null && tab == HomeTab.RECOMMEND && newPosts.isNotEmpty(),
                            errorMessage = newsError,
                        )
                    }
                }
                val matchJob = if (tab.hasMatchSection) {
                    launch {
                        val matchResult = timedCall(MATCH_TIMEOUT_MS, MATCH_TIMEOUT_MESSAGE) {
                            matchRepository.getMatches()
                        }
                        if (_uiState.value.selectedTab != tab) return@launch
                        val newMatches = matchResult.getOrNull()?.let { filterMatches(it, tab) }
                        val matchesError = matchResult.exceptionOrNull()
                            ?.let { errorMessageOf(it, "赛程刷新失败") }
                        _uiState.update { state ->
                            state.copy(
                                matches = newMatches ?: state.matches,
                                matchesError = matchesError,
                                isLoadingMatches = false,
                            )
                        }
                    }
                } else {
                    null
                }
                postsJob.join()
                matchJob?.join()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update { state ->
                    if (state.selectedTab != tab) {
                        state
                    } else {
                        state.copy(
                            isLoading = false,
                            isRefreshing = false,
                            isLoadingMatches = false,
                            errorMessage = errorMessageOf(e, "刷新失败，请稍后再试"),
                        )
                    }
                }
            }
        }
    }

    /** 滚到底部时追加下一批（推荐标签按窗口往后走）。 */
    fun loadMore() {
        val state = _uiState.value
        if (state.isLoading || state.isRefreshing || state.isLoadingMore || !state.canLoadMore) return
        val tab = state.selectedTab
        _uiState.update { it.copy(isLoadingMore = true) }
        loadMoreJob = viewModelScope.launch {
            try {
                val more = enrichAuthors(
                    timedCall(FEED_TIMEOUT_MS, FEED_TIMEOUT_MESSAGE) {
                        repository.getMorePosts(tab)
                    }.getOrThrow(),
                )
                _uiState.update { current ->
                    if (current.selectedTab != tab) {
                        current.copy(isLoadingMore = false)
                    } else {
                        val known = current.posts.mapTo(HashSet()) { it.id }
                        val appended = more.filter { known.add(it.id) }
                        current.copy(
                            posts = current.posts + appended,
                            isLoadingMore = false,
                            canLoadMore = appended.isNotEmpty(),
                        )
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update { current ->
                    if (current.selectedTab != tab) {
                        current
                    } else {
                        current.copy(isLoadingMore = false, canLoadMore = false)
                    }
                }
            }
        }
    }

    fun retry() {
        loadTab(_uiState.value.selectedTab, showLoading = true)
    }

    fun dismissError() {
        _uiState.update { it.copy(errorMessage = null) }
    }

    private fun loadTab(tab: HomeTab, showLoading: Boolean) {
        loadJob?.cancel()
        loadMoreJob?.cancel()
        loadJob = viewModelScope.launch {
            _uiState.update { state ->
                state.copy(
                    isLoading = showLoading,
                    isRefreshing = false,
                    isLoadingMore = false,
                    isLoadingMatches = tab.hasMatchSection && (state.selectedTab != tab || state.matches.isEmpty()),
                    selectedTab = tab,
                    errorMessage = null,
                    matchesError = null,
                    posts = if (showLoading) emptyList() else state.posts,
                    matches = if (state.selectedTab == tab) state.matches else emptyList(),
                )
            }
            try {
                val postsJob = launch {
                    val postsResult = timedCall(FEED_TIMEOUT_MS, FEED_TIMEOUT_MESSAGE) {
                        repository.getPosts(tab)
                    }
                    if (_uiState.value.selectedTab != tab) return@launch
                    val posts = postsResult.getOrNull()?.let(::enrichAuthors).orEmpty()
                    val newsError = postsResult.exceptionOrNull()
                        ?.let { errorMessageOf(it, "加载失败，请稍后再试") }
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            posts = posts,
                            canLoadMore = tab == HomeTab.RECOMMEND && posts.isNotEmpty(),
                            errorMessage = newsError,
                        )
                    }
                }
                val matchJob = if (tab.hasMatchSection) {
                    launch {
                        val matchResult = timedCall(MATCH_TIMEOUT_MS, MATCH_TIMEOUT_MESSAGE) {
                            matchRepository.getMatches()
                        }
                        if (_uiState.value.selectedTab != tab) return@launch
                        val matches = matchResult.getOrNull()?.let { filterMatches(it, tab) }.orEmpty()
                        val matchesError = matchResult.exceptionOrNull()
                            ?.let { errorMessageOf(it, "赛程加载失败") }
                        _uiState.update {
                            it.copy(
                                matches = matches,
                                matchesError = matchesError,
                                isLoadingMatches = false,
                            )
                        }
                    }
                } else {
                    null
                }
                postsJob.join()
                matchJob?.join()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update { state ->
                    if (state.selectedTab != tab) {
                        state
                    } else {
                        state.copy(
                            isLoading = false,
                            isLoadingMatches = false,
                            errorMessage = errorMessageOf(e, "加载失败，请稍后再试"),
                        )
                    }
                }
            }
        }
    }

    /** 给单次网络请求加总时限，避免一直转圈；超时按失败处理并提示用户。 */
    private suspend fun <T> timedCall(
        timeoutMs: Long,
        timeoutMessage: String,
        block: suspend () -> T,
    ): Result<T> = try {
        val value = withTimeoutOrNull(timeoutMs) { block() }
            ?: throw IOException(timeoutMessage)
        Result.success(value)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Result.failure(e)
    }

    /** 体育标签对应的全部赛程：接口本身覆盖前后约一个月，这里只按标签过滤并按开赛时间排序。 */
    private fun filterMatches(all: List<Match>, tab: HomeTab): List<Match> {
        val filtered = when (tab) {
            HomeTab.NBA -> all.filter { it.competition.equals("NBA", ignoreCase = true) }
            HomeTab.CBA -> all.filter { it.competition.equals("CBA", ignoreCase = true) }
            HomeTab.FOOTBALL -> all.filter { it.sport == Sport.FOOTBALL }
            else -> return emptyList()
        }
        return filtered.sortedBy { it.startTimeMillis }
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

    private fun errorMessageOf(e: Throwable, fallback: String): String =
        e.message?.takeIf { it.isNotBlank() } ?: fallback

    companion object {
        private const val FEED_TIMEOUT_MS = 12_000L
        private const val MATCH_TIMEOUT_MS = 12_000L
        private const val FEED_TIMEOUT_MESSAGE = "加载超时，请检查网络后重试"
        private const val MATCH_TIMEOUT_MESSAGE = "赛程加载超时，请检查网络后重试"

        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val container = appContainer()
                HomeViewModel(
                    repository = container.feedRepository,
                    matchRepository = container.matchRepository,
                    settingsRepository = container.settingsRepository,
                )
            }
        }
    }
}