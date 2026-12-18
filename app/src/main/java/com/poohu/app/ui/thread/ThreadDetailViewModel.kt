package com.poohu.app.ui.thread

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.poohu.app.data.hupu.HupuApiException
import com.poohu.app.data.hupu.HupuAuthRequiredException
import com.poohu.app.data.hupu.HupuCookieSession
import com.poohu.app.data.hupu.HupuSpaceRepository
import com.poohu.app.data.hupu.HupuThreadRepository
import com.poohu.app.data.hupu.HupuUrls
import com.poohu.app.data.model.HupuSpaceUser
import com.poohu.app.data.model.HupuSubReply
import com.poohu.app.data.model.HupuThreadDetail
import com.poohu.app.data.model.HupuThreadReply
import com.poohu.app.ui.appContainer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ReplyTarget(
    val pid: String,
    val authorName: String,
    val isSub: Boolean = false,
)

data class ReplyComposerState(
    val target: ReplyTarget? = null,
    val text: String = "",
)

data class FloorTarget(
    val pid: String,
    val authorName: String,
    val authorPuid: String,
    val avatarUrl: String?,
    val contentHtml: String,
    val createdAtText: String,
    val location: String?,
    val floorLabel: String?,
    val lights: Int,
    val subReplyCount: Int,
    val isStarter: Boolean,
    val isLit: Boolean,
)

data class FloorLevelState(
    val target: FloorTarget,
    val replies: List<HupuSubReply> = emptyList(),
    val cursorPid: String? = null,
    val isLoading: Boolean = false,
    val isLoadingMore: Boolean = false,
    val hasMore: Boolean = false,
    val errorMessage: String? = null,
)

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
    val toastMessage: String? = null,
    val isLoggedIn: Boolean = false,
    val isCollected: Boolean = false,
    val isCollecting: Boolean = false,
    val isSendingReply: Boolean = false,
    val composer: ReplyComposerState? = null,
    val floorStack: List<FloorLevelState> = emptyList(),
)

private data class CachedFloor(
    val replies: List<HupuSubReply>,
    val hasMore: Boolean,
    val cursorPid: String?,
)

private data class LightInfo(
    val lights: Int,
    val isLit: Boolean,
    val authorPuid: String,
)

class ThreadDetailViewModel(
    private val tid: String,
    private val repository: HupuThreadRepository,
    private val spaceRepository: HupuSpaceRepository,
    private val cookieSession: HupuCookieSession,
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        ThreadDetailUiState(isLoggedIn = cookieSession.isLoggedIn.value),
    )
    val uiState: StateFlow<ThreadDetailUiState> = _uiState.asStateFlow()

    private var loading = false
    private val lightingPids = mutableSetOf<String>()
    private var collectStateJob: Job? = null
    private var currentUserCache: HupuSpaceUser? = null

    /** 在某层楼中楼里发出的乐观回复，按被回复的父 pid 暂存，等该层加载/翻页时合并。 */
    private val pendingSubReplies = mutableMapOf<String, MutableList<HupuSubReply>>()

    /** 关闭楼中楼后保留缓存，避免再次展开时丢失本地刚点的亮/刚发的回复。 */
    private val floorCache = mutableMapOf<String, CachedFloor>()

    init {
        if (cookieSession.isLoggedIn.value) fetchCollectState()
        viewModelScope.launch {
            cookieSession.isLoggedIn.collect { loggedIn ->
                val wasLoggedIn = _uiState.value.isLoggedIn
                _uiState.update { state ->
                    state.copy(
                        isLoggedIn = loggedIn,
                        isCollected = if (loggedIn) state.isCollected else false,
                    )
                }
                if (loggedIn && !wasLoggedIn) fetchCollectState()
            }
        }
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

    fun dismissToast() {
        _uiState.update { it.copy(toastMessage = null) }
    }

    // ---------------- 收藏 ----------------

    private fun fetchCollectState() {
        collectStateJob?.cancel()
        collectStateJob = viewModelScope.launch {
            val remote = runCatching { repository.collectState(tid) }.getOrNull() ?: return@launch
            _uiState.update { it.copy(isCollected = remote) }
        }
    }

    fun toggleCollect() {
        val state = _uiState.value
        if (!state.isLoggedIn) {
            _uiState.update { it.copy(toastMessage = "请先登录虎扑账号") }
            return
        }
        if (state.isCollecting) return
        collectStateJob?.cancel()
        val target = !state.isCollected
        _uiState.update { it.copy(isCollected = target, isCollecting = true) }
        viewModelScope.launch {
            try {
                repository.setCollected(tid, target)
                _uiState.update {
                    it.copy(
                        isCollecting = false,
                        toastMessage = if (target) "已收藏" else "已取消收藏",
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isCollected = !target,
                        isCollecting = false,
                        toastMessage = errorMessageOf(e),
                    )
                }
            }
        }
    }

    // ---------------- 点亮 ----------------

    fun toggleReplyLight(pid: String) {
        val state = _uiState.value
        if (!state.isLoggedIn) {
            _uiState.update { it.copy(toastMessage = "请先登录虎扑账号") }
            return
        }
        if (pid.startsWith("local-")) return
        if (!lightingPids.add(pid)) return
        val info = findLightInfo(state, pid)
        if (info == null) {
            lightingPids.remove(pid)
            return
        }
        val targetLit = !info.isLit
        val targetLights = (info.lights + if (targetLit) 1 else -1).coerceAtLeast(0)
        updateLightInState(pid, targetLit, targetLights)
        val fid = state.detail?.fid.orEmpty()
        viewModelScope.launch {
            try {
                if (targetLit) {
                    repository.lightReply(tid, pid)
                } else {
                    repository.cancelLightReply(tid, pid, info.authorPuid, fid)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                updateLightInState(pid, info.isLit, info.lights)
                _uiState.update { it.copy(toastMessage = errorMessageOf(e)) }
            } finally {
                lightingPids.remove(pid)
            }
        }
    }

    private fun findLightInfo(state: ThreadDetailUiState, pid: String): LightInfo? {
        state.replies.firstOrNull { it.pid == pid }?.let {
            return LightInfo(it.lights, it.isLit, it.authorPuid)
        }
        for (level in state.floorStack.asReversed()) {
            if (level.target.pid == pid) {
                return LightInfo(level.target.lights, level.target.isLit, level.target.authorPuid)
            }
            level.replies.firstOrNull { it.pid == pid }?.let {
                return LightInfo(it.lights, it.isLit, it.authorPuid)
            }
        }
        return null
    }

    private fun updateLightInState(pid: String, lit: Boolean, lights: Int) {
        _uiState.update { state ->
            state.copy(
                replies = state.replies.map { reply ->
                    if (reply.pid == pid) reply.copy(isLit = lit, lights = lights) else reply
                },
                floorStack = state.floorStack.map { level ->
                    level.copy(
                        target = if (level.target.pid == pid) {
                            level.target.copy(isLit = lit, lights = lights)
                        } else {
                            level.target
                        },
                        replies = level.replies.map { sub ->
                            if (sub.pid == pid) sub.copy(isLit = lit, lights = lights) else sub
                        },
                    )
                },
            )
        }
        pendingSubReplies.values.forEach { list ->
            list.replaceAll { sub ->
                if (sub.pid == pid) sub.copy(isLit = lit, lights = lights) else sub
            }
        }
    }

    // ---------------- 楼中楼 ----------------

    fun openRootFloor(pid: String) {
        val reply = _uiState.value.replies.firstOrNull { it.pid == pid } ?: return
        openFloor(
            FloorTarget(
                pid = reply.pid,
                authorName = reply.authorName,
                authorPuid = reply.authorPuid,
                avatarUrl = reply.avatarUrl,
                contentHtml = reply.contentHtml,
                createdAtText = reply.createdAtText,
                location = reply.location,
                floorLabel = "${reply.floor}楼",
                lights = reply.lights,
                subReplyCount = reply.subReplyCount,
                isStarter = reply.isStarter,
                isLit = reply.isLit,
            ),
        )
    }

    fun openSubFloor(pid: String) {
        val top = _uiState.value.floorStack.lastOrNull() ?: return
        val sub = top.replies.firstOrNull { it.pid == pid } ?: return
        openFloor(
            FloorTarget(
                pid = sub.pid,
                authorName = sub.authorName,
                authorPuid = sub.authorPuid,
                avatarUrl = sub.avatarUrl,
                contentHtml = sub.contentHtml,
                createdAtText = sub.createdAtText,
                location = sub.location,
                floorLabel = null,
                lights = sub.lights,
                subReplyCount = sub.nestedCount,
                isStarter = sub.isStarter,
                isLit = sub.isLit,
            ),
        )
    }

    private fun openFloor(target: FloorTarget) {
        val state = _uiState.value
        if (state.floorStack.any { it.target.pid == target.pid }) return
        if (target.pid.startsWith("local-")) return
        val pending = pendingSubReplies[target.pid].orEmpty().toList()
        val cached = floorCache[target.pid]
        if (cached != null) {
            _uiState.update {
                it.copy(
                    floorStack = it.floorStack + FloorLevelState(
                        target = target,
                        replies = mergeSubReplies(cached.replies, pending),
                        cursorPid = cached.cursorPid,
                        hasMore = cached.hasMore,
                    ),
                )
            }
            return
        }
        _uiState.update {
            it.copy(
                floorStack = it.floorStack + FloorLevelState(
                    target = target,
                    isLoading = true,
                    replies = pending,
                ),
            )
        }
        loadFloorFirst(target.pid)
    }

    private fun loadFloorFirst(parentPid: String) {
        viewModelScope.launch {
            try {
                val result = repository.floorReplies(tid, parentPid)
                val pending = pendingSubReplies[parentPid].orEmpty().toList()
                val merged = mergeSubReplies(result.replies, pending)
                val cursor = result.replies.lastOrNull()?.pid
                floorCache[parentPid] = CachedFloor(merged, result.hasMore, cursor)
                updateFloorLevel(parentPid) { level ->
                    level.copy(
                        replies = merged,
                        cursorPid = cursor,
                        hasMore = result.hasMore,
                        isLoading = false,
                        errorMessage = null,
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                updateFloorLevel(parentPid) { level ->
                    level.copy(isLoading = false, errorMessage = errorMessageOf(e))
                }
            }
        }
    }

    fun retryFloor() {
        val top = _uiState.value.floorStack.lastOrNull() ?: return
        if (top.isLoading) return
        floorCache.remove(top.target.pid)
        updateFloorLevel(top.target.pid) {
            it.copy(isLoading = true, errorMessage = null)
        }
        loadFloorFirst(top.target.pid)
    }

    fun loadMoreFloor() {
        val state = _uiState.value
        val top = state.floorStack.lastOrNull() ?: return
        if (top.isLoading || top.isLoadingMore || !top.hasMore) return
        val currentCursor = top.cursorPid ?: return
        val parentPid = top.target.pid
        updateFloorLevel(parentPid) { it.copy(isLoadingMore = true) }
        viewModelScope.launch {
            try {
                val result = repository.floorReplies(tid, parentPid, maxpid = currentCursor)
                val pending = pendingSubReplies[parentPid].orEmpty().toList()
                var saved: FloorLevelState? = null
                updateFloorLevel(parentPid) { level ->
                    val merged = mergeSubReplies(level.replies, result.replies + pending)
                    val nextCursor = result.replies.lastOrNull()?.pid ?: level.cursorPid
                    level.copy(
                        replies = merged,
                        cursorPid = nextCursor,
                        hasMore = result.hasMore,
                        isLoadingMore = false,
                    ).also { saved = it }
                }
                saved?.let { floorCache[parentPid] = CachedFloor(it.replies, it.hasMore, it.cursorPid) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                updateFloorLevel(parentPid) { it.copy(isLoadingMore = false) }
                _uiState.update { it.copy(toastMessage = errorMessageOf(e)) }
            }
        }
    }

    fun closeFloor() {
        cacheAndPopFloor(closeAll = false)
    }

    fun closeAllFloors() {
        cacheAndPopFloor(closeAll = true)
    }

    private fun cacheAndPopFloor(closeAll: Boolean) {
        _uiState.update { state ->
            if (state.floorStack.isEmpty()) return@update state
            for (level in state.floorStack) {
                if (!level.isLoading && level.errorMessage == null) {
                    floorCache[level.target.pid] = CachedFloor(level.replies, level.hasMore, level.cursorPid)
                }
            }
            state.copy(floorStack = if (closeAll) emptyList() else state.floorStack.dropLast(1))
        }
    }

    private fun updateFloorLevel(parentPid: String, transform: (FloorLevelState) -> FloorLevelState) {
        _uiState.update { state ->
            state.copy(
                floorStack = state.floorStack.map { level ->
                    if (level.target.pid == parentPid) transform(level) else level
                },
            )
        }
    }

    private fun mergeSubReplies(
        base: List<HupuSubReply>,
        extra: List<HupuSubReply>,
    ): List<HupuSubReply> {
        if (extra.isEmpty()) return base
        val seen = HashSet<String>(base.size + extra.size)
        val out = ArrayList<HupuSubReply>(base.size + extra.size)
        for (item in base) if (seen.add(item.pid)) out.add(item)
        for (item in extra) if (seen.add(item.pid)) out.add(item)
        return out
    }

    // ---------------- 发回复 ----------------

    fun openComposer(target: ReplyTarget? = null) {
        val state = _uiState.value
        if (!state.isLoggedIn) {
            _uiState.update { it.copy(toastMessage = "请先登录虎扑账号") }
            return
        }
        if (state.detail?.isLocked == true) {
            _uiState.update { it.copy(toastMessage = "帖子已锁定，无法回复") }
            return
        }
        if (target != null && target.pid.startsWith("local-")) return
        _uiState.update { it.copy(composer = ReplyComposerState(target = target, text = "")) }
    }

    fun updateComposerText(text: String) {
        if (text.length > MAX_REPLY_LENGTH) return
        _uiState.update { state ->
            val composer = state.composer ?: return@update state
            state.copy(composer = composer.copy(text = text))
        }
    }

    fun closeComposer() {
        if (_uiState.value.isSendingReply) return
        _uiState.update { it.copy(composer = null) }
    }

    fun sendReply() {
        val state = _uiState.value
        val composer = state.composer ?: return
        if (state.isSendingReply) return
        if (!state.isLoggedIn) {
            _uiState.update { it.copy(toastMessage = "请先登录虎扑账号") }
            return
        }
        val detail = state.detail ?: return
        if (detail.isLocked) {
            _uiState.update { it.copy(toastMessage = "帖子已锁定，无法回复") }
            return
        }
        val text = composer.text.trim()
        if (text.isEmpty()) {
            _uiState.update { it.copy(toastMessage = "回复内容不能为空") }
            return
        }
        if (text.length > MAX_REPLY_LENGTH) {
            _uiState.update { it.copy(toastMessage = "回复内容不能超过 $MAX_REPLY_LENGTH 字") }
            return
        }
        val target = composer.target
        _uiState.update { it.copy(isSendingReply = true, toastMessage = null) }
        viewModelScope.launch {
            try {
                val createdPid = repository.createReply(
                    tid = tid,
                    topicId = detail.topicId,
                    fid = detail.fid,
                    quoteId = target?.pid?.takeIf { !it.startsWith("local-") },
                    content = text,
                )
                val user = currentUser()
                val newPid = createdPid ?: "local-${System.currentTimeMillis()}"
                val html = buildOptimisticHtml(text)
                val authorName = user?.name?.takeIf { it.isNotBlank() } ?: "我"
                val authorPuid = user?.euid.orEmpty()
                val avatarUrl = HupuUrls.imageUrl(user?.avatar)
                if (target == null) {
                    applyTopLevelReply(
                        detail = detail,
                        newReply = HupuThreadReply(
                            pid = newPid,
                            floor = 0,
                            authorName = authorName,
                            authorPuid = authorPuid,
                            avatarUrl = avatarUrl,
                            contentHtml = html,
                            createdAtText = "刚刚",
                            location = null,
                            lights = 0,
                            subReplyCount = 0,
                            isStarter = false,
                        ),
                    )
                } else {
                    val sub = HupuSubReply(
                        pid = newPid,
                        authorName = authorName,
                        authorPuid = authorPuid,
                        avatarUrl = avatarUrl,
                        contentHtml = html,
                        createdAtText = "刚刚",
                        lights = 0,
                        nestedCount = 0,
                    )
                    applySubReply(targetPid = target.pid, newSub = sub)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(isSendingReply = false, toastMessage = errorMessageOf(e))
                }
            }
        }
    }

    private fun applyTopLevelReply(detail: HupuThreadDetail, newReply: HupuThreadReply) {
        _uiState.update { state ->
            val latestDetail = state.detail ?: return@update state
            val allLoaded = !state.hasMore && state.loadedPages >= state.totalPages
            val canAppend = allLoaded || state.replies.isEmpty()
            val nextReplies = if (canAppend) {
                val nextFloor = maxOf(
                    (state.replies.maxOfOrNull { it.floor } ?: 0) + 1,
                    latestDetail.replyCount + 1,
                )
                state.replies + newReply.copy(floor = nextFloor)
            } else {
                state.replies
            }
            state.copy(
                detail = latestDetail.copy(replyCount = latestDetail.replyCount + 1),
                replies = nextReplies,
                isSendingReply = false,
                composer = null,
                toastMessage = if (canAppend) "回复成功" else "回复成功，翻到最后一页可查看",
            )
        }
    }

    private fun applySubReply(targetPid: String, newSub: HupuSubReply) {
        pendingSubReplies.getOrPut(targetPid) { mutableListOf() }.add(newSub)
        _uiState.update { state ->
            val latestDetail = state.detail
            state.copy(
                detail = latestDetail?.copy(replyCount = latestDetail.replyCount + 1),
                replies = state.replies.map { reply ->
                    if (reply.pid == targetPid) {
                        reply.copy(subReplyCount = reply.subReplyCount + 1)
                    } else {
                        reply
                    }
                },
                floorStack = state.floorStack.map { level ->
                    val isTargetLevel = level.target.pid == targetPid
                    val nextTarget = if (isTargetLevel) {
                        level.target.copy(subReplyCount = level.target.subReplyCount + 1)
                    } else {
                        level.target
                    }
                    val nextChildren = when {
                        isTargetLevel && !level.isLoading && level.errorMessage == null ->
                            mergeSubReplies(level.replies, listOf(newSub))

                        !isTargetLevel -> level.replies.map { child ->
                            if (child.pid == targetPid) {
                                child.copy(nestedCount = child.nestedCount + 1)
                            } else {
                                child
                            }
                        }

                        else -> level.replies
                    }
                    level.copy(target = nextTarget, replies = nextChildren)
                },
                isSendingReply = false,
                composer = null,
                toastMessage = "回复成功",
            )
        }
    }

    private suspend fun currentUser(): HupuSpaceUser? {
        currentUserCache?.let { return it }
        val user = runCatching { spaceRepository.currentUser() }.getOrNull()
        if (user != null) currentUserCache = user
        return user
    }

    private fun buildOptimisticHtml(text: String): String =
        text.trim().lines().map { it.trim() }.filter { it.isNotEmpty() }.joinToString("") { line ->
            val escaped = buildString(line.length) {
                for (ch in line) {
                    when (ch) {
                        '&' -> append("&amp;")
                        '<' -> append("&lt;")
                        '>' -> append("&gt;")
                        else -> append(ch)
                    }
                }
            }
            "<p>$escaped</p>"
        }

    private fun errorMessageOf(e: Exception): String = when (e) {
        is HupuAuthRequiredException -> "登录状态已失效，请重新登录"
        is HupuApiException -> e.message?.takeIf { it.isNotBlank() } ?: "操作失败，请稍后重试"
        else -> e.message?.takeIf { it.isNotBlank() } ?: "操作失败，请稍后重试"
    }

    // ---------------- 主楼/回复加载 ----------------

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
                if (!append) {
                    floorCache.clear()
                    pendingSubReplies.clear()
                }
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
                            floorStack = emptyList(),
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
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        isRefreshing = false,
                        isLoadingMore = false,
                        errorMessage = errorMessageOf(e),
                    )
                }
            } finally {
                loading = false
            }
        }
    }

    companion object {
        const val MAX_REPLY_LENGTH = 1000

        fun factory(tid: String): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val container = appContainer()
                ThreadDetailViewModel(
                    tid = tid,
                    repository = container.threadRepository,
                    spaceRepository = container.spaceRepository,
                    cookieSession = container.cookieSession,
                )
            }
        }
    }
}