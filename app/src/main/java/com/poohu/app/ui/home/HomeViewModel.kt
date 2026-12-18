package com.poohu.app.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.poohu.app.data.model.HomeTab
import com.poohu.app.data.model.Match
import com.poohu.app.data.model.MatchStatus
import com.poohu.app.data.model.Post
import com.poohu.app.data.model.PostAuthor
import com.poohu.app.data.model.Sport
import com.poohu.app.data.repository.FeedRepository
import com.poohu.app.data.repository.MatchRepository
import com.poohu.app.data.repository.SettingsRepository
import com.poohu.app.ui.appContainer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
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
    val selectedTab: HomeTab = HomeTab.RECOMMEND,
    /** 全部标签顺序（含隐藏项） */
    val tabOrder: List<HomeTab> = HomeTab.defaultOrder,
    val hiddenTabs: Set<HomeTab> = emptySet(),
    val posts: List<Post> = emptyList(),
    /** 体育标签顶部的对应赛程 */
    val matches: List<Match> = emptyList(),
    val matchesError: String? = null,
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

    /** 切换标签时取消上一次未完成的加载，避免慢请求覆盖新标签的数据 */
    private var loadJob: Job? = null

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
                        selectedTab = next,
                    )
                }
                if (next != current) loadTab(next, showLoading = true)
            }
        }
    }

    fun selectTab(tab: HomeTab) {
        if (tab == _uiState.value.selectedTab) return
        _uiState.update { it.copy(selectedTab = tab) }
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
        _uiState.update { it.copy(hiddenTabs = hidden, selectedTab = nextSelected) }
        persistTabConfig(state.tabOrder, hidden)
        if (nextSelected != state.selectedTab) loadTab(nextSelected, showLoading = true)
    }

    fun resetTabs() {
        val order = HomeTab.defaultOrder
        val hidden = emptySet<HomeTab>()
        val current = _uiState.value.selectedTab
        val next = if (current in order) current else order.first()
        _uiState.update { it.copy(tabOrder = order, hiddenTabs = hidden, selectedTab = next) }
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
        _uiState.update { it.copy(isRefreshing = true, errorMessage = null, matchesError = null) }
        viewModelScope.launch {
            val matchDeferred = if (tab.hasMatchSection) {
                async { runCatching { matchRepository.getMatches() } }
            } else {
                null
            }
            val postsResult = runCatching { repository.getPosts(tab) }
            val matchResult = matchDeferred?.await()
            if (_uiState.value.selectedTab != tab) {
                _uiState.update { it.copy(isRefreshing = false) }
                return@launch
            }
            val newPosts = postsResult.getOrNull()?.let(::enrichAuthors)
            val newMatches = matchResult?.getOrNull()?.let { pickMatches(it, tab) }
            val newsError = postsResult.exceptionOrNull()?.let { errorMessageOf(it, "刷新失败，请稍后再试") }
            val matchesError = matchResult?.exceptionOrNull()?.let { errorMessageOf(it, "赛程刷新失败") }
            _uiState.update { state ->
                state.copy(
                    isRefreshing = false,
                    posts = newPosts ?: state.posts,
                    canLoadMore = newPosts != null && tab == HomeTab.RECOMMEND && newPosts.isNotEmpty(),
                    matches = newMatches ?: state.matches,
                    errorMessage = newsError,
                    matchesError = matchesError,
                )
            }
        }
    }

    /** 滚到底部时追加下一批（推荐标签按窗口往后走）。 */
    fun loadMore() {
        val state = _uiState.value
        if (state.isLoading || state.isRefreshing || state.isLoadingMore || !state.canLoadMore) return
        val tab = state.selectedTab
        _uiState.update { it.copy(isLoadingMore = true) }
        viewModelScope.launch {
            try {
                val more = enrichAuthors(repository.getMorePosts(tab))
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
                _uiState.update { it.copy(isLoadingMore = false, canLoadMore = false) }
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
        loadJob = viewModelScope.launch {
            _uiState.update { state ->
                state.copy(
                    isLoading = showLoading,
                    selectedTab = tab,
                    errorMessage = null,
                    matchesError = null,
                    posts = if (showLoading) emptyList() else state.posts,
                    matches = if (state.selectedTab == tab) state.matches else emptyList(),
                )
            }
            try {
                val matchDeferred = if (tab.hasMatchSection) {
                    async { runCatching { matchRepository.getMatches() } }
                } else {
                    null
                }
                val postsResult = runCatching { repository.getPosts(tab) }
                val matchResult = matchDeferred?.await()
                if (_uiState.value.selectedTab != tab) return@launch
                val posts = postsResult.getOrNull()?.let(::enrichAuthors).orEmpty()
                val newsError = postsResult.exceptionOrNull()?.let { errorMessageOf(it, "加载失败，请稍后再试") }
                val matches = matchResult?.getOrNull()?.let { pickMatches(it, tab) }.orEmpty()
                val matchesError = matchResult?.exceptionOrNull()?.let { errorMessageOf(it, "赛程加载失败") }
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        posts = posts,
                        canLoadMore = tab == HomeTab.RECOMMEND && posts.isNotEmpty(),
                        isLoadingMore = false,
                        matches = matches,
                        matchesError = matchesError,
                        errorMessage = newsError,
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(isLoading = false, errorMessage = errorMessageOf(e, "加载失败，请稍后再试"))
                }
            }
        }
    }

    /** 体育标签的顶部赛程：优先今天，其次最近未开始，最后最近已结束。 */
    private fun pickMatches(all: List<Match>, tab: HomeTab): List<Match> {
        val filtered = when (tab) {
            HomeTab.NBA -> all.filter { it.competition.equals("NBA", ignoreCase = true) }
            HomeTab.CBA -> all.filter { it.competition.equals("CBA", ignoreCase = true) }
            HomeTab.FOOTBALL -> all.filter { it.sport == Sport.FOOTBALL }
            else -> return emptyList()
        }
        val today = filtered
            .filter { it.dateLabel.startsWith("今天") }
            .sortedBy { it.startTimeMillis }
        if (today.isNotEmpty()) return today.take(10)
        val upcoming = filtered
            .filter { it.status == MatchStatus.UPCOMING }
            .sortedBy { it.startTimeMillis }
        if (upcoming.isNotEmpty()) return upcoming.take(6)
        return filtered
            .filter { it.status == MatchStatus.FINISHED }
            .sortedByDescending { it.startTimeMillis }
            .take(4)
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