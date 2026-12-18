package com.poohu.app.ui.thread

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.poohu.app.data.model.HupuSubReply
import com.poohu.app.data.model.HupuThreadDetail
import com.poohu.app.data.model.HupuThreadReply
import com.poohu.app.ui.components.EmptyState
import com.poohu.app.ui.components.LoadingState
import com.poohu.app.ui.matchdetail.RemoteAvatar
import kotlinx.coroutines.delay

@Composable
fun ThreadDetailRoute(
    tid: String,
    title: String,
    onBack: () -> Unit,
    onOpenLogin: () -> Unit,
    viewModel: ThreadDetailViewModel = viewModel(
        key = "thread-detail-$tid",
        factory = ThreadDetailViewModel.factory(tid),
    ),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current

    LaunchedEffect(uiState.errorMessage) {
        val message = uiState.errorMessage ?: return@LaunchedEffect
        // 首屏加载失败由页面内错误态展示，已有内容时刷新/翻页失败用 Toast 提示
        if (uiState.detail != null) {
            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
            viewModel.dismissError()
        }
    }

    LaunchedEffect(uiState.toastMessage) {
        val message = uiState.toastMessage ?: return@LaunchedEffect
        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
        viewModel.dismissToast()
    }

    ThreadDetailScreen(
        fallbackTitle = title,
        uiState = uiState,
        onBack = onBack,
        onRetry = viewModel::retry,
        onRefresh = viewModel::refresh,
        onLoadMore = viewModel::loadNext,
        onToggleCollect = viewModel::toggleCollect,
        onToggleLight = viewModel::toggleReplyLight,
        onOpenComposer = viewModel::openComposer,
        onUpdateComposerText = viewModel::updateComposerText,
        onCloseComposer = viewModel::closeComposer,
        onSendReply = viewModel::sendReply,
        onOpenRootFloor = viewModel::openRootFloor,
        onOpenSubFloor = viewModel::openSubFloor,
        onCloseFloor = viewModel::closeFloor,
        onCloseAllFloors = viewModel::closeAllFloors,
        onRetryFloor = viewModel::retryFloor,
        onLoadMoreFloor = viewModel::loadMoreFloor,
        onOpenLogin = onOpenLogin,
    )
}

@Composable
fun ThreadDetailScreen(
    fallbackTitle: String,
    uiState: ThreadDetailUiState,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onRefresh: () -> Unit,
    onLoadMore: () -> Unit,
    onToggleCollect: () -> Unit,
    onToggleLight: (String) -> Unit,
    onOpenComposer: (ReplyTarget?) -> Unit,
    onUpdateComposerText: (String) -> Unit,
    onCloseComposer: () -> Unit,
    onSendReply: () -> Unit,
    onOpenRootFloor: (String) -> Unit,
    onOpenSubFloor: (String) -> Unit,
    onCloseFloor: () -> Unit,
    onCloseAllFloors: () -> Unit,
    onRetryFloor: () -> Unit,
    onLoadMoreFloor: () -> Unit,
    onOpenLogin: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val detail = uiState.detail
    val context = LocalContext.current
    // 全屏大图查看器状态：null 表示未打开
    var imageViewer by remember { mutableStateOf<ImageViewerState?>(null) }

    fun runWithLogin(action: () -> Unit) {
        if (uiState.isLoggedIn) {
            action()
        } else {
            Toast.makeText(context, "请先登录虎扑账号", Toast.LENGTH_SHORT).show()
            onOpenLogin()
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        CompositionLocalProvider(
            LocalPostImageClick provides { urls, index ->
                if (urls.isNotEmpty()) {
                    imageViewer = ImageViewerState(urls, index.coerceIn(0, urls.lastIndex))
                }
            },
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                ThreadTopBar(
                    detail = detail,
                    fallbackTitle = fallbackTitle,
                    canRefresh = !uiState.isLoading && !uiState.isRefreshing,
                    onBack = onBack,
                    onRefresh = onRefresh,
                )
                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    when {
                        uiState.isLoading && detail == null -> LoadingState()

                        uiState.errorMessage != null && detail == null -> ThreadErrorState(
                            message = uiState.errorMessage,
                            onRetry = onRetry,
                        )

                        detail == null -> EmptyState("帖子内容为空")

                        else -> PullToRefreshBox(
                            isRefreshing = uiState.isRefreshing,
                            onRefresh = onRefresh,
                            modifier = Modifier.fillMaxSize(),
                        ) {
                            LazyColumn(
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 10.dp, bottom = 24.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                item(key = "thread-body") {
                                    ThreadBodyCard(detail = detail)
                                }
                                item(key = "replies-header") {
                                    RepliesHeader(
                                        replyCount = detail.replyCount,
                                        loadedPages = uiState.loadedPages,
                                        totalPages = uiState.totalPages,
                                    )
                                }
                                if (uiState.replies.isNotEmpty()) {
                                    items(uiState.replies, key = { it.pid }) { reply ->
                                        ReplyCard(
                                            reply = reply,
                                            onLight = { runWithLogin { onToggleLight(reply.pid) } },
                                            onReply = {
                                                runWithLogin {
                                                    onOpenComposer(ReplyTarget(reply.pid, reply.authorName))
                                                }
                                            },
                                            onOpenFloor = { onOpenRootFloor(reply.pid) },
                                        )
                                    }
                                } else {
                                    item(key = "empty-replies") {
                                        Text(
                                            text = "还没有回复",
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            style = MaterialTheme.typography.bodyMedium,
                                            textAlign = TextAlign.Center,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(vertical = 24.dp),
                                        )
                                    }
                                }
                                item(key = "replies-footer") {
                                    RepliesFooter(
                                        isLoadingMore = uiState.isLoadingMore,
                                        hasMore = uiState.hasMore && uiState.replies.isNotEmpty(),
                                        totalCount = detail.replyCount,
                                        onLoadMore = onLoadMore,
                                    )
                                }
                            }
                        }
                    }
                }
                if (detail != null) {
                    ThreadBottomBar(
                        isLocked = detail.isLocked,
                        isCollected = uiState.isCollected,
                        isCollecting = uiState.isCollecting,
                        onCreateReply = {
                            runWithLogin { onOpenComposer(null) }
                        },
                        onToggleCollect = {
                            runWithLogin { onToggleCollect() }
                        },
                    )
                }
            }

            if (detail != null && uiState.floorStack.isNotEmpty()) {
                FloorOverlay(
                    uiState = uiState,
                    onClose = onCloseFloor,
                    onCloseAll = onCloseAllFloors,
                    onBackLayer = onCloseFloor,
                    onRetry = onRetryFloor,
                    onLoadMore = onLoadMoreFloor,
                    onLight = { pid -> runWithLogin { onToggleLight(pid) } },
                    onReply = { target -> runWithLogin { onOpenComposer(target) } },
                    onExpandSub = onOpenSubFloor,
                )
            }

            uiState.composer?.let { composer ->
                ReplyComposerOverlay(
                    composer = composer,
                    isSending = uiState.isSendingReply,
                    onTextChange = onUpdateComposerText,
                    onClose = onCloseComposer,
                    onSend = onSendReply,
                )
            }
        }

        imageViewer?.let { viewer ->
            PostImageViewer(
                state = viewer,
                onDismiss = { imageViewer = null },
            )
        }
    }
}

@Composable
private fun ThreadTopBar(
    detail: HupuThreadDetail?,
    fallbackTitle: String,
    canRefresh: Boolean,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
) {
    Surface(color = MaterialTheme.colorScheme.surface, shadowElevation = 1.dp) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 4.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "返回",
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = detail?.topicName ?: "帖子详情",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val subtitle = if (detail != null) {
                    listOf("帖子详情", detail.authorName).joinToString(" · ")
                } else {
                    fallbackTitle.ifBlank { "帖子详情" }
                }
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            IconButton(onClick = onRefresh, enabled = canRefresh) {
                Icon(
                    imageVector = Icons.Filled.Refresh,
                    contentDescription = "刷新帖子",
                    tint = if (canRefresh) {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    } else {
                        MaterialTheme.colorScheme.outline
                    },
                )
            }
        }
    }
}

@Composable
private fun ThreadBodyCard(detail: HupuThreadDetail) {
    val contentBlocks = remember(detail.contentHtml) { parseThreadBlocks(detail.contentHtml) }
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 1.dp,
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TopicBadge(detail.topicName)
                Spacer(modifier = Modifier.weight(1f))
                Text(
                    text = listOfNotNull(detail.createdAtText, detail.location)
                        .joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = detail.title,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                lineHeight = 28.sp,
            )
            Spacer(modifier = Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                RemoteAvatar(
                    url = detail.authorAvatarUrl,
                    name = detail.authorName,
                    size = 36.dp,
                )
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = detail.authorName,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = if (detail.location.isNullOrBlank()) {
                            detail.createdAtText
                        } else {
                            "${detail.location} · ${detail.createdAtText}"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Spacer(modifier = Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                StatText("亮了 ${detail.lightCount}")
                StatText("回复 ${detail.replyCount}")
                StatText("浏览 ${detail.viewCount}")
            }
            HorizontalDivider(
                modifier = Modifier.padding(vertical = 12.dp),
                color = MaterialTheme.colorScheme.outlineVariant,
            )
            if (contentBlocks.isNotEmpty()) {
                ThreadRichContent(
                    blocks = contentBlocks,
                    fontSize = 16.sp,
                    lineHeight = 26.sp,
                )
            } else {
                Text(
                    text = "该帖子没有正文内容",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun TopicBadge(topicName: String) {
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
    ) {
        Text(
            text = topicName,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        )
    }
}

@Composable
private fun StatText(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun RepliesHeader(
    replyCount: Int,
    loadedPages: Int,
    totalPages: Int,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 4.dp, end = 4.dp, top = 4.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "全部回复",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = "$replyCount 条",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(modifier = Modifier.weight(1f))
        if (totalPages > 1 && loadedPages > 0) {
            Text(
                text = "已加载 $loadedPages/$totalPages 页",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun ReplyCard(
    reply: HupuThreadReply,
    onLight: () -> Unit,
    onReply: () -> Unit,
    onOpenFloor: () -> Unit,
) {
    val blocks = remember(reply.contentHtml) { parseThreadBlocks(reply.contentHtml) }
    val quotePlainText = remember(reply.quoteContentHtml) {
        reply.quoteContentHtml?.let { blocksToPlainText(parseThreadBlocks(it)) }.orEmpty()
    }
    val isLocal = reply.pid.startsWith("local-")
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 1.dp,
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.Top) {
                RemoteAvatar(
                    url = reply.avatarUrl,
                    name = reply.authorName,
                    size = 34.dp,
                )
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = reply.authorName,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (reply.isStarter) {
                            Spacer(modifier = Modifier.width(6.dp))
                            StarterBadge()
                        }
                    }
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = buildString {
                            append("${reply.floor}楼")
                            if (reply.createdAtText.isNotBlank()) append(" · ${reply.createdAtText}")
                            if (!reply.location.isNullOrBlank()) append(" · ${reply.location}")
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
            if (blocks.isNotEmpty()) {
                ThreadRichContent(
                    blocks = blocks,
                    fontSize = 15.sp,
                    lineHeight = 24.sp,
                    compact = true,
                )
            } else {
                Text(
                    text = "该回复内容为空或已折叠",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (quotePlainText.isNotBlank() || !reply.quoteAuthor.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(10.dp))
                QuoteBox(author = reply.quoteAuthor, content = quotePlainText)
            }
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                ReplyActionChip(
                    icon = Icons.Filled.ThumbUp,
                    text = "亮了 ${reply.lights}",
                    active = reply.isLit,
                    onClick = onLight,
                )
                ReplyActionChip(
                    icon = Icons.AutoMirrored.Filled.Send,
                    text = "回复",
                    onClick = onReply,
                    enabled = !isLocal,
                )
                if (reply.subReplyCount > 0) {
                    ReplyActionChip(
                        text = "展开 ${reply.subReplyCount} 条回复",
                        onClick = onOpenFloor,
                        active = false,
                        enabled = !isLocal,
                    )
                }
            }
        }
    }
}

@Composable
private fun StarterBadge() {
    Surface(
        shape = RoundedCornerShape(4.dp),
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
    ) {
        Text(
            text = "楼主",
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
        )
    }
}

@Composable
private fun QuoteBox(author: String?, content: String) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp)),
    ) {
        Text(
            text = buildString {
                if (!author.isNullOrBlank()) append("回复 @$author：")
                append(content.ifBlank { "（引用内容不可用）" })
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .padding(horizontal = 10.dp, vertical = 8.dp),
        )
    }
}

@Composable
private fun ReplyActionChip(
    text: String,
    onClick: () -> Unit,
    icon: ImageVector? = null,
    active: Boolean = false,
    enabled: Boolean = true,
) {
    val color = when {
        !enabled -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
        active -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = color,
                modifier = Modifier.size(16.dp),
            )
        }
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            color = color,
        )
    }
}

@Composable
private fun RepliesFooter(
    isLoadingMore: Boolean,
    hasMore: Boolean,
    totalCount: Int,
    onLoadMore: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp),
        contentAlignment = Alignment.Center,
    ) {
        when {
            isLoadingMore -> Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(vertical = 12.dp),
            ) {
                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                Text(
                    text = "正在加载更多回复",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            hasMore -> OutlinedButton(
                onClick = onLoadMore,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("加载更多回复")
            }

            totalCount > 0 -> Text(
                text = "已显示全部回复",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 12.dp),
            )
        }
    }
}

@Composable
private fun ThreadBottomBar(
    isLocked: Boolean,
    isCollected: Boolean,
    isCollecting: Boolean,
    onCreateReply: () -> Unit,
    onToggleCollect: () -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 8.dp,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier
                    .weight(1f)
                    .height(44.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .clickable(enabled = !isLocked, onClick = onCreateReply),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Send,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (isLocked) "帖子已锁定，无法回复" else "写回复…",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Spacer(modifier = Modifier.width(10.dp))
            val favBg = if (isCollected) {
                MaterialTheme.colorScheme.primaryContainer
            } else {
                MaterialTheme.colorScheme.surfaceVariant
            }
            val favContent = if (isCollected) {
                MaterialTheme.colorScheme.onPrimaryContainer
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            }
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = favBg,
                contentColor = favContent,
                modifier = Modifier
                    .height(44.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .clickable(enabled = !isCollecting, onClick = onToggleCollect),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    if (isCollecting) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = favContent,
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Filled.Star,
                            contentDescription = null,
                            tint = if (isCollected) MaterialTheme.colorScheme.primary else favContent,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    Text(
                        text = if (isCollected) "已收藏" else "收藏",
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            }
        }
    }
}

@Composable
private fun BoxScope.FloorOverlay(
    uiState: ThreadDetailUiState,
    onClose: () -> Unit,
    onCloseAll: () -> Unit,
    onBackLayer: () -> Unit,
    onRetry: () -> Unit,
    onLoadMore: () -> Unit,
    onLight: (String) -> Unit,
    onReply: (ReplyTarget) -> Unit,
    onExpandSub: (String) -> Unit,
) {
    val stack = uiState.floorStack
    val top = stack.lastOrNull() ?: return
    val target = top.target
    val scrimInteraction = remember { MutableInteractionSource() }
    val sheetInteraction = remember { MutableInteractionSource() }
    val targetBlocks = remember(target.contentHtml) { parseThreadBlocks(target.contentHtml) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.36f))
            .clickable(
                interactionSource = scrimInteraction,
                indication = null,
                onClick = onCloseAll,
            ),
    )

    Surface(
        shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 12.dp,
        modifier = Modifier
            .align(Alignment.BottomCenter)
            .fillMaxWidth()
            .fillMaxHeight(0.8f)
            .clickable(
                interactionSource = sheetInteraction,
                indication = null,
                onClick = {},
            ),
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp, bottom = 2.dp),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .width(36.dp)
                        .height(4.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(MaterialTheme.colorScheme.outlineVariant),
                )
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 4.dp, end = 4.dp, top = 2.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (stack.size > 1) {
                    IconButton(onClick = onBackLayer) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "返回上一层",
                        )
                    }
                } else {
                    Spacer(modifier = Modifier.width(12.dp))
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "楼中楼回复",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = buildString {
                            append("回复 @${target.authorName}")
                            if (stack.size > 1) append(" · 第 ${stack.size} 层")
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                IconButton(onClick = onClose) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = "关闭",
                    )
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    RemoteAvatar(
                        url = target.avatarUrl,
                        name = target.authorName,
                        size = 30.dp,
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = target.authorName,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false),
                            )
                            if (target.isStarter) {
                                Spacer(modifier = Modifier.width(6.dp))
                                StarterBadge()
                            }
                        }
                        Text(
                            text = listOfNotNull(
                                target.floorLabel,
                                target.location,
                                target.createdAtText.takeIf { it.isNotBlank() },
                            ).joinToString(" · "),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                if (targetBlocks.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        ThreadRichContent(
                            blocks = targetBlocks,
                            fontSize = 14.sp,
                            lineHeight = 22.sp,
                            compact = true,
                            modifier = Modifier.padding(10.dp),
                        )
                    }
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                when {
                    top.isLoading && top.replies.isEmpty() -> Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(26.dp), strokeWidth = 2.5.dp)
                    }

                    top.errorMessage != null && top.replies.isEmpty() -> Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 32.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Text(
                            text = top.errorMessage,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Button(onClick = onRetry) {
                            Text("重试")
                        }
                    }

                    else -> LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 10.dp, bottom = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (top.replies.isEmpty()) {
                            item(key = "empty-floor") {
                                Text(
                                    text = "还没有回复",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 28.dp),
                                )
                            }
                        } else {
                            items(top.replies, key = { it.pid }) { sub ->
                                SubReplyCard(
                                    sub = sub,
                                    onLight = { onLight(sub.pid) },
                                    onReply = {
                                        onReply(
                                            ReplyTarget(
                                                pid = sub.pid,
                                                authorName = sub.authorName,
                                                isSub = true,
                                            ),
                                        )
                                    },
                                    onExpand = { onExpandSub(sub.pid) },
                                )
                            }
                        }
                        item(key = "floor-footer") {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 2.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                when {
                                    top.isLoadingMore -> Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier.padding(vertical = 8.dp),
                                    ) {
                                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                        Text(
                                            text = "正在加载更多回复",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }

                                    top.hasMore -> OutlinedButton(
                                        onClick = onLoadMore,
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        Text("加载更多回复")
                                    }

                                    top.replies.isNotEmpty() -> Text(
                                        text = "已显示全部回复",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(vertical = 8.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(42.dp)
                        .clip(RoundedCornerShape(22.dp))
                        .clickable {
                            onReply(
                                ReplyTarget(
                                    pid = target.pid,
                                    authorName = target.authorName,
                                    isSub = target.floorLabel == null,
                                ),
                            )
                        },
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Send,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(17.dp),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "回复 @${target.authorName}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SubReplyCard(
    sub: HupuSubReply,
    onLight: () -> Unit,
    onReply: () -> Unit,
    onExpand: () -> Unit,
) {
    val blocks = remember(sub.contentHtml) { parseThreadBlocks(sub.contentHtml) }
    val quotePlainText = remember(sub.quoteContentHtml) {
        sub.quoteContentHtml?.let { blocksToPlainText(parseThreadBlocks(it)) }.orEmpty()
    }
    val isLocal = sub.pid.startsWith("local-")
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 0.dp,
        tonalElevation = 1.dp,
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.Top) {
                RemoteAvatar(
                    url = sub.avatarUrl,
                    name = sub.authorName,
                    size = 30.dp,
                )
                Spacer(modifier = Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = sub.authorName,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (sub.isStarter) {
                            Spacer(modifier = Modifier.width(6.dp))
                            StarterBadge()
                        }
                    }
                    Text(
                        text = listOfNotNull(
                            sub.createdAtText.takeIf { it.isNotBlank() },
                            sub.location,
                        ).joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            if (blocks.isNotEmpty()) {
                ThreadRichContent(
                    blocks = blocks,
                    fontSize = 14.sp,
                    lineHeight = 22.sp,
                    compact = true,
                )
            } else {
                Text(
                    text = "该回复内容为空或已折叠",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (quotePlainText.isNotBlank() || !sub.quoteAuthor.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(8.dp))
                QuoteBox(author = sub.quoteAuthor, content = quotePlainText)
            }
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                ReplyActionChip(
                    icon = Icons.Filled.ThumbUp,
                    text = "亮了 ${sub.lights}",
                    active = sub.isLit,
                    onClick = onLight,
                )
                ReplyActionChip(
                    icon = Icons.AutoMirrored.Filled.Send,
                    text = "回复",
                    onClick = onReply,
                    enabled = !isLocal,
                )
                if (sub.nestedCount > 0) {
                    ReplyActionChip(
                        text = "展开 ${sub.nestedCount} 条回复",
                        onClick = onExpand,
                        enabled = !isLocal,
                    )
                }
            }
        }
    }
}

@Composable
private fun BoxScope.ReplyComposerOverlay(
    composer: ReplyComposerState,
    isSending: Boolean,
    onTextChange: (String) -> Unit,
    onClose: () -> Unit,
    onSend: () -> Unit,
) {
    val focusRequester = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val scrimInteraction = remember { MutableInteractionSource() }
    val panelInteraction = remember { MutableInteractionSource() }

    LaunchedEffect(Unit) {
        delay(140)
        runCatching { focusRequester.requestFocus() }
        keyboard?.show()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.32f))
            .clickable(
                interactionSource = scrimInteraction,
                indication = null,
                onClick = { if (!isSending) onClose() },
            ),
    )
    Surface(
        shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 12.dp,
        modifier = Modifier
            .align(Alignment.BottomCenter)
            .fillMaxWidth()
            .imePadding()
            .clickable(
                interactionSource = panelInteraction,
                indication = null,
                onClick = {},
            ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val title = composer.target?.let { "回复 @${it.authorName}" } ?: "回复帖子"
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = onClose, enabled = !isSending) {
                    Text("取消")
                }
            }
            Spacer(modifier = Modifier.height(4.dp))
            OutlinedTextField(
                value = composer.text,
                onValueChange = onTextChange,
                placeholder = { Text("说说你的看法…") },
                enabled = !isSending,
                maxLines = 6,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 96.dp, max = 180.dp)
                    .focusRequester(focusRequester),
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "${composer.text.length}/${ThreadDetailViewModel.MAX_REPLY_LENGTH}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(modifier = Modifier.weight(1f))
                Button(
                    onClick = onSend,
                    enabled = !isSending && composer.text.isNotBlank(),
                ) {
                    if (isSending) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary,
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("发送中")
                    } else {
                        Text("发送")
                    }
                }
            }
        }
    }
}

@Composable
private fun ThreadErrorState(
    message: String,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(horizontal = 32.dp),
        ) {
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Spacer(modifier = Modifier.height(14.dp))
            Button(onClick = onRetry) {
                Text("重试")
            }
        }
    }
}
