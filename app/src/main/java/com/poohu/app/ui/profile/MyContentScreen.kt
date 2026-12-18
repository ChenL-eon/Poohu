package com.poohu.app.ui.profile

import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.poohu.app.data.local.BrowsingHistoryStore
import com.poohu.app.data.model.HistoryEntry
import com.poohu.app.data.model.HistoryType
import com.poohu.app.data.model.SpaceReplyItem
import com.poohu.app.data.model.SpaceThreadItem
import com.poohu.app.ui.components.EmptyState
import com.poohu.app.ui.components.LoadingState
import com.poohu.app.ui.components.TeamLogoLoader

@Composable
fun MyContentRoute(
    type: ProfileContentType,
    onBack: () -> Unit,
    onOpenLogin: () -> Unit,
    onOpenThread: (tid: String, title: String) -> Unit,
    onOpenHistory: (HistoryEntry) -> Unit,
    viewModel: MyContentViewModel = viewModel(
        key = "my-content-${type.name}",
        factory = MyContentViewModel.factory(type),
    ),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current

    LaunchedEffect(uiState.errorMessage) {
        val message = uiState.errorMessage ?: return@LaunchedEffect
        // 列表为空时由页面内错误态展示，其余场景用 Toast 提示加载更多失败
        if (uiState.items.isNotEmpty()) {
            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
            viewModel.dismissError()
        }
    }

    MyContentScreen(
        type = type,
        uiState = uiState,
        onBack = onBack,
        onOpenLogin = onOpenLogin,
        onRetry = viewModel::retry,
        onRefresh = viewModel::refresh,
        onLoadMore = viewModel::loadMore,
        onClearHistory = viewModel::clearHistory,
        onRemoveHistory = viewModel::removeHistory,
        onOpenThread = onOpenThread,
        onOpenHistory = onOpenHistory,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MyContentScreen(
    type: ProfileContentType,
    uiState: MyContentUiState,
    onBack: () -> Unit,
    onOpenLogin: () -> Unit,
    onRetry: () -> Unit,
    onRefresh: () -> Unit,
    onLoadMore: () -> Unit,
    onClearHistory: () -> Unit,
    onRemoveHistory: (String) -> Unit,
    onOpenThread: (tid: String, title: String) -> Unit,
    onOpenHistory: (HistoryEntry) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var showClearDialog by remember { mutableStateOf(false) }

    if (showClearDialog) {
        AlertDialog(
            onDismissRequest = { showClearDialog = false },
            title = { Text("清空浏览历史？") },
            text = { Text("将删除本机保存的全部浏览记录，此操作不可恢复。") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showClearDialog = false
                        onClearHistory()
                    },
                ) { Text("清空") }
            },
            dismissButton = {
                TextButton(onClick = { showClearDialog = false }) { Text("取消") }
            },
        )
    }

    Column(modifier = modifier.fillMaxSize()) {
        ContentTopBar(
            type = type,
            count = uiState.items.size,
            canRefresh = !uiState.isLoading && !uiState.isRefreshing,
            onBack = onBack,
            onRefresh = onRefresh,
            onClear = { showClearDialog = true },
        )

        when {
            uiState.authRequired && uiState.items.isEmpty() -> CenteredActionState(
                message = uiState.errorMessage ?: "登录状态已失效，请重新登录",
                actionText = "去登录",
                onAction = onOpenLogin,
            )

            uiState.isLoading -> LoadingState()

            uiState.errorMessage != null && uiState.items.isEmpty() -> CenteredActionState(
                message = uiState.errorMessage,
                actionText = "重试",
                onAction = onRetry,
            )

            uiState.items.isEmpty() -> EmptyState(type.emptyText)

            else -> {
                val listContent: @Composable () -> Unit = {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 10.dp, bottom = 28.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        items(uiState.items, key = { it.key }) { item ->
                            when (item) {
                                is MyContentItem.Thread -> ThreadCard(
                                    item = item.item,
                                    onClick = { onOpenThread(item.item.tid, item.item.title) },
                                )

                                is MyContentItem.Reply -> ReplyCard(
                                    item = item.item,
                                    onClick = {
                                        if (item.item.tid.isBlank()) {
                                            Toast.makeText(context, "原帖不存在或已被删除", Toast.LENGTH_SHORT).show()
                                        } else {
                                            onOpenThread(
                                                item.item.tid,
                                                item.item.title.ifBlank { "帖子详情" },
                                            )
                                        }
                                    },
                                )

                                is MyContentItem.History -> HistoryCard(
                                    entry = item.item,
                                    onClick = { onOpenHistory(item.item) },
                                    onRemove = { onRemoveHistory(item.item.id) },
                                )
                            }
                        }
                        if (type != ProfileContentType.HISTORY) {
                            item(key = "footer") {
                                ListFooter(
                                    isLoadingMore = uiState.isLoadingMore,
                                    hasMore = uiState.hasMore,
                                    onLoadMore = onLoadMore,
                                )
                            }
                        }
                    }
                }
                if (type == ProfileContentType.HISTORY) {
                    listContent()
                } else {
                    PullToRefreshBox(
                        isRefreshing = uiState.isRefreshing,
                        onRefresh = onRefresh,
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        listContent()
                    }
                }
            }
        }
    }
}

@Composable
private fun ContentTopBar(
    type: ProfileContentType,
    count: Int,
    canRefresh: Boolean,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onClear: () -> Unit,
) {
    Surface(color = MaterialTheme.colorScheme.surface, shadowElevation = 1.dp) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 4.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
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
                    text = type.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
                if (type == ProfileContentType.HISTORY && count > 0) {
                    Text(
                        text = "$count 条记录 · 仅保存在本机",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (type == ProfileContentType.HISTORY) {
                if (count > 0) {
                    TextButton(onClick = onClear) { Text("清空") }
                }
            } else {
                IconButton(onClick = onRefresh, enabled = canRefresh) {
                    Icon(
                        imageVector = Icons.Filled.Refresh,
                        contentDescription = "刷新",
                    )
                }
            }
        }
    }
}

@Composable
private fun CenteredActionState(
    message: String,
    actionText: String,
    onAction: () -> Unit,
) {
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(24.dp),
        ) {
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(12.dp))
            Button(onClick = onAction) { Text(actionText) }
        }
    }
}

@Composable
private fun ListFooter(
    isLoadingMore: Boolean,
    hasMore: Boolean,
    onLoadMore: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        when {
            isLoadingMore -> Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                Text(
                    text = "加载中…",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            hasMore -> TextButton(onClick = onLoadMore) { Text("加载更多") }

            else -> Text(
                text = "没有更多了",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 8.dp),
            )
        }
    }
}

@Composable
private fun ThreadCard(
    item: SpaceThreadItem,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 1.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (item.badge.isNotBlank()) {
                        TypeBadge(item.badge)
                        Spacer(Modifier.width(8.dp))
                    }
                    Text(
                        text = item.createdAtText,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (item.summary.isNotBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = item.summary,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = "回复 ${item.replies}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = "推荐 ${item.recommendNum}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            val cover = item.cover
            if (!cover.isNullOrBlank()) {
                Spacer(Modifier.width(10.dp))
                PostCover(url = cover)
            }
        }
    }
}

@Composable
private fun ReplyCard(
    item: SpaceReplyItem,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 1.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TypeBadge("回复")
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = item.formatTime,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (item.title.isNotBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = item.title,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = item.content.ifBlank { "（无文字内容）" },
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "亮了 ${item.lights}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            val cover = item.cover
            if (!cover.isNullOrBlank()) {
                Spacer(Modifier.width(10.dp))
                PostCover(url = cover)
            }
        }
    }
}

@Composable
private fun HistoryCard(
    entry: HistoryEntry,
    onClick: () -> Unit,
    onRemove: () -> Unit,
) {
    val badgeColor = when (entry.type) {
        HistoryType.MATCH -> MaterialTheme.colorScheme.primary
        HistoryType.PLAYER -> MaterialTheme.colorScheme.tertiary
        HistoryType.THREAD -> MaterialTheme.colorScheme.secondary
    }
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 1.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, top = 12.dp, bottom = 12.dp, end = 4.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TypeBadge(entry.type.label, containerColor = badgeColor.copy(alpha = 0.14f), contentColor = badgeColor)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = BrowsingHistoryStore.formatTime(entry.viewedAt),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = entry.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (entry.subtitle.isNotBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = entry.subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            IconButton(
                onClick = onRemove,
                modifier = Modifier.size(36.dp),
            ) {
                Icon(
                    imageVector = Icons.Filled.Close,
                    contentDescription = "删除记录",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@Composable
private fun TypeBadge(
    text: String,
    containerColor: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.primaryContainer,
    contentColor: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.primary,
) {
    Surface(
        shape = RoundedCornerShape(50),
        color = containerColor,
        contentColor = contentColor,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
        )
    }
}

@Composable
private fun PostCover(url: String, modifier: Modifier = Modifier) {
    val bitmap by produceState(
        initialValue = TeamLogoLoader.cached(url),
        key1 = url,
    ) {
        value = if (TeamLogoLoader.cached(url) != null) {
            TeamLogoLoader.cached(url)
        } else {
            runCatching { TeamLogoLoader.load(url) }.getOrNull()
        }
    }
    val image = bitmap
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = modifier
            .width(84.dp)
            .height(62.dp)
            .clip(RoundedCornerShape(10.dp)),
    ) {
        if (image != null) {
            Image(
                bitmap = image.asImageBitmap(),
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
            )
        }
    }
}