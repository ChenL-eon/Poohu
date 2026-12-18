package com.poohu.app.ui.home

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.poohu.app.data.hupu.HupuUrls
import com.poohu.app.data.model.Post
import com.poohu.app.data.model.PostCategory
import com.poohu.app.ui.components.EmptyState
import com.poohu.app.ui.components.InitialAvatar
import com.poohu.app.ui.components.LoadingState
import com.poohu.app.ui.components.SelectableChip
import com.poohu.app.ui.matchdetail.RemoteAvatar
import com.poohu.app.ui.util.formatCount

@Composable
fun HomeRoute(
    onOpenThread: (String, String) -> Unit,
    viewModel: HomeViewModel = viewModel(factory = HomeViewModel.Factory),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    HomeScreen(
        uiState = uiState,
        onCategorySelected = viewModel::selectCategory,
        onRefresh = viewModel::refresh,
        onRetry = viewModel::retry,
        onDismissError = viewModel::dismissError,
        onPostClick = { post -> onOpenThread(post.id.toString(), post.title) },
        onAuthorNeeded = viewModel::requestAuthor,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    uiState: HomeUiState,
    onCategorySelected: (PostCategory?) -> Unit,
    onRefresh: () -> Unit,
    onRetry: () -> Unit,
    onDismissError: () -> Unit,
    onPostClick: (Post) -> Unit,
    onAuthorNeeded: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current

    LaunchedEffect(uiState.errorMessage) {
        val message = uiState.errorMessage
        if (!message.isNullOrBlank() && uiState.posts.isNotEmpty()) {
            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
            onDismissError()
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        HomeHeader(
            selectedCategory = uiState.selectedCategory,
            onSearchClick = {
                Toast.makeText(context, "搜索页待接入", Toast.LENGTH_SHORT).show()
            },
        )
        CategoryRow(
            selected = uiState.selectedCategory,
            onSelected = onCategorySelected,
        )
        PullToRefreshBox(
            isRefreshing = uiState.isRefreshing,
            onRefresh = onRefresh,
            modifier = Modifier.fillMaxSize(),
        ) {
            when {
                uiState.isLoading -> LoadingState()
                uiState.errorMessage != null && uiState.posts.isEmpty() -> HomeErrorState(
                    message = uiState.errorMessage,
                    onRetry = onRetry,
                )
                uiState.posts.isEmpty() -> EmptyState("这个分类下还没有帖子")
                else -> LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 112.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(uiState.posts, key = { it.id }) { post ->
                        if (post.author.isBlank()) {
                            LaunchedEffect(post.id) { onAuthorNeeded(post.id) }
                        }
                        PostCard(
                            post = post,
                            showExcerpt = uiState.showExcerpt,
                            onClick = { onPostClick(post) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HomeErrorState(message: String, onRetry: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(14.dp))
        Button(onClick = onRetry) {
            Text("重试")
        }
    }
}

@Composable
private fun HomeHeader(
    selectedCategory: PostCategory?,
    onSearchClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 6.dp, top = 10.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = selectedCategory?.label ?: "虎扑推荐",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.ExtraBold,
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = if (selectedCategory == null) "全站混合" else "实时",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .background(MaterialTheme.colorScheme.primaryContainer)
                .padding(horizontal = 8.dp, vertical = 3.dp),
        )
        Spacer(Modifier.weight(1f))
        IconButton(onClick = onSearchClick) {
            Icon(
                imageVector = Icons.Filled.Search,
                contentDescription = "搜索",
                tint = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

@Composable
private fun CategoryRow(
    selected: PostCategory?,
    onSelected: (PostCategory?) -> Unit,
) {
    val options = remember { listOf<PostCategory?>(null) + PostCategory.entries }
    LazyRow(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 8.dp),
        contentPadding = PaddingValues(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(options, key = { it?.name ?: "recommend" }) { category ->
            SelectableChip(
                text = category?.label ?: "推荐",
                selected = category == selected,
                onClick = { onSelected(category) },
            )
        }
    }
}

@Composable
private fun PostCard(
    post: Post,
    showExcerpt: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 1.dp,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CategoryTag(
                    text = post.topic.ifBlank { post.category.label },
                    category = post.category,
                )
                if (post.isPinned) {
                    Spacer(Modifier.width(6.dp))
                    TextBadge(text = "置顶", color = MaterialTheme.colorScheme.primary)
                }
                if (post.isHot) {
                    Spacer(Modifier.width(6.dp))
                    TextBadge(text = "热", color = Color(0xFFF08C00))
                }
                Spacer(Modifier.weight(1f))
                if (post.publishedAt.isNotBlank()) {
                    Text(
                        text = post.publishedAt,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Spacer(Modifier.height(8.dp))

            Text(
                text = post.title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )

            if (showExcerpt && post.excerpt.isNotBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = post.excerpt,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Spacer(Modifier.height(12.dp))

            Row(verticalAlignment = Alignment.CenterVertically) {
                val displayAuthor = post.author.ifBlank { "虎扑社区" }
                if (post.avatar.isNotBlank()) {
                    RemoteAvatar(
                        url = HupuUrls.imageUrl(post.avatar),
                        name = displayAuthor,
                        size = 20.dp,
                    )
                } else {
                    InitialAvatar(name = displayAuthor, size = 20.dp)
                }
                Spacer(Modifier.width(6.dp))
                Text(
                    text = displayAuthor,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (post.views > 0) {
                    MetaText("浏览 ${formatCount(post.views)}")
                    Spacer(Modifier.width(10.dp))
                }
                MetaText("回复 ${formatCount(post.replies)}")
                Spacer(Modifier.width(10.dp))
                Icon(
                    imageVector = Icons.Filled.ThumbUp,
                    contentDescription = null,
                    modifier = Modifier.size(13.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.width(3.dp))
                MetaText(formatCount(post.likes))
            }
        }
    }
}

@Composable
private fun CategoryTag(text: String, category: PostCategory) {
    val color = when (category) {
        PostCategory.WALKING_STREET -> Color(0xFFE23B2E)
        PostCategory.BASKETBALL -> Color(0xFFF08C00)
        PostCategory.FOOTBALL -> Color(0xFF1E88E5)
        PostCategory.GEAR -> Color(0xFF2E9E5B)
    }
    Text(
        text = text,
        color = color,
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier
            .clip(RoundedCornerShape(4.dp))
            .background(color.copy(alpha = 0.14f))
            .padding(horizontal = 6.dp, vertical = 2.dp),
    )
}

@Composable
private fun TextBadge(text: String, color: Color) {
    Text(
        text = text,
        color = color,
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.Bold,
        modifier = Modifier
            .clip(RoundedCornerShape(4.dp))
            .background(color.copy(alpha = 0.14f))
            .padding(horizontal = 6.dp, vertical = 2.dp),
    )
}

@Composable
private fun MetaText(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}