package com.poohu.app.ui.matchdetail

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.poohu.app.data.model.HupuComment
import com.poohu.app.data.model.RatingTarget
import com.poohu.app.data.model.ReplyTarget
import com.poohu.app.ui.components.LoadingState
import kotlinx.coroutines.delay

/**
 * 单个球员/评分项的详情：展示综合评分、分数分布，支持打分、发评论、回复、点赞/取消点赞。
 */
@Composable
fun PlayerRatingRoute(
    outBizType: String,
    outBizNo: String,
    name: String,
    onBack: () -> Unit,
    onOpenLogin: () -> Unit,
) {
    val viewModel: PlayerRatingViewModel = viewModel(
        key = "rating-$outBizType-$outBizNo",
        factory = PlayerRatingViewModel.factory(outBizType, outBizNo),
    )
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val focusRequester = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current

    LaunchedEffect(uiState.toastMessage) {
        uiState.toastMessage?.let { message ->
            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
            viewModel.dismissToast()
        }
    }
    LaunchedEffect(uiState.replyTarget) {
        if (uiState.replyTarget != null) {
            // 等列表先滚回顶部的输入框，再请求焦点弹出键盘
            delay(180)
            runCatching { focusRequester.requestFocus() }
            keyboard?.show()
        }
    }
    BackHandler(enabled = uiState.replyTarget != null) {
        viewModel.cancelReply()
    }

    PlayerRatingScreen(
        fallbackName = name,
        uiState = uiState,
        onBack = onBack,
        onOpenLogin = onOpenLogin,
        onRetry = viewModel::retry,
        onScore = viewModel::submitScore,
        onDraftChange = viewModel::onDraftChange,
        onSubmitDraft = viewModel::submitDraft,
        onCancelReply = viewModel::cancelReply,
        onReply = viewModel::startReply,
        onToggleLike = viewModel::toggleLike,
        onLoadReplies = viewModel::loadReplies,
        onLoadMoreComments = viewModel::loadMoreComments,
        focusRequester = focusRequester,
    )
}

@Composable
fun PlayerRatingScreen(
    fallbackName: String,
    uiState: PlayerRatingUiState,
    onBack: () -> Unit,
    onOpenLogin: () -> Unit,
    onRetry: () -> Unit,
    onScore: (Int) -> Unit,
    onDraftChange: (String) -> Unit,
    onSubmitDraft: () -> Unit,
    onCancelReply: () -> Unit,
    onReply: (ReplyTarget) -> Unit,
    onToggleLike: (HupuComment) -> Unit,
    onLoadReplies: (String, Boolean) -> Unit,
    onLoadMoreComments: () -> Unit,
    focusRequester: FocusRequester,
    modifier: Modifier = Modifier,
) {
    val listState = rememberLazyListState()
    LaunchedEffect(uiState.replyTarget) {
        if (uiState.replyTarget != null) {
            listState.animateScrollToItem(0)
        }
    }
    Column(
        modifier = modifier
            .fillMaxSize()
            .imePadding(),
    ) {
        DetailTopBar(
            title = uiState.target?.name ?: fallbackName.ifBlank { "评分详情" },
            subtitle = "球员评分 · 社区讨论",
            onBack = onBack,
        )
        when {
            uiState.isLoading -> LoadingState()
            uiState.target == null -> Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = uiState.errorMessage ?: "评分详情加载失败",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(12.dp))
                    Button(onClick = onRetry) { Text("重试") }
                }
            }
            else -> LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 10.dp, bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                item(key = "target-header") {
                    TargetHeader(
                        target = uiState.target,
                        submittingScore = uiState.submittingScore,
                        isLoggedIn = uiState.isLoggedIn,
                        onScore = onScore,
                    )
                }
                if (!uiState.isLoggedIn) {
                    item(key = "login-banner") {
                        LoginBanner(onOpenLogin = onOpenLogin)
                    }
                }
                item(key = "composer") {
                    CommentComposer(
                        draft = uiState.draft,
                        replyTarget = uiState.replyTarget,
                        isSubmitting = uiState.isSubmitting,
                        onDraftChange = onDraftChange,
                        onSubmit = onSubmitDraft,
                        onCancelReply = onCancelReply,
                        focusRequester = focusRequester,
                    )
                }
                if (uiState.hotComments.isNotEmpty()) {
                    item(key = "hot-title") {
                        SectionTitle("热门评论")
                    }
                    items(
                        items = uiState.hotComments,
                        key = { comment -> "hot-${comment.id}" },
                    ) { comment ->
                        CommentThread(
                            comment = comment,
                            rootId = comment.id,
                            expandedReplies = uiState.expandedReplies[comment.id],
                            replyHasMore = uiState.replyHasMore[comment.id] == true,
                            loadingReplies = comment.id in uiState.loadingRepliesFor,
                            likingIds = uiState.likingIds,
                            onToggleLike = onToggleLike,
                            onReply = onReply,
                            onLoadReplies = onLoadReplies,
                        )
                    }
                }
                item(key = "latest-title") {
                    SectionTitle("最新评论（${uiState.totalComments}）")
                }
                if (uiState.comments.isEmpty()) {
                    item(key = "comments-empty") {
                        Text(
                            text = "还没有评论，来抢沙发吧",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 14.dp),
                        )
                    }
                } else {
                    items(
                        items = uiState.comments,
                        key = { comment -> "comment-${comment.id}" },
                    ) { comment ->
                        CommentThread(
                            comment = comment,
                            rootId = comment.id,
                            expandedReplies = uiState.expandedReplies[comment.id],
                            replyHasMore = uiState.replyHasMore[comment.id] == true,
                            loadingReplies = comment.id in uiState.loadingRepliesFor,
                            likingIds = uiState.likingIds,
                            onToggleLike = onToggleLike,
                            onReply = onReply,
                            onLoadReplies = onLoadReplies,
                        )
                    }
                }
                if (uiState.hasMoreComments) {
                    item(key = "load-more-comments") {
                        Box(
                            modifier = Modifier.fillMaxWidth(),
                            contentAlignment = Alignment.Center,
                        ) {
                            TextButton(
                                onClick = onLoadMoreComments,
                                enabled = !uiState.isLoadingMore,
                            ) {
                                if (uiState.isLoadingMore) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        strokeWidth = 2.dp,
                                    )
                                    Spacer(Modifier.width(8.dp))
                                }
                                Text(if (uiState.isLoadingMore) "加载中…" else "加载更多评论")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TargetHeader(
    target: RatingTarget,
    submittingScore: Int?,
    isLoggedIn: Boolean,
    onScore: (Int) -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 1.dp,
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                RemoteAvatar(url = target.imageUrl, name = target.name, size = 64.dp)
                Spacer(Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = target.name,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.ExtraBold,
                    )
                    if (!target.description.isNullOrBlank()) {
                        Spacer(Modifier.height(3.dp))
                        Text(
                            text = target.description,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "${target.scoreCount} 人评分 · ${target.commentCount} 条评论",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.width(8.dp))
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = target.displayScore,
                        style = MaterialTheme.typography.displaySmall,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Black,
                    )
                    Text(
                        text = "综合评分",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            if (target.scoreDistribution.isNotEmpty()) {
                Spacer(Modifier.height(14.dp))
                val maxCount = target.scoreDistribution.values.maxOrNull()?.coerceAtLeast(1) ?: 1
                listOf(10, 8, 6, 4, 2).forEach { score ->
                    val count = target.scoreDistribution[score] ?: 0
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "${score}分",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.width(34.dp),
                        )
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(7.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant),
                        ) {
                            if (count > 0) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth(count.toFloat() / maxCount)
                                        .fillMaxHeight()
                                        .background(MaterialTheme.colorScheme.primary),
                                )
                            }
                        }
                        Text(
                            text = count.toString(),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.width(38.dp),
                            textAlign = androidx.compose.ui.text.style.TextAlign.End,
                        )
                    }
                }
            }

            Spacer(Modifier.height(14.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = if (target.userScore > 0) "我的评分 ${target.userScore} 分" else "给它打分",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                )
                if (!target.canScore) {
                    Text(
                        text = "当前不可评分",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (target.canScore) {
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    listOf(2, 4, 6, 8, 10).forEach { score ->
                        val selected = target.userScore == score
                        val submitting = submittingScore == score
                        val enabled = submittingScore == null
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(40.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(
                                    if (selected) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.surfaceVariant
                                    },
                                )
                                .clickable(enabled = enabled) { onScore(score) },
                            contentAlignment = Alignment.Center,
                        ) {
                            if (submitting) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary,
                                )
                            } else {
                                Text(
                                    text = "$score 分",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (selected) {
                                        MaterialTheme.colorScheme.onPrimary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    text = if (isLoggedIn) "点击分数即可提交，可修改评分" else "登录后才能提交评分",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun LoginBanner(onOpenLogin: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "登录后可打分、评论、回复和点赞",
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onOpenLogin) {
                Text("去登录", fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun CommentComposer(
    draft: String,
    replyTarget: ReplyTarget?,
    isSubmitting: Boolean,
    onDraftChange: (String) -> Unit,
    onSubmit: () -> Unit,
    onCancelReply: () -> Unit,
    focusRequester: FocusRequester,
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 1.dp,
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            if (replyTarget != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "正在回复 @${replyTarget.author}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = onCancelReply) { Text("取消") }
                }
            }
            OutlinedTextField(
                value = draft,
                onValueChange = { if (it.length <= 300) onDraftChange(it) },
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focusRequester),
                placeholder = {
                    Text(
                        if (replyTarget != null) {
                            "回复 @${replyTarget.author}…"
                        } else {
                            "说说你的看法…"
                        },
                    )
                },
                enabled = !isSubmitting,
                maxLines = 4,
                shape = RoundedCornerShape(12.dp),
            )
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "${draft.length}/300",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                Button(
                    onClick = onSubmit,
                    enabled = !isSubmitting && draft.isNotBlank(),
                ) {
                    if (isSubmitting) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary,
                        )
                        Spacer(Modifier.width(8.dp))
                    }
                    Text(if (replyTarget != null) "发布回复" else "发布评论")
                }
            }
        }
    }
}

@Composable
private fun SectionTitle(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(start = 4.dp, top = 4.dp),
    )
}

@Composable
private fun CommentThread(
    comment: HupuComment,
    rootId: String,
    expandedReplies: List<HupuComment>?,
    replyHasMore: Boolean,
    loadingReplies: Boolean,
    likingIds: Set<String>,
    onToggleLike: (HupuComment) -> Unit,
    onReply: (ReplyTarget) -> Unit,
    onLoadReplies: (String, Boolean) -> Unit,
) {
    val replies = expandedReplies ?: comment.previewReplies
    val hasReplyArea = replies.isNotEmpty() || comment.replyCount > 0
    Column(modifier = Modifier.fillMaxWidth()) {
        CommentCard(
            comment = comment,
            isReply = false,
            isLiking = comment.id in likingIds,
            onToggleLike = onToggleLike,
            onReply = {
                onReply(
                    ReplyTarget(
                        rootCommentId = rootId,
                        parentCommentId = comment.id,
                        author = comment.author,
                    ),
                )
            },
        )
        if (hasReplyArea) {
            Surface(
                modifier = Modifier.padding(start = 36.dp, top = 2.dp),
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                ) {
                    replies.forEachIndexed { index, reply ->
                        CommentCard(
                            comment = reply,
                            isReply = true,
                            isLiking = reply.id in likingIds,
                            onToggleLike = onToggleLike,
                            onReply = {
                                onReply(
                                    ReplyTarget(
                                        rootCommentId = rootId,
                                        parentCommentId = reply.id,
                                        author = reply.author,
                                    ),
                                )
                            },
                        )
                        if (index != replies.lastIndex) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 4.dp)
                                    .height(1.dp)
                                    .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
                            )
                        }
                    }
                    if (expandedReplies == null) {
                        if (comment.replyCount > comment.previewReplies.size) {
                            TextButton(
                                onClick = { onLoadReplies(rootId, false) },
                                enabled = !loadingReplies,
                                contentPadding = PaddingValues(horizontal = 6.dp),
                            ) {
                                Text(
                                    if (loadingReplies) "加载中…" else "查看 ${comment.replyCount} 条回复",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                    } else {
                        if (loadingReplies) {
                            Row(
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(14.dp),
                                    strokeWidth = 2.dp,
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    "加载回复中…",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        } else if (replyHasMore) {
                            TextButton(
                                onClick = { onLoadReplies(rootId, true) },
                                contentPadding = PaddingValues(horizontal = 6.dp),
                            ) {
                                Text(
                                    "加载更多回复",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CommentCard(
    comment: HupuComment,
    isReply: Boolean,
    isLiking: Boolean,
    onToggleLike: (HupuComment) -> Unit,
    onReply: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp, vertical = 6.dp),
    ) {
        RemoteAvatar(
            url = comment.avatarUrl,
            name = comment.author,
            size = if (isReply) 28.dp else 36.dp,
        )
        Spacer(Modifier.width(8.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = comment.author,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (comment.score > 0) {
                    Text(
                        text = "${comment.score} 分",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
            val meta = listOf(comment.date, comment.location.orEmpty())
                .filter { it.isNotBlank() }
                .joinToString(" · ")
            if (meta.isNotBlank()) {
                Text(
                    text = meta,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (!comment.parentAuthor.isNullOrBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "回复 @${comment.parentAuthor}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            Spacer(Modifier.height(3.dp))
            Text(
                text = comment.content,
                style = MaterialTheme.typography.bodyMedium,
            )
            Spacer(Modifier.height(4.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(
                    onClick = { onToggleLike(comment) },
                    shape = RoundedCornerShape(14.dp),
                    color = if (comment.hasLight) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
                    },
                    contentColor = if (comment.hasLight) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    modifier = Modifier.alpha(if (isLiking) 0.55f else 1f),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Default.ThumbUp,
                            contentDescription = if (comment.hasLight) "取消点赞" else "点赞",
                            modifier = Modifier.size(15.dp),
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = if (comment.lightCount > 0) comment.lightCount.toString() else "赞",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                }
                Spacer(Modifier.width(6.dp))
                TextButton(
                    onClick = onReply,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                ) {
                    Text(
                        text = "回复",
                        style = MaterialTheme.typography.labelSmall,
                    )
                }
            }
        }
    }
}