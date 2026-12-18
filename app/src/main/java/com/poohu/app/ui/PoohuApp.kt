package com.poohu.app.ui

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.poohu.app.ui.about.AboutRoute
import com.poohu.app.ui.games.GamesRoute
import com.poohu.app.ui.home.HomeRoute
import com.poohu.app.ui.login.LoginRoute
import com.poohu.app.ui.matchdetail.MatchDetailRoute
import com.poohu.app.ui.matchdetail.PlayerRatingRoute
import com.poohu.app.ui.navigation.PoohuRoutes
import com.poohu.app.ui.navigation.TopLevelDestination
import com.poohu.app.ui.profile.ProfileRoute
import com.poohu.app.ui.settings.SettingsRoute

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
                // 底部导航切换及页面跳转不做默认淡入淡出，避免新旧页面叠加产生残影
                enterTransition = { EnterTransition.None },
                exitTransition = { ExitTransition.None },
                popEnterTransition = { EnterTransition.None },
                popExitTransition = { ExitTransition.None },
            ) {
            composable(TopLevelDestination.HOME.route) { HomeRoute() }
            composable(
                route = TopLevelDestination.GAMES.route,
            ) {
                GamesRoute(
                    onOpenDetail = { url -> navController.navigate(PoohuRoutes.matchDetail(url)) },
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
            if (isTopLevel) {
                FloatingNavigationBar(
                    currentRoute = currentRoute,
                    modifier = Modifier.align(Alignment.BottomCenter),
                    onSelect = { destination ->
                        navController.navigate(destination.route) {
                            // 始终回到起始页再切 tab，避免返回栈无限堆叠
                            popUpTo(navController.graph.findStartDestination().id) {
                                saveState = true
                            }
                            launchSingleTop = true
                            restoreState = true
                        }
                    },
                )
            }
        }
    }
}

@Composable
private fun FloatingNavigationBar(
    currentRoute: String?,
    modifier: Modifier = Modifier,
    onSelect: (TopLevelDestination) -> Unit,
) {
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
            Row(
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TopLevelDestination.entries.forEach { destination ->
                    val selected = currentRoute == destination.route
                    Surface(
                        onClick = { if (!selected) onSelect(destination) },
                        shape = RoundedCornerShape(24.dp),
                        color = if (selected) {
                            MaterialTheme.colorScheme.primaryContainer
                        } else {
                            Color.Transparent
                        },
                        contentColor = if (selected) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.height(46.dp),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                imageVector = destination.icon,
                                contentDescription = destination.label,
                                modifier = Modifier.size(22.dp),
                            )
                            Text(
                                text = destination.label,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }
    }
}