package com.poohu.app.ui.profile

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.poohu.app.data.hupu.HupuApiException
import com.poohu.app.data.hupu.HupuAuthRequiredException
import com.poohu.app.data.hupu.HupuCookieSession
import com.poohu.app.data.hupu.HupuSpaceRepository
import com.poohu.app.data.local.BrowsingHistoryStore
import com.poohu.app.data.model.HistoryEntry
import com.poohu.app.data.model.HistoryType
import com.poohu.app.data.model.SpaceReplyItem
import com.poohu.app.data.model.SpaceThreadItem
import com.poohu.app.ui.appContainer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class ProfileContentType(
    val title: String,
    val emptyText: String,
    val requiresLogin: Boolean,
) {
    POSTS("我的帖子", "还没有发过帖子", true),
    REPLIES("我的回复", "还没有回复过帖子", true),
    FAVORITES("我的收藏", "还没有收藏帖子", true),
    HISTORY("浏览历史", "还没有浏览记录", false),
}

sealed interface MyContentItem {
    val key: String

    data class Thread(val item: SpaceThreadItem) : MyContentItem {
        override val key: String = "thread-${item.tid}"
    }

    data class Reply(val item: SpaceReplyItem) : MyContentItem {
        override val key: String = "reply-${item.pid}"
    }

    data class History(val item: HistoryEntry) : MyContentItem {
        override val key: String = "history-${item.id}"
    }
}

data class MyContentUiState(
    val isLoading: Boolean = true,
    val isRefreshing: Boolean = false,
    val isLoadingMore: Boolean = false,
    val items: List<MyContentItem> = emptyList(),
    val hasMore: Boolean = false,
    val authRequired: Boolean = false,
    val errorMessage: String? = null,
)

class MyContentViewModel(
    private val type: ProfileContentType,
    private val cookieSession: HupuCookieSession,
    private val spaceRepository: HupuSpaceRepository,
    private val historyStore: BrowsingHistoryStore,
) : ViewModel() {

    private val _uiState = MutableStateFlow(MyContentUiState(isLoading = type != ProfileContentType.HISTORY))
    val uiState: StateFlow<MyContentUiState> = _uiState.asStateFlow()

    private var euid: String? = null
    private var page = 0
    private var replyMaxTime = 0L

    init {
        if (type == ProfileContentType.HISTORY) {
            viewModelScope.launch {
                historyStore.entries.collect { entries ->
                    _uiState.update { state ->
                        state.copy(
                            isLoading = false,
                            isRefreshing = false,
                            items = entries.map { MyContentItem.History(it) },
                            hasMore = false,
                            errorMessage = null,
                        )
                    }
                }
            }
        } else {
            loadFirst(refresh = false)
        }
    }

    fun refresh() {
        if (type == ProfileContentType.HISTORY) return
        if (_uiState.value.isRefreshing) return
        loadFirst(refresh = true)
    }

    fun retry() {
        if (type == ProfileContentType.HISTORY) return
        loadFirst(refresh = _uiState.value.items.isNotEmpty())
    }

    private fun loadFirst(refresh: Boolean) {
        _uiState.update {
            it.copy(
                isLoading = !refresh,
                isRefreshing = refresh,
                isLoadingMore = false,
                authRequired = false,
                errorMessage = null,
            )
        }
        viewModelScope.launch {
            // 把 WebView 中最新登录 Cookie（含 bbs.hupu.com 域）同步进合并 Cookie，再请求个人中心
            runCatching {
                cookieSession.restore()
                cookieSession.capture()
            }
            if (!cookieSession.isLoggedIn.value) {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        isRefreshing = false,
                        authRequired = true,
                        errorMessage = "请先登录虎扑账号",
                    )
                }
                return@launch
            }
            try {
                val user = euid?.let { current ->
                    com.poohu.app.data.model.HupuSpaceUser(current)
                } ?: spaceRepository.currentUser().also { euid = it.euid }
                val first = loadPage(user.euid, 1, 0L)
                page = 1
                replyMaxTime = first.second
                val pageSize = pageSize()
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        isRefreshing = false,
                        items = first.first,
                        hasMore = first.first.size >= pageSize,
                        authRequired = false,
                        errorMessage = null,
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val auth = e is HupuAuthRequiredException
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        isRefreshing = false,
                        authRequired = auth,
                        errorMessage = errorMessageOf(e),
                    )
                }
            }
        }
    }

    fun loadMore() {
        val state = _uiState.value
        if (type == ProfileContentType.HISTORY || state.isLoading || state.isLoadingMore || !state.hasMore) {
            return
        }
        val currentEuid = euid ?: return
        _uiState.update { it.copy(isLoadingMore = true, errorMessage = null) }
        viewModelScope.launch {
            try {
                val nextPage = page + 1
                val result = loadPage(currentEuid, nextPage, replyMaxTime)
                page = nextPage
                replyMaxTime = result.second
                _uiState.update { current ->
                    val merged = (current.items + result.first).distinctBy { it.key }
                    current.copy(
                        items = merged,
                        isLoadingMore = false,
                        hasMore = result.first.size >= pageSize(),
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isLoadingMore = false,
                        authRequired = e is HupuAuthRequiredException,
                        errorMessage = errorMessageOf(e),
                    )
                }
            }
        }
    }

    fun dismissError() {
        _uiState.update { it.copy(errorMessage = null) }
    }

    fun removeHistory(id: String) {
        historyStore.remove(id)
    }

    fun clearHistory() {
        historyStore.clear()
    }

    private suspend fun loadPage(
        euid: String,
        page: Int,
        maxTime: Long,
    ): Pair<List<MyContentItem>, Long> = when (type) {
        ProfileContentType.POSTS -> spaceRepository.threads(euid, page)
            .map { MyContentItem.Thread(it) } to 0L

        ProfileContentType.FAVORITES -> spaceRepository.favorites(euid, page)
            .map { MyContentItem.Thread(it) } to 0L

        ProfileContentType.REPLIES -> {
            val (list, cursor) = spaceRepository.replies(euid, page, maxTime)
            list.map { MyContentItem.Reply(it) } to cursor
        }

        ProfileContentType.HISTORY -> emptyList<MyContentItem>() to 0L
    }

    private fun pageSize(): Int = when (type) {
        ProfileContentType.REPLIES -> HupuSpaceRepository.REPLY_PAGE_SIZE
        else -> HupuSpaceRepository.THREAD_PAGE_SIZE
    }

    private fun errorMessageOf(e: Throwable): String = when (e) {
        is HupuAuthRequiredException -> "登录状态已失效，请重新登录"
        is HupuApiException -> e.message ?: "加载失败，请稍后重试"
        else -> e.message?.takeIf { it.isNotBlank() } ?: "加载失败，请稍后重试"
    }

    companion object {
        fun factory(type: ProfileContentType): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val container = appContainer()
                MyContentViewModel(
                    type = type,
                    cookieSession = container.cookieSession,
                    spaceRepository = container.spaceRepository,
                    historyStore = container.historyStore,
                )
            }
        }
    }
}