package com.poohu.app.ui

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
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
        bottomBar = {
            if (isTopLevel) {
                NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                    TopLevelDestination.entries.forEach { destination ->
                        val selected = currentRoute == destination.route
                        NavigationBarItem(
                            selected = selected,
                            onClick = {
                                if (!selected) {
                                    navController.navigate(destination.route) {
                                        // 始终回到起始页再切 tab，避免返回栈无限堆叠
                                        popUpTo(navController.graph.findStartDestination().id) {
                                            saveState = true
                                        }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                }
                            },
                            icon = {
                                Icon(
                                    imageVector = destination.icon,
                                    contentDescription = destination.label,
                                )
                            },
                            label = {
                                Text(
                                    text = destination.label,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                )
                            },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = MaterialTheme.colorScheme.primary,
                                selectedTextColor = MaterialTheme.colorScheme.primary,
                                indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                            ),
                        )
                    }
                }
            }
        },
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = TopLevelDestination.HOME.route,
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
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
    }
}