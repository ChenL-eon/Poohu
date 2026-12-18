package com.poohu.app.ui.home

import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.poohu.app.data.hupu.HupuScheduleParser
import com.poohu.app.data.hupu.HupuUrls
import com.poohu.app.data.model.HomeTab
import com.poohu.app.data.model.Match
import com.poohu.app.data.model.MatchStatus
import com.poohu.app.data.model.Post
import com.poohu.app.data.model.PostCategory
import com.poohu.app.data.model.Team
import com.poohu.app.ui.components.EmptyState
import com.poohu.app.ui.components.InitialAvatar
import com.poohu.app.ui.components.LoadingState
import com.poohu.app.ui.components.RemoteThumbnail
import com.poohu.app.ui.components.SelectableChip
import com.poohu.app.ui.components.TeamLogoLoader
import com.poohu.app.ui.matchdetail.RemoteAvatar
import com.poohu.app.ui.util.formatCount
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.collectLatest
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.abs

@Composable
fun HomeRoute(
    onOpenThread: (String, String) -> Unit,
    onOpenMatch: (Match) -> Unit,
    homeActionEvents: SharedFlow<Unit>,
    viewModel: HomeViewModel = viewModel(factory = HomeViewModel.Factory),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    HomeScreen(
        uiState = uiState,
        homeActionEvents = homeActionEvents,
        onTabSelected = viewModel::selectTab,
        onMoveTab = viewModel::moveTab,
        onToggleTabVisible = viewModel::setTabVisible,
        onResetTabs = viewModel::resetTabs,
        onRefresh = viewModel::refresh,
        onLoadMore = viewModel::loadMore,
        onRetry = viewModel::retry,
        onDismissError = viewModel::dismissError,
        onPostClick = { post -> onOpenThread(post.id.toString(), post.title) },
        onAuthorNeeded = viewModel::requestAuthor,
        onMatchClick = onOpenMatch,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    uiState: HomeUiState,
    homeActionEvents: SharedFlow<Unit>,
    onTabSelected: (HomeTab) -> Unit,
    onMoveTab: (HomeTab, Int) -> Unit,
    onToggleTabVisible: (HomeTab, Boolean) -> Unit,
    onResetTabs: () -> Unit,
    onRefresh: () -> Unit,
    onLoadMore: () -> Unit,
    onRetry: () -> Unit,
    onDismissError: () -> Unit,
    onPostClick: (Post) -> Unit,
    onAuthorNeeded: (Long) -> Unit,
    onMatchClick: (Match) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var showTagEditor by rememberSaveable { mutableStateOf(false) }
    val listState = rememberLazyListState()
    var lastTab by remember { mutableStateOf(uiState.selectedTab) }

    LaunchedEffect(uiState.selectedTab) {
        if (lastTab != uiState.selectedTab) {
            listState.scrollToItem(0)
            lastTab = uiState.selectedTab
        }
    }

    // 双击底部「首页」：在顶部时刷新当前标签，不在顶部时先回到顶部
    LaunchedEffect(homeActionEvents) {
        homeActionEvents.collectLatest {
            if (listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset == 0) {
                onRefresh()
            } else {
                listState.animateScrollToItem(0)
            }
        }
    }

    LaunchedEffect(uiState.errorMessage) {
        val message = uiState.errorMessage
        if (!message.isNullOrBlank() && uiState.posts.isNotEmpty()) {
            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
            onDismissError()
        }
    }

    // 快到底部时自动追加下一批
    val nearBottom by remember(listState) {
        derivedStateOf {
            val layout = listState.layoutInfo
            val lastVisible = layout.visibleItemsInfo.lastOrNull()?.index ?: -1
            layout.totalItemsCount > 0 && lastVisible >= layout.totalItemsCount - 3
        }
    }
    LaunchedEffect(nearBottom, uiState.canLoadMore) {
        if (nearBottom && uiState.canLoadMore) onLoadMore()
    }

    Column(modifier = modifier.fillMaxSize()) {
        HomeHeader(
            selectedTab = uiState.selectedTab,
            onEditTagsClick = { showTagEditor = true },
            onSearchClick = {
                Toast.makeText(context, "搜索页待接入", Toast.LENGTH_SHORT).show()
            },
        )
        TabRow(
            tabs = uiState.visibleTabs,
            selected = uiState.selectedTab,
            onSelected = onTabSelected,
        )
        PullToRefreshBox(
            isRefreshing = uiState.isRefreshing,
            onRefresh = onRefresh,
            modifier = Modifier.fillMaxSize(),
        ) {
            when {
                uiState.isLoading -> LoadingState()
                uiState.selectedTab.hasMatchSection -> HomeContentList(
                    uiState = uiState,
                    listState = listState,
                    onPostClick = onPostClick,
                    onAuthorNeeded = onAuthorNeeded,
                    onMatchClick = onMatchClick,
                    onRetry = onRetry,
                )
                uiState.errorMessage != null && uiState.posts.isEmpty() -> HomeErrorState(
                    message = uiState.errorMessage,
                    onRetry = onRetry,
                )
                uiState.posts.isEmpty() -> EmptyState("这个分类下还没有帖子")
                else -> HomeContentList(
                    uiState = uiState,
                    listState = listState,
                    onPostClick = onPostClick,
                    onAuthorNeeded = onAuthorNeeded,
                    onMatchClick = onMatchClick,
                    onRetry = onRetry,
                )
            }
        }
    }

    if (showTagEditor) {
        HomeTagEditorSheet(
            order = uiState.tabOrder,
            hidden = uiState.hiddenTabs,
            onMove = onMoveTab,
            onToggleVisible = onToggleTabVisible,
            onReset = onResetTabs,
            onDismiss = { showTagEditor = false },
        )
    }
}

@Composable
private fun HomeContentList(
    uiState: HomeUiState,
    listState: LazyListState,
    onPostClick: (Post) -> Unit,
    onAuthorNeeded: (Long) -> Unit,
    onMatchClick: (Match) -> Unit,
    onRetry: () -> Unit,
) {
    val tab = uiState.selectedTab
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 112.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (tab.hasMatchSection) {
            item(key = "match_section") {
                HomeMatchSection(
                    tab = tab,
                    matches = uiState.matches,
                    errorMessage = uiState.matchesError,
                    onMatchClick = onMatchClick,
                )
            }
            item(key = "news_header") {
                SectionTitleRow(text = "${tab.label} 资讯")
            }
        }
        if (uiState.posts.isEmpty()) {
            item(key = "feed_state") {
                if (uiState.errorMessage != null) {
                    InlineErrorBox(message = uiState.errorMessage, onRetry = onRetry)
                } else {
                    Text(
                        text = "暂时没有相关资讯",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 36.dp),
                    )
                }
            }
        } else {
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
            if (uiState.isLoadingMore) {
                item(key = "load_more") {
                    Text(
                        text = "加载更多…",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 14.dp),
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }
}

private data class HomeMatchDay(
    val epochDay: Long,
    val label: String,
    val matches: List<Match>,
)

/** 按自然日给赛程分组（含往期、今天与未来），组内按开赛时间排序。 */
private fun buildHomeMatchDays(matches: List<Match>, today: LocalDate): List<HomeMatchDay> {
    if (matches.isEmpty()) return emptyList()
    val zone = ZoneId.systemDefault()
    val grouped = LinkedHashMap<Long, MutableList<Match>>()
    matches.forEach { match ->
        val epochDay = if (match.startTimeMillis > 0L) {
            Instant.ofEpochMilli(match.startTimeMillis).atZone(zone).toLocalDate().toEpochDay()
        } else {
            Long.MIN_VALUE
        }
        grouped.getOrPut(epochDay) { mutableListOf() }.add(match)
    }
    return grouped.map { (epochDay, list) ->
        val label = if (epochDay == Long.MIN_VALUE) {
            "日期待定"
        } else {
            HupuScheduleParser.formatDateLabel(LocalDate.ofEpochDay(epochDay), today)
        }
        HomeMatchDay(
            epochDay = epochDay,
            label = label,
            matches = list.sortedBy { it.startTimeMillis },
        )
    }.sortedBy { it.epochDay }
}

@Composable
private fun HomeMatchSection(
    tab: HomeTab,
    matches: List<Match>,
    errorMessage: String?,
    onMatchClick: (Match) -> Unit,
) {
    val today = remember { LocalDate.now() }
    val todayEpochDay = today.toEpochDay()
    val days = remember(matches) { buildHomeMatchDays(matches, today) }
    // 默认定位到今天；今天没有比赛时退到最接近今天的日期
    var selectedEpochDay by rememberSaveable(tab) { mutableStateOf(todayEpochDay) }
    val selectedDay = days.firstOrNull { it.epochDay == selectedEpochDay }
        ?: days.minByOrNull { day ->
            if (day.epochDay == Long.MIN_VALUE) Long.MAX_VALUE else abs(day.epochDay - selectedEpochDay)
        }
    val todayExists = days.any { it.epochDay == todayEpochDay }
    val dateListState = rememberLazyListState()
    val selectedIndex = days.indexOfFirst { it.epochDay == selectedDay?.epochDay }
    LaunchedEffect(tab, days.isNotEmpty()) {
        if (selectedIndex > 0) {
            dateListState.scrollToItem((selectedIndex - 1).coerceAtLeast(0))
        }
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SectionTitleRow(text = "${tab.label} 赛程")
            Spacer(Modifier.weight(1f))
            if (todayExists && selectedDay != null && selectedDay.epochDay != todayEpochDay) {
                Text(
                    text = "回到今天",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .clickable { selectedEpochDay = todayEpochDay }
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        when {
            errorMessage != null && matches.isEmpty() -> MatchHintBox(errorMessage)
            selectedDay == null -> MatchHintBox("暂无${tab.label}赛程")
            else -> {
                LazyRow(
                    state = dateListState,
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(days, key = { it.epochDay }) { day ->
                        SelectableChip(
                            text = day.label,
                            selected = day.epochDay == selectedDay.epochDay,
                            onClick = { selectedEpochDay = day.epochDay },
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                LazyRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(selectedDay.matches, key = { it.id }) { match ->
                        HomeMatchCard(match = match, onClick = { onMatchClick(match) })
                    }
                }
            }
        }
    }
}

@Composable
private fun MatchHintBox(text: String) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 18.dp),
        )
    }
}

@Composable
private fun SectionTitleRow(text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(width = 3.dp, height = 15.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(MaterialTheme.colorScheme.primary),
        )
        Spacer(Modifier.width(7.dp))
        Text(
            text = text,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
        )
    }
}

@Composable
private fun HomeMatchCard(match: Match, onClick: () -> Unit) {
    val hasDetail = !match.detailUrl.isNullOrBlank()
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 1.dp,
        modifier = Modifier
            .width(196.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(enabled = hasDetail, onClick = onClick),
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = match.league,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(6.dp))
                val statusText = when (match.status) {
                    MatchStatus.LIVE -> match.phase?.takeIf { it.isNotBlank() } ?: "进行中"
                    MatchStatus.UPCOMING -> "未开始"
                    MatchStatus.FINISHED -> "已结束"
                }
                Text(
                    text = statusText,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = if (match.status == MatchStatus.LIVE) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    maxLines = 1,
                )
            }
            Spacer(Modifier.height(10.dp))
            HomeMatchTeamRow(
                team = match.home,
                score = match.homeScore,
                highlight = match.awayScore?.let { match.homeScore != null && match.homeScore > it } ?: false,
            )
            Spacer(Modifier.height(8.dp))
            HomeMatchTeamRow(
                team = match.away,
                score = match.awayScore,
                highlight = match.homeScore?.let { match.awayScore != null && match.awayScore > it } ?: false,
            )
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = when {
                        match.status == MatchStatus.UPCOMING -> "${match.startTime} 开赛".trim()
                        match.startTime.isNotBlank() -> "开赛 ${match.startTime}"
                        else -> "比赛结束"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = if (match.status == MatchStatus.UPCOMING) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    fontWeight = if (match.status == MatchStatus.UPCOMING) FontWeight.SemiBold else FontWeight.Normal,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (hasDetail) {
                    Text(
                        text = "去评分 ›",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
private fun HomeMatchTeamRow(team: Team, score: Int?, highlight: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        HomeTeamBadge(team)
        Spacer(Modifier.width(6.dp))
        Text(
            text = team.name,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (highlight) FontWeight.Bold else FontWeight.Normal,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (score != null) {
            Spacer(Modifier.width(6.dp))
            Text(
                text = score.toString(),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = if (highlight) FontWeight.ExtraBold else FontWeight.SemiBold,
            )
        }
    }
}

@Composable
private fun HomeTeamBadge(team: Team) {
    val logoUrl = team.logoUrl
    if (logoUrl.isNullOrBlank()) {
        HomeFallbackTeamBadge(team)
        return
    }
    val cached = remember(logoUrl) { TeamLogoLoader.cached(logoUrl) }
    val logo by produceState(initialValue = cached, key1 = logoUrl) {
        if (value == null) value = TeamLogoLoader.load(logoUrl)
    }
    val bitmap = logo
    if (bitmap != null) {
        Image(
            bitmap = bitmap.asImageBitmap(),
            contentDescription = team.name,
            contentScale = ContentScale.Fit,
            modifier = Modifier.size(24.dp),
        )
    } else {
        HomeFallbackTeamBadge(team)
    }
}

@Composable
private fun HomeFallbackTeamBadge(team: Team) {
    Box(
        modifier = Modifier
            .size(24.dp)
            .clip(CircleShape)
            .background(Color(team.colorArgb)),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = team.abbr,
            color = Color.White,
            fontSize = 8.sp,
            fontWeight = FontWeight.Bold,
        )
    }
}

@Composable
private fun InlineErrorBox(message: String, onRetry: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onRetry) {
                Text("重试")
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
    selectedTab: HomeTab,
    onEditTagsClick: () -> Unit,
    onSearchClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 6.dp, top = 10.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = if (selectedTab == HomeTab.RECOMMEND) "虎扑推荐" else selectedTab.label,
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.ExtraBold,
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = when {
                selectedTab == HomeTab.RECOMMEND -> "全站混合"
                selectedTab.hasMatchSection -> "赛程 · 资讯"
                else -> "实时"
            },
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .background(MaterialTheme.colorScheme.primaryContainer)
                .padding(horizontal = 8.dp, vertical = 3.dp),
        )
        Spacer(Modifier.weight(1f))
        IconButton(onClick = onEditTagsClick) {
            Icon(
                imageVector = Icons.Filled.Edit,
                contentDescription = "管理首页标签",
                tint = MaterialTheme.colorScheme.onSurface,
            )
        }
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
private fun TabRow(
    tabs: List<HomeTab>,
    selected: HomeTab,
    onSelected: (HomeTab) -> Unit,
) {
    LazyRow(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 8.dp),
        contentPadding = PaddingValues(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(tabs, key = { it.id }) { tab ->
            SelectableChip(
                text = tab.label,
                selected = tab == selected,
                onClick = { onSelected(tab) },
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HomeTagEditorSheet(
    order: List<HomeTab>,
    hidden: Set<HomeTab>,
    onMove: (HomeTab, Int) -> Unit,
    onToggleVisible: (HomeTab, Boolean) -> Unit,
    onReset: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val visibleCount = order.count { it !in hidden }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 28.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "管理首页标签",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = onReset) {
                    Text("恢复默认")
                }
            }
            Text(
                text = "上下调整顺序，开关控制显示或隐藏（至少保留一个）",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(10.dp))
            order.forEachIndexed { index, tab ->
                val visible = tab !in hidden
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 12.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = tab.label,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = if (visible) FontWeight.SemiBold else FontWeight.Normal,
                                color = if (visible) {
                                    MaterialTheme.colorScheme.onSurface
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                            )
                            if (!visible) {
                                Text(
                                    text = "已隐藏",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        IconButton(
                            onClick = { onMove(tab, -1) },
                            enabled = index > 0,
                            modifier = Modifier.size(36.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.KeyboardArrowUp,
                                contentDescription = "上移${tab.label}",
                            )
                        }
                        IconButton(
                            onClick = { onMove(tab, 1) },
                            enabled = index < order.lastIndex,
                            modifier = Modifier.size(36.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.KeyboardArrowDown,
                                contentDescription = "下移${tab.label}",
                            )
                        }
                        Switch(
                            checked = visible,
                            onCheckedChange = { onToggleVisible(tab, it) },
                            enabled = !(visible && visibleCount <= 1),
                        )
                    }
                }
            }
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

            val cover = HupuUrls.imageUrl(post.cover)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top,
            ) {
                Column(modifier = Modifier.weight(1f)) {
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
                }
                // 有图帖子右侧展示 4:3 缩略图，位置与虎扑列表一致
                if (!cover.isNullOrBlank()) {
                    Spacer(Modifier.width(10.dp))
                    RemoteThumbnail(
                        url = cover,
                        modifier = Modifier
                            .width(104.dp)
                            .height(78.dp),
                        contentDescription = post.title,
                    )
                }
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