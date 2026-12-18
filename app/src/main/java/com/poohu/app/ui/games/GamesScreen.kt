package com.poohu.app.ui.games

import android.widget.Toast
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.produceState
import com.poohu.app.ui.components.TeamLogoLoader
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.poohu.app.data.model.Match
import com.poohu.app.data.model.MatchStatus
import com.poohu.app.data.model.Sport
import com.poohu.app.data.model.Team
import com.poohu.app.ui.components.EmptyState
import com.poohu.app.ui.components.LoadingState
import com.poohu.app.ui.components.SelectableChip
import kotlinx.coroutines.launch
import java.time.LocalDate

@Composable
fun GamesRoute(
    onOpenDetail: (Match) -> Unit,
    pendingFilter: GamesFilter? = null,
    onFilterConsumed: () -> Unit = {},
    viewModel: GamesViewModel = viewModel(factory = GamesViewModel.Factory),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    LaunchedEffect(pendingFilter) {
        val filter = pendingFilter ?: return@LaunchedEffect
        viewModel.applyFilter(filter)
        onFilterConsumed()
    }
    LaunchedEffect(uiState.errorMessage) {
        val message = uiState.errorMessage ?: return@LaunchedEffect
        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
        viewModel.dismissError()
    }
    GamesScreen(
        uiState = uiState,
        onSportSelected = viewModel::selectSport,
        onCompetitionSelected = viewModel::selectCompetition,
        onMatchClick = { match ->
            match.detailUrl?.takeIf { it.isNotBlank() }?.let { onOpenDetail(match) }
        },
        onRefresh = viewModel::refresh,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GamesScreen(
    uiState: GamesUiState,
    onSportSelected: (Sport?) -> Unit,
    onCompetitionSelected: (String?) -> Unit,
    onMatchClick: (Match) -> Unit,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val today = remember { LocalDate.now() }
    val dateText = remember(today) { "${today.monthValue}月${today.dayOfMonth}日 · 虎扑赛程" }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    // 仅首次进入 / 切换筛选后定位到「今天」；从详情返回时保留原来的滚动位置
    val filterKey = "${uiState.selectedSport?.name.orEmpty()}|${uiState.selectedCompetition.orEmpty()}|${uiState.anchorRequestId}"
    var anchoredFilterKey by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(uiState.sections, filterKey) {
        if (uiState.sections.isNotEmpty() && anchoredFilterKey != filterKey) {
            anchoredFilterKey = filterKey
            val anchorIndex = anchorSectionItemIndex(uiState.sections)
            if (anchorIndex >= 0) listState.scrollToItem(anchorIndex)
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 6.dp),
        ) {
            Text(
                text = "比赛",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.ExtraBold,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = dateText,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        SportRow(selected = uiState.selectedSport, onSelected = onSportSelected)

        if (uiState.competitions.isNotEmpty()) {
            LeagueRow(
                competitions = uiState.competitions,
                selected = uiState.selectedCompetition,
                onSelected = onCompetitionSelected,
            )
        }

        if (uiState.isDemoData) {
            DemoDataBanner(
                modifier = Modifier.padding(start = 14.dp, end = 14.dp, bottom = 8.dp),
            )
        }

        Box(modifier = Modifier.fillMaxSize()) {
            PullToRefreshBox(
                isRefreshing = uiState.isRefreshing,
                onRefresh = onRefresh,
                modifier = Modifier.fillMaxSize(),
            ) {
                when {
                    uiState.isLoading -> LoadingState()
                    uiState.sections.isEmpty() -> EmptyState("暂时没有比赛")
                    else -> LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 112.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        uiState.sections.forEach { section ->
                            item(key = "header-${section.title}") {
                                SectionHeader(title = section.title, count = section.matches.size)
                            }
                            items(
                                count = section.matches.size,
                                key = { index -> section.matches[index].id },
                            ) { index ->
                                MatchCard(
                                    match = section.matches[index],
                                    onClick = { onMatchClick(section.matches[index]) },
                                )
                            }
                        }
                    }
                }
            }

            if (!uiState.isLoading && uiState.sections.isNotEmpty()) {
                TodayLocateButton(
                    onClick = {
                        val itemIndex = todaySectionItemIndex(uiState.sections)
                        if (itemIndex < 0) {
                            Toast.makeText(context, "今天暂无赛程", Toast.LENGTH_SHORT).show()
                        } else {
                            scope.launch { listState.animateScrollToItem(itemIndex) }
                        }
                    },
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = 16.dp, bottom = 88.dp),
                )
            }
        }
    }
}

@Composable
private fun TodayLocateButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    val iconColor = MaterialTheme.colorScheme.primary
    Surface(
        onClick = onClick,
        modifier = modifier.size(48.dp),
        shape = CircleShape,
        color = Color.White,
        contentColor = iconColor,
        shadowElevation = 6.dp,
    ) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Canvas(modifier = Modifier.size(22.dp)) {
            val centerPoint = center
            val strokeWidth = 2.dp.toPx()
            val minSize = size.minDimension
            val circleRadius = minSize * 0.16f
            val tickStart = minSize * 0.3f
            val tickEnd = minSize * 0.46f

            drawCircle(
                color = iconColor,
                radius = circleRadius,
                center = centerPoint,
                style = Stroke(width = strokeWidth),
            )
            val directions = listOf(
                Offset(0f, -1f),
                Offset(0f, 1f),
                Offset(-1f, 0f),
                Offset(1f, 0f),
            )
            directions.forEach { direction ->
                drawLine(
                    color = iconColor,
                    start = Offset(
                        centerPoint.x + direction.x * tickStart,
                        centerPoint.y + direction.y * tickStart,
                    ),
                    end = Offset(
                        centerPoint.x + direction.x * tickEnd,
                        centerPoint.y + direction.y * tickEnd,
                    ),
                    strokeWidth = strokeWidth,
                    cap = StrokeCap.Round,
                )
            }
            }
        }
    }
}

@Composable
private fun SportRow(
    selected: Sport?,
    onSelected: (Sport?) -> Unit,
) {
    val options = remember { listOf<Sport?>(null) + Sport.entries }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp)
            .padding(bottom = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        options.forEach { sport ->
            SelectableChip(
                text = sport?.label ?: "全部",
                selected = sport == selected,
                onClick = { onSelected(sport) },
            )
        }
    }
}

/** 「今天」分组在 LazyColumn 中的 item 下标（每个分组包含 1 个标题 + N 张卡片）。 */
private fun todaySectionItemIndex(sections: List<MatchSection>): Int {
    val sectionIndex = sections.indexOfFirst {
        it.title == "今天" || it.title.startsWith("今天 ·")
    }
    if (sectionIndex < 0) return -1
    return sectionItemIndex(sections, sectionIndex)
}

/** 首页跳入时优先定位今天；今天没有比赛时定位到最近一场未开始的比赛，再不行停留在列表末尾。 */
private fun anchorSectionItemIndex(sections: List<MatchSection>): Int {
    val todayIndex = sections.indexOfFirst {
        it.title == "今天" || it.title.startsWith("今天 ·")
    }
    val targetIndex = when {
        todayIndex >= 0 -> todayIndex
        else -> sections.indexOfFirst { section ->
            section.matches.any { it.status == MatchStatus.UPCOMING }
        }.takeIf { it >= 0 } ?: sections.lastIndex
    }
    if (targetIndex !in sections.indices) return -1
    return sectionItemIndex(sections, targetIndex)
}

private fun sectionItemIndex(sections: List<MatchSection>, sectionIndex: Int): Int {
    var itemIndex = 0
    repeat(sectionIndex) { index ->
        itemIndex += 1 + sections[index].matches.size
    }
    return itemIndex
}

@Composable
private fun LeagueRow(
    competitions: List<String>,
    selected: String?,
    onSelected: (String?) -> Unit,
) {
    LazyRow(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 8.dp),
        contentPadding = PaddingValues(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item(key = "competition-all") {
            SelectableChip(
                text = "全部赛事",
                selected = selected == null,
                onClick = { onSelected(null) },
            )
        }
        items(
            count = competitions.size,
            key = { index -> "competition-${competitions[index]}" },
        ) { index ->
            val competition = competitions[index]
            SelectableChip(
                text = competition,
                selected = selected == competition,
                onClick = { onSelected(competition) },
            )
        }
    }
}

@Composable
private fun DemoDataBanner(modifier: Modifier = Modifier) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.secondaryContainer,
        modifier = modifier.fillMaxWidth(),
    ) {
        Text(
            text = "真实赛程暂不可用，当前显示演示数据；下拉可重试",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSecondaryContainer,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
        )
    }
}

@Composable
private fun SectionHeader(title: String, count: Int) {
    val accent = if (title == "进行中") MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 6.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .width(3.dp)
                .height(14.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(accent),
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = "$count 场",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun MatchCard(match: Match, onClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 1.dp,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(
                enabled = !match.detailUrl.isNullOrBlank(),
                onClick = onClick,
            ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                LeagueTag(match.league)
                Spacer(Modifier.width(8.dp))
                StatusLabel(match.status)
                Spacer(Modifier.weight(1f))
                Text(
                    text = topRightText(match),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Spacer(Modifier.height(14.dp))

            Row(verticalAlignment = Alignment.CenterVertically) {
                TeamSide(team = match.home, alignEnd = false, modifier = Modifier.weight(1f))
                ScoreBlock(match)
                TeamSide(team = match.away, alignEnd = true, modifier = Modifier.weight(1f))
            }

            if (!match.venue.isNullOrBlank()) {
                Spacer(Modifier.height(10.dp))
                Text(
                    text = match.venue,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            if (!match.detailUrl.isNullOrBlank()) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "查看比赛详情 ›",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    textAlign = TextAlign.End,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

private fun topRightText(match: Match): String = when (match.status) {
    MatchStatus.LIVE -> match.phase.orEmpty()
    MatchStatus.UPCOMING, MatchStatus.FINISHED -> match.dateLabel
}

@Composable
private fun LeagueTag(league: String) {
    Text(
        text = league,
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier
            .clip(RoundedCornerShape(4.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(horizontal = 6.dp, vertical = 2.dp),
    )
}

@Composable
private fun StatusLabel(status: MatchStatus) {
    val color = if (status == MatchStatus.LIVE) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (status == MatchStatus.LIVE) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(color),
            )
            Spacer(Modifier.width(4.dp))
        }
        Text(
            text = status.label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = if (status == MatchStatus.LIVE) FontWeight.Bold else FontWeight.Normal,
            color = color,
        )
    }
}

@Composable
private fun TeamSide(
    team: Team,
    alignEnd: Boolean,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = if (alignEnd) Arrangement.End else Arrangement.Start,
    ) {
        if (alignEnd) {
            TeamName(team.name, textAlign = TextAlign.End)
            Spacer(Modifier.width(8.dp))
            TeamBadge(team)
        } else {
            TeamBadge(team)
            Spacer(Modifier.width(8.dp))
            TeamName(team.name, textAlign = TextAlign.Start)
        }
    }
}

@Composable
private fun TeamName(name: String, textAlign: TextAlign) {
    Text(
        text = name,
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        textAlign = textAlign,
    )
}

@Composable
private fun TeamBadge(team: Team) {
    val logoUrl = team.logoUrl
    if (logoUrl.isNullOrBlank()) {
        FallbackTeamBadge(team)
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
            modifier = Modifier.size(38.dp),
        )
    } else {
        FallbackTeamBadge(team)
    }
}

@Composable
private fun FallbackTeamBadge(team: Team) {
    Box(
        modifier = Modifier
            .size(32.dp)
            .clip(CircleShape)
            .background(Color(team.colorArgb)),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = team.abbr,
            color = Color.White,
            fontSize = 9.sp,
            fontWeight = FontWeight.Bold,
        )
    }
}

@Composable
private fun ScoreBlock(match: Match) {
    val homeScore = match.homeScore
    val awayScore = match.awayScore
    Column(
        modifier = Modifier.width(92.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (homeScore == null || awayScore == null) {
            Text(
                text = "VS",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = match.startTime,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary,
            )
        } else {
            val finished = match.status == MatchStatus.FINISHED
            Text(
                text = "$homeScore : $awayScore",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.ExtraBold,
                color = if (finished) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}