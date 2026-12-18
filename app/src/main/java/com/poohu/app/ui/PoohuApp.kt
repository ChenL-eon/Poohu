package com.poohu.app.ui

import android.os.SystemClock
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.poohu.app.PoohuApplication
import com.poohu.app.data.model.HistoryEntry
import com.poohu.app.data.model.HistoryType
import com.poohu.app.data.model.HomeTab
import com.poohu.app.data.model.Match
import com.poohu.app.ui.about.AboutRoute
import com.poohu.app.ui.games.GamesFilter
import com.poohu.app.ui.games.GamesRoute
import com.poohu.app.ui.games.GamesViewModel
import com.poohu.app.ui.home.HomeRoute
import com.poohu.app.ui.login.LoginRoute
import com.poohu.app.ui.matchdetail.MatchDetailRoute
import com.poohu.app.ui.matchdetail.PlayerRatingRoute
import com.poohu.app.ui.navigation.PoohuRoutes
import com.poohu.app.ui.navigation.TopLevelDestination
import com.poohu.app.ui.profile.MyContentRoute
import com.poohu.app.ui.profile.ProfileContentType
import com.poohu.app.ui.profile.ProfileRoute
import com.poohu.app.ui.settings.SettingsRoute
import com.poohu.app.ui.thread.ThreadDetailRoute
import kotlinx.coroutines.flow.MutableSharedFlow

/**
 * 应用根界面：Scaffold + 底部导航 + NavHost。
 * 每个一级页面是一个独立路由，切换时通过 saveState/restoreState 保留各自的滚动位置和状态。
 * 二级页面（如设置、关于）不显示底部导航，只保留返回。
 */
@Composable
fun PoohuApp() {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    val isTopLevel = currentRoute == null ||
        TopLevelDestination.entries.any { it.route == currentRoute }

    val context = LocalContext.current
    val historyStore = remember(context) {
        (context.applicationContext as PoohuApplication).container.historyStore
    }

    fun openThread(tid: String, title: String) {
        if (tid.isBlank()) return
        historyStore.record(
            HistoryEntry(
                id = "thread:$tid",
                type = HistoryType.THREAD,
                title = title.ifBlank { "帖子详情" },
                subtitle = "虎扑帖子",
                target = tid,
                viewedAt = System.currentTimeMillis(),
            ),
        )
        navController.navigate(PoohuRoutes.threadDetail(tid, title.ifBlank { "帖子详情" }))
    }

    fun openMatch(match: Match) {
        val url = match.detailUrl.orEmpty()
        if (url.isBlank()) return
        historyStore.record(
            HistoryEntry(
                id = "match:$url",
                type = HistoryType.MATCH,
                title = "${match.home.name} vs ${match.away.name}",
                subtitle = listOf(
                    match.league,
                    match.dateLabel,
                    match.startTime,
                    match.status.label,
                ).filter { it.isNotBlank() }.joinToString(" · "),
                target = url,
                viewedAt = System.currentTimeMillis(),
            ),
        )
        navController.navigate(PoohuRoutes.matchDetail(url))
    }

    fun openHistoryEntry(entry: HistoryEntry) {
        when (entry.type) {
            HistoryType.MATCH -> if (entry.target.isNotBlank()) {
                navController.navigate(PoohuRoutes.matchDetail(entry.target))
            }

            HistoryType.PLAYER -> if (entry.target.isNotBlank() && entry.secondary.isNotBlank()) {
                navController.navigate(
                    PoohuRoutes.ratingDetail(
                        outBizType = entry.target,
                        outBizNo = entry.secondary,
                        name = entry.tertiary.ifBlank { entry.title },
                    ),
                )
            }

            HistoryType.THREAD -> openThread(entry.target, entry.title)
        }
    }

    val openThreadCallback: (String, String) -> Unit = { tid, title -> openThread(tid, title) }
    val openMatchCallback: (Match) -> Unit = { match -> openMatch(match) }
    val openHistoryCallback: (HistoryEntry) -> Unit = { entry -> openHistoryEntry(entry) }
    val homeActionEvents = remember { MutableSharedFlow<Unit>(extraBufferCapacity = 1) }
    var lastHomeTapAt by remember { mutableStateOf(0L) }
    var pendingGamesFilter by remember { mutableStateOf<GamesFilter?>(null) }

    fun navigateTopLevel(destination: TopLevelDestination) {
        navController.navigate(destination.route) {
            // 始终回到起始页再切 tab，避免返回栈无限堆叠
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
    ) { innerPadding ->
        Box(modifier = Modifier.fillMaxSize()) {
            NavHost(
                navController = navController,
                startDestination = TopLevelDestination.HOME.route,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                // 一级页面左右滑动切换，二级页面右侧推入、返回时反向退出；
                // 新旧页面整屏错开、不同时叠加，避免透明背景下出现残影
                enterTransition = { pageEnterTransition() },
                exitTransition = { pageExitTransition() },
                popEnterTransition = {
                    slideInHorizontally(
                        animationSpec = tween(PAGE_DURATION_MS, easing = FastOutSlowInEasing),
                    ) { fullWidth -> -fullWidth }
                },
                popExitTransition = {
                    slideOutHorizontally(
                        animationSpec = tween(PAGE_DURATION_MS, easing = FastOutSlowInEasing),
                    ) { fullWidth -> fullWidth }
                },
            ) {
            composable(TopLevelDestination.HOME.route) {
                HomeRoute(
                    onOpenThread = openThreadCallback,
                    onOpenMatch = openMatchCallback,
                    onMoreMatches = { tab: HomeTab ->
                        GamesViewModel.forHomeTab(tab)?.let { filter ->
                            pendingGamesFilter = filter
                            navigateTopLevel(TopLevelDestination.GAMES)
                        }
                    },
                    homeActionEvents = homeActionEvents,
                )
            }
            composable(
                route = TopLevelDestination.GAMES.route,
            ) {
                GamesRoute(
                    onOpenDetail = openMatchCallback,
                    pendingFilter = pendingGamesFilter,
                    onFilterConsumed = { pendingGamesFilter = null },
                )
            }
            composable(
                route = PoohuRoutes.MATCH_DETAIL,
                arguments = listOf(
                    navArgument("url") {
                        type = NavType.StringType
                        defaultValue = ""
                    },
                ),
            ) { entry ->
                MatchDetailRoute(
                    url = entry.arguments?.getString("url").orEmpty(),
                    onBack = { navController.popBackStack() },
                    onOpenPlayer = { target ->
                        historyStore.record(
                            HistoryEntry(
                                id = "player:${target.outBizType}:${target.outBizNo}",
                                type = HistoryType.PLAYER,
                                title = target.name,
                                subtitle = listOf(target.description, "球员评分")
                                    .filter { !it.isNullOrBlank() }
                                    .joinToString(" · "),
                                target = target.outBizType,
                                secondary = target.outBizNo,
                                tertiary = target.name,
                                viewedAt = System.currentTimeMillis(),
                            ),
                        )
                        navController.navigate(
                            PoohuRoutes.ratingDetail(
                                outBizType = target.outBizType,
                                outBizNo = target.outBizNo,
                                name = target.name,
                            ),
                        )
                    },
                )
            }
            composable(
                route = PoohuRoutes.RATING_DETAIL,
                arguments = listOf(
                    navArgument("type") {
                        type = NavType.StringType
                        defaultValue = ""
                    },
                    navArgument("no") {
                        type = NavType.StringType
                        defaultValue = ""
                    },
                    navArgument("name") {
                        type = NavType.StringType
                        defaultValue = ""
                    },
                ),
            ) { entry ->
                PlayerRatingRoute(
                    outBizType = entry.arguments?.getString("type").orEmpty(),
                    outBizNo = entry.arguments?.getString("no").orEmpty(),
                    name = entry.arguments?.getString("name").orEmpty(),
                    onBack = { navController.popBackStack() },
                    onOpenLogin = { navController.navigate(PoohuRoutes.LOGIN) },
                )
            }
            composable(TopLevelDestination.PROFILE.route) {
                ProfileRoute(
                    onNavigateToSettings = { navController.navigate(PoohuRoutes.SETTINGS) },
                    onNavigateToAbout = { navController.navigate(PoohuRoutes.ABOUT) },
                    onNavigateToLogin = { navController.navigate(PoohuRoutes.LOGIN) },
                    onNavigateToMyPosts = { navController.navigate(PoohuRoutes.MY_POSTS) },
                    onNavigateToMyReplies = { navController.navigate(PoohuRoutes.MY_REPLIES) },
                    onNavigateToMyFavorites = { navController.navigate(PoohuRoutes.MY_FAVORITES) },
                    onNavigateToHistory = { navController.navigate(PoohuRoutes.HISTORY) },
                )
            }
            composable(PoohuRoutes.MY_POSTS) {
                MyContentRoute(
                    type = ProfileContentType.POSTS,
                    onBack = { navController.popBackStack() },
                    onOpenLogin = { navController.navigate(PoohuRoutes.LOGIN) },
                    onOpenThread = openThreadCallback,
                    onOpenHistory = openHistoryCallback,
                )
            }
            composable(PoohuRoutes.MY_REPLIES) {
                MyContentRoute(
                    type = ProfileContentType.REPLIES,
                    onBack = { navController.popBackStack() },
                    onOpenLogin = { navController.navigate(PoohuRoutes.LOGIN) },
                    onOpenThread = openThreadCallback,
                    onOpenHistory = openHistoryCallback,
                )
            }
            composable(PoohuRoutes.MY_FAVORITES) {
                MyContentRoute(
                    type = ProfileContentType.FAVORITES,
                    onBack = { navController.popBackStack() },
                    onOpenLogin = { navController.navigate(PoohuRoutes.LOGIN) },
                    onOpenThread = openThreadCallback,
                    onOpenHistory = openHistoryCallback,
                )
            }
            composable(PoohuRoutes.HISTORY) {
                MyContentRoute(
                    type = ProfileContentType.HISTORY,
                    onBack = { navController.popBackStack() },
                    onOpenLogin = { navController.navigate(PoohuRoutes.LOGIN) },
                    onOpenThread = openThreadCallback,
                    onOpenHistory = openHistoryCallback,
                )
            }
            composable(
                route = PoohuRoutes.THREAD_DETAIL,
                arguments = listOf(
                    navArgument("tid") {
                        type = NavType.StringType
                        defaultValue = ""
                    },
                    navArgument("title") {
                        type = NavType.StringType
                        defaultValue = "帖子详情"
                    },
                ),
            ) { entry ->
                ThreadDetailRoute(
                    tid = entry.arguments?.getString("tid").orEmpty(),
                    title = entry.arguments?.getString("title").orEmpty(),
                    onBack = { navController.popBackStack() },
                    onOpenLogin = { navController.navigate(PoohuRoutes.LOGIN) },
                )
            }
            composable(PoohuRoutes.LOGIN) {
                LoginRoute(
                    onBack = { navController.popBackStack() },
                    onLoginSuccess = { navController.popBackStack() },
                )
            }
            composable(PoohuRoutes.SETTINGS) {
                SettingsRoute(
                    onBack = { navController.popBackStack() },
                    onNavigateToAbout = { navController.navigate(PoohuRoutes.ABOUT) },
                )
            }
            composable(PoohuRoutes.ABOUT) {
                AboutRoute(onBack = { navController.popBackStack() })
            }
        }
            AnimatedVisibility(
                visible = isTopLevel,
                modifier = Modifier.align(Alignment.BottomCenter),
                enter = slideInVertically(
                    animationSpec = tween(NAV_BAR_DURATION_MS, easing = FastOutSlowInEasing),
                ) { fullHeight -> fullHeight } + fadeIn(tween(NAV_BAR_DURATION_MS)),
                exit = slideOutVertically(
                    animationSpec = tween(NAV_BAR_DURATION_MS, easing = FastOutSlowInEasing),
                ) { fullHeight -> fullHeight } + fadeOut(tween(NAV_BAR_DURATION_MS)),
            ) {
                FloatingNavigationBar(
                    currentRoute = currentRoute,
                    onSelect = { destination ->
                        val selected = currentRoute == destination.route
                        if (destination == TopLevelDestination.HOME) {
                            if (selected) {
                                val now = SystemClock.uptimeMillis()
                                if (lastHomeTapAt > 0L && now - lastHomeTapAt <= DOUBLE_TAP_MS) {
                                    lastHomeTapAt = 0L
                                    homeActionEvents.tryEmit(Unit)
                                } else {
                                    lastHomeTapAt = now
                                }
                            } else {
                                lastHomeTapAt = 0L
                                navigateTopLevel(destination)
                            }
                        } else if (!selected) {
                            lastHomeTapAt = 0L
                            navigateTopLevel(destination)
                        }
                    },
                )
            }
        }
    }
}

private const val PAGE_DURATION_MS = 260
private const val NAV_BAR_DURATION_MS = 220
private const val DOUBLE_TAP_MS = 320L

/** 当前页面在底部导航中的位置，用于决定切换方向；非一级页面返回 null。 */
private fun tabIndex(entry: NavBackStackEntry): Int? {
    val route = entry.destination.route
    return TopLevelDestination.entries.firstOrNull { it.route == route }?.ordinal
}

/** 一级页按 tab 顺序左右滑入；二级页统一从右侧推入。 */
private fun AnimatedContentTransitionScope<NavBackStackEntry>.pageEnterTransition() =
    slideInHorizontally(
        animationSpec = tween(PAGE_DURATION_MS, easing = FastOutSlowInEasing),
    ) { fullWidth ->
        val fromTab = tabIndex(initialState)
        val toTab = tabIndex(targetState)
        when {
            fromTab != null && toTab != null && toTab < fromTab -> -fullWidth
            else -> fullWidth
        }
    }

/** 一级页按 tab 顺序向相反方向滑出；二级页推入时旧页面向左移出。 */
private fun AnimatedContentTransitionScope<NavBackStackEntry>.pageExitTransition() =
    slideOutHorizontally(
        animationSpec = tween(PAGE_DURATION_MS, easing = FastOutSlowInEasing),
    ) { fullWidth ->
        val fromTab = tabIndex(initialState)
        val toTab = tabIndex(targetState)
        when {
            fromTab != null && toTab != null && toTab < fromTab -> fullWidth
            else -> -fullWidth
        }
    }

@Composable
private fun FloatingNavigationBar(
    currentRoute: String?,
    modifier: Modifier = Modifier,
    onSelect: (TopLevelDestination) -> Unit,
) {
    val tabWidth = 84.dp
    val tabSpacing = 2.dp
    val selectedIndex = TopLevelDestination.entries
        .indexOfFirst { it.route == currentRoute }
        .coerceAtLeast(0)
    val indicatorOffset by animateDpAsState(
        targetValue = (tabWidth + tabSpacing) * selectedIndex,
        animationSpec = tween(NAV_BAR_DURATION_MS, easing = FastOutSlowInEasing),
        label = "navIndicatorOffset",
    )
    Box(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            shape = RoundedCornerShape(32.dp),
            color = MaterialTheme.colorScheme.surface,
            contentColor = MaterialTheme.colorScheme.onSurface,
            shadowElevation = 8.dp,
        ) {
            Box(modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)) {
                // 单一选中胶囊在两个 tab 之间滑动，避免新旧两个高亮色块同时出现
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier
                        .offset(x = indicatorOffset)
                        .width(tabWidth)
                        .height(46.dp),
                ) {}
                Row(
                    horizontalArrangement = Arrangement.spacedBy(tabSpacing),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TopLevelDestination.entries.forEach { destination ->
                        val selected = currentRoute == destination.route
                        val contentColor by animateColorAsState(
                            targetValue = if (selected) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            animationSpec = tween(NAV_BAR_DURATION_MS),
                            label = "navItemContent",
                        )
                        val iconScale by animateFloatAsState(
                            targetValue = if (selected) 1.08f else 1f,
                            animationSpec = spring(
                                dampingRatio = Spring.DampingRatioMediumBouncy,
                                stiffness = Spring.StiffnessMediumLow,
                            ),
                            label = "navItemIconScale",
                        )
                        Surface(
                            onClick = { onSelect(destination) },
                            shape = RoundedCornerShape(24.dp),
                            color = Color.Transparent,
                            contentColor = contentColor,
                            modifier = Modifier
                                .width(tabWidth)
                                .height(46.dp),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(
                                    imageVector = destination.icon,
                                    contentDescription = destination.label,
                                    modifier = Modifier
                                        .size(22.dp)
                                        .graphicsLayer {
                                            scaleX = iconScale
                                            scaleY = iconScale
                                        },
                                )
                                Text(
                                    text = destination.label,
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                    maxLines = 1,
                                    softWrap = false,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}