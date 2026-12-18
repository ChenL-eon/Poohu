package com.poohu.app.ui.matchdetail

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.poohu.app.data.hupu.HupuAuthRequiredException
import com.poohu.app.data.hupu.HupuCommunityRepository
import com.poohu.app.data.hupu.HupuCookieSession
import com.poohu.app.data.model.HupuComment
import com.poohu.app.data.model.RatingTarget
import com.poohu.app.data.model.ReplyTarget
import com.poohu.app.ui.appContainer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class PlayerRatingUiState(
    val isLoading: Boolean = true,
    val errorMessage: String? = null,
    val target: RatingTarget? = null,
    val hotComments: List<HupuComment> = emptyList(),
    val comments: List<HupuComment> = emptyList(),
    val totalComments: Int = 0,
    val hasMoreComments: Boolean = false,
    val nextCursor: Long? = null,
    val isLoadingMore: Boolean = false,
    val isLoggedIn: Boolean = false,
    val draft: String = "",
    val replyTarget: ReplyTarget? = null,
    val isSubmitting: Boolean = false,
    val submittingScore: Int? = null,
    val expandedReplies: Map<String, List<HupuComment>> = emptyMap(),
    val replyHasMore: Map<String, Boolean> = emptyMap(),
    val replyNextCursor: Map<String, Long?> = emptyMap(),
    val loadingRepliesFor: Set<String> = emptySet(),
    val likingIds: Set<String> = emptySet(),
    val toastMessage: String? = null,
)

class PlayerRatingViewModel(
    private val outBizType: String,
    private val outBizNo: String,
    private val repository: HupuCommunityRepository,
    private val cookieSession: HupuCookieSession,
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        PlayerRatingUiState(isLoggedIn = cookieSession.isLoggedIn.value),
    )
    val uiState: StateFlow<PlayerRatingUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            cookieSession.isLoggedIn.collect { loggedIn ->
                _uiState.update { it.copy(isLoggedIn = loggedIn) }
            }
        }
        loadInitial()
    }

    fun retry() = loadInitial()

    fun dismissToast() {
        _uiState.update { it.copy(toastMessage = null) }
    }

    fun onDraftChange(value: String) {
        _uiState.update { it.copy(draft = value) }
    }

    fun startReply(target: ReplyTarget) {
        _uiState.update { it.copy(replyTarget = target) }
    }

    fun cancelReply() {
        _uiState.update { it.copy(replyTarget = null) }
    }

    fun submitScore(score: Int) {
        val state = _uiState.value
        if (state.submittingScore != null) return
        if (!state.isLoggedIn) {
            _uiState.update { it.copy(toastMessage = "请先登录虎扑账号") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(submittingScore = score) }
            try {
                repository.saveScore(outBizType, outBizNo, score)
                val detail = runCatching { repository.targetDetail(outBizType, outBizNo) }.getOrNull()
                _uiState.update { current ->
                    current.copy(
                        target = detail?.target ?: current.target,
                        submittingScore = null,
                        toastMessage = "评分成功",
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        submittingScore = null,
                        toastMessage = e.userMessage("评分失败，请稍后再试"),
                    )
                }
            }
        }
    }

    fun loadReplies(rootCommentId: String, loadMore: Boolean = false) {
        viewModelScope.launch {
            loadRepliesInternal(rootCommentId, loadMore, announceError = true)
        }
    }

    fun toggleLike(comment: HupuComment) {
        val state = _uiState.value
        if (comment.id in state.likingIds) return
        if (!state.isLoggedIn) {
            _uiState.update { it.copy(toastMessage = "请先登录虎扑账号") }
            return
        }
        val targetLiked = !comment.hasLight
        val original = comment
        val updated = comment.copy(
            hasLight = targetLiked,
            lightCount = (comment.lightCount + if (targetLiked) 1 else -1).coerceAtLeast(0),
        )
        _uiState.update { current ->
            current.copy(
                likingIds = current.likingIds + comment.id,
                toastMessage = null,
            ).withCommentUpdated(updated)
        }
        viewModelScope.launch {
            try {
                repository.setLight(
                    type = outBizType,
                    no = outBizNo,
                    commentId = comment.id,
                    subjectId = comment.subjectId,
                    light = targetLiked,
                )
                _uiState.update { it.copy(likingIds = it.likingIds - comment.id) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update { current ->
                    current.copy(
                        likingIds = current.likingIds - comment.id,
                        toastMessage = e.userMessage("点赞失败，请稍后再试"),
                    ).withCommentUpdated(original)
                }
            }
        }
    }

    fun loadMoreComments() {
        val state = _uiState.value
        if (state.isLoadingMore || !state.hasMoreComments) return
        val cursor = state.nextCursor ?: System.currentTimeMillis()
        _uiState.update { it.copy(isLoadingMore = true) }
        viewModelScope.launch {
            try {
                val page = repository.comments(outBizType, outBizNo, cursor)
                _uiState.update { current ->
                    val merged = (current.comments + page.comments).distinctBy { it.id }
                    current.copy(
                        comments = merged,
                        totalComments = maxOf(page.totalCount, merged.size),
                        hasMoreComments = page.hasMore,
                        nextCursor = page.nextPublishTime ?: page.comments.lastOrNull()?.publishTime,
                        isLoadingMore = false,
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isLoadingMore = false,
                        toastMessage = e.userMessage("加载评论失败，请稍后再试"),
                    )
                }
            }
        }
    }

    fun submitDraft() {
        val state = _uiState.value
        if (state.isSubmitting) return
        val text = state.draft.trim()
        if (text.isEmpty()) {
            _uiState.update { it.copy(toastMessage = "评论内容不能为空") }
            return
        }
        if (!state.isLoggedIn) {
            _uiState.update { it.copy(toastMessage = "请先登录虎扑账号") }
            return
        }
        val reply = state.replyTarget
        _uiState.update { it.copy(isSubmitting = true, toastMessage = null) }
        viewModelScope.launch {
            try {
                if (reply != null) {
                    repository.publishReply(outBizType, outBizNo, reply.parentCommentId, text)
                } else {
                    repository.publishComment(outBizType, outBizNo, text)
                }
                _uiState.update { current ->
                    current.copy(
                        draft = "",
                        replyTarget = null,
                        isSubmitting = false,
                        toastMessage = if (reply != null) "回复已发布" else "评论已发布",
                    )
                }
                refreshAfterWrite(reply?.rootCommentId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isSubmitting = false,
                        toastMessage = e.userMessage("发布失败，请稍后再试"),
                    )
                }
            }
        }
    }

    private fun loadInitial() {
        _uiState.update { it.copy(isLoading = true, errorMessage = null) }
        viewModelScope.launch {
            try {
                val data = coroutineScope {
                    val detail = async { repository.targetDetail(outBizType, outBizNo) }
                    val hot = async { runCatching { repository.hottestComments(outBizType, outBizNo) } }
                    val page = async {
                        repository.comments(outBizType, outBizNo, System.currentTimeMillis())
                    }
                    Triple(detail.await(), hot.await().getOrNull(), page.await())
                }
                val detail = data.first
                val page = data.third
                _uiState.update { current ->
                    current.copy(
                        isLoading = false,
                        errorMessage = null,
                        target = detail.target,
                        hotComments = data.second ?: detail.hotCommentPreviews,
                        comments = page.comments,
                        totalComments = maxOf(page.totalCount, detail.target.commentCount),
                        hasMoreComments = page.hasMore,
                        nextCursor = page.nextPublishTime,
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = e.userMessage("评分详情加载失败"),
                    )
                }
            }
        }
    }

    private suspend fun refreshAfterWrite(replyRootId: String?) {
        val detail = runCatching { repository.targetDetail(outBizType, outBizNo) }.getOrNull()
        val hot = runCatching { repository.hottestComments(outBizType, outBizNo) }.getOrNull()
        val page = runCatching {
            repository.comments(outBizType, outBizNo, System.currentTimeMillis())
        }.getOrNull()
        _uiState.update { current ->
            var next = current
            if (detail != null) {
                next = next.copy(target = detail.target)
            }
            if (hot != null) {
                next = next.copy(hotComments = hot)
            } else if (detail != null && detail.hotCommentPreviews.isNotEmpty()) {
                next = next.copy(hotComments = detail.hotCommentPreviews)
            }
            if (page != null) {
                next = next.copy(
                    comments = page.comments,
                    totalComments = maxOf(page.totalCount, next.target?.commentCount ?: 0),
                    hasMoreComments = page.hasMore,
                    nextCursor = page.nextPublishTime,
                )
            } else if (detail != null) {
                next = next.copy(totalComments = maxOf(next.totalComments, detail.target.commentCount))
            }
            next
        }
        if (replyRootId != null) {
            loadRepliesInternal(replyRootId, loadMore = false, announceError = false)
        }
    }

    private suspend fun loadRepliesInternal(
        rootCommentId: String,
        loadMore: Boolean,
        announceError: Boolean,
    ) {
        val state = _uiState.value
        if (rootCommentId in state.loadingRepliesFor) return
        if (loadMore && state.replyHasMore[rootCommentId] != true) return
        val cursor = if (loadMore) {
            state.replyNextCursor[rootCommentId] ?: INLINE_REPLY_INITIAL_CURSOR
        } else {
            INLINE_REPLY_INITIAL_CURSOR
        }
        _uiState.update { it.copy(loadingRepliesFor = it.loadingRepliesFor + rootCommentId) }
        try {
            val page = repository.moreReplies(outBizType, outBizNo, rootCommentId, cursor)
            _uiState.update { current ->
                val previous = if (loadMore) current.expandedReplies[rootCommentId].orEmpty() else emptyList()
                val merged = (previous + page.comments).distinctBy { it.id }
                current.copy(
                    expandedReplies = current.expandedReplies + (rootCommentId to merged),
                    replyHasMore = current.replyHasMore + (rootCommentId to page.hasMore),
                    replyNextCursor = current.replyNextCursor + (rootCommentId to page.nextPublishTime),
                    loadingRepliesFor = current.loadingRepliesFor - rootCommentId,
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _uiState.update { current ->
                current.copy(
                    loadingRepliesFor = current.loadingRepliesFor - rootCommentId,
                    toastMessage = if (announceError) e.userMessage("回复加载失败") else current.toastMessage,
                )
            }
        }
    }

    private fun PlayerRatingUiState.withCommentUpdated(updated: HupuComment): PlayerRatingUiState {
        fun updateList(list: List<HupuComment>): List<HupuComment> =
            list.map { if (it.id == updated.id) updated else it }
        return copy(
            hotComments = updateList(hotComments),
            comments = updateList(comments),
            expandedReplies = expandedReplies.mapValues { (_, list) -> updateList(list) },
        )
    }

    private fun Exception.userMessage(fallback: String): String =
        if (this is HupuAuthRequiredException) "请先登录虎扑账号" else message?.takeIf { it.isNotBlank() } ?: fallback

    companion object {
        private const val INLINE_REPLY_INITIAL_CURSOR = 31_507_200_000L

        fun factory(outBizType: String, outBizNo: String): ViewModelProvider.Factory =
            viewModelFactory {
                initializer {
                    val container = appContainer()
                    PlayerRatingViewModel(
                        outBizType = outBizType,
                        outBizNo = outBizNo,
                        repository = container.communityRepository,
                        cookieSession = container.cookieSession,
                    )
                }
            }
    }
}