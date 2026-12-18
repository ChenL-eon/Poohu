package com.poohu.app.ui.profile

import android.widget.Toast
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.poohu.app.data.hupu.HupuUrls
import com.poohu.app.data.model.HupuSpaceUser
import com.poohu.app.ui.matchdetail.RemoteAvatar

private data class ProfileMenuItem(
    val title: String,
    val icon: ImageVector,
)

private val PROFILE_MENU = listOf(
    ProfileMenuItem("我的帖子", Icons.AutoMirrored.Filled.List),
    ProfileMenuItem("我的回复", Icons.AutoMirrored.Filled.Send),
    ProfileMenuItem("我的收藏", Icons.Filled.Star),
    ProfileMenuItem("浏览历史", Icons.Filled.DateRange),
    ProfileMenuItem("设置", Icons.Filled.Settings),
    ProfileMenuItem("关于 Poohu", Icons.Filled.Info),
)

@Composable
fun ProfileRoute(
    onNavigateToSettings: () -> Unit,
    onNavigateToAbout: () -> Unit,
    onNavigateToLogin: () -> Unit,
    onNavigateToMyPosts: () -> Unit,
    onNavigateToMyReplies: () -> Unit,
    onNavigateToMyFavorites: () -> Unit,
    onNavigateToHistory: () -> Unit,
    viewModel: ProfileViewModel = viewModel(factory = ProfileViewModel.Factory),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    ProfileScreen(
        uiState = uiState,
        onNavigateToSettings = onNavigateToSettings,
        onNavigateToAbout = onNavigateToAbout,
        onNavigateToLogin = onNavigateToLogin,
        onNavigateToMyPosts = onNavigateToMyPosts,
        onNavigateToMyReplies = onNavigateToMyReplies,
        onNavigateToMyFavorites = onNavigateToMyFavorites,
        onNavigateToHistory = onNavigateToHistory,
        onLogout = viewModel::logout,
        onRetryLoadUser = viewModel::retryLoadUser,
    )
}

@Composable
fun ProfileScreen(
    uiState: ProfileUiState,
    onNavigateToSettings: () -> Unit,
    onNavigateToAbout: () -> Unit,
    onNavigateToLogin: () -> Unit,
    onNavigateToMyPosts: () -> Unit,
    onNavigateToMyReplies: () -> Unit,
    onNavigateToMyFavorites: () -> Unit,
    onNavigateToHistory: () -> Unit,
    onLogout: () -> Unit,
    onRetryLoadUser: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var showLogoutDialog by remember { mutableStateOf(false) }

    if (showLogoutDialog) {
        AlertDialog(
            onDismissRequest = { showLogoutDialog = false },
            title = { Text("退出虎扑登录？") },
            text = { Text("退出后将清除本机保存的虎扑登录 Cookie，需要重新登录。") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showLogoutDialog = false
                        onLogout()
                        Toast.makeText(context, "已退出虎扑登录", Toast.LENGTH_SHORT).show()
                    },
                ) { Text("退出") }
            },
            dismissButton = {
                TextButton(onClick = { showLogoutDialog = false }) { Text("取消") }
            },
        )
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 112.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            AccountCard(
                isLoggedIn = uiState.isLoggedIn,
                user = uiState.user,
                isLoadingUser = uiState.isLoadingUser,
                userError = uiState.userError,
                onLoginClick = onNavigateToLogin,
                onLogoutClick = { showLogoutDialog = true },
                onRetryLoadUser = onRetryLoadUser,
            )
        }
        item {
            MenuCard(
                onItemClick = { item ->
                    when (item.title) {
                        "我的帖子" -> if (uiState.isLoggedIn) {
                            onNavigateToMyPosts()
                        } else {
                            Toast.makeText(context, "请先登录虎扑账号", Toast.LENGTH_SHORT).show()
                            onNavigateToLogin()
                        }
                        "我的回复" -> if (uiState.isLoggedIn) {
                            onNavigateToMyReplies()
                        } else {
                            Toast.makeText(context, "请先登录虎扑账号", Toast.LENGTH_SHORT).show()
                            onNavigateToLogin()
                        }
                        "我的收藏" -> if (uiState.isLoggedIn) {
                            onNavigateToMyFavorites()
                        } else {
                            Toast.makeText(context, "请先登录虎扑账号", Toast.LENGTH_SHORT).show()
                            onNavigateToLogin()
                        }
                        "浏览历史" -> onNavigateToHistory()
                        "设置" -> onNavigateToSettings()
                        "关于 Poohu" -> onNavigateToAbout()
                        else -> Toast.makeText(context, "「${item.title}」功能开发中", Toast.LENGTH_SHORT).show()
                    }
                },
            )
        }
        item {
            Text(
                text = if (uiState.isLoggedIn) {
                    "我的帖子、回复、收藏来自虎扑账号 · 浏览历史仅保存在本机"
                } else {
                    "登录虎扑后可查看我的帖子、回复与收藏 · 浏览历史仅保存在本机"
                },
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp),
            )
        }
    }
}

@Composable
private fun AccountCard(
    isLoggedIn: Boolean,
    user: HupuSpaceUser?,
    isLoadingUser: Boolean,
    userError: String?,
    onLoginClick: () -> Unit,
    onLogoutClick: () -> Unit,
    onRetryLoadUser: () -> Unit,
) {
    val displayName = when {
        !isLoggedIn -> "未登录虎扑"
        user?.name?.isNotBlank() == true -> user.name
        isLoadingUser -> "正在获取账号信息…"
        else -> "已登录虎扑"
    }
    val canRetry = isLoggedIn && !isLoadingUser && userError != null
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 1.dp,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (isLoggedIn) {
                RemoteAvatar(
                    url = HupuUrls.imageUrl(user?.avatar),
                    name = user?.name.orEmpty().ifBlank { "虎" },
                    size = 48.dp,
                )
                Spacer(Modifier.width(12.dp))
            }
            Column(
                modifier = Modifier
                    .weight(1f)
                    .then(
                        if (canRetry) Modifier.clickable(onClick = onRetryLoadUser) else Modifier,
                    ),
            ) {
                Text(
                    text = displayName,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = when {
                        !isLoggedIn -> "登录在虎扑官方页面完成，仅保存登录 Cookie"
                        userError != null -> "$userError，点击重试"
                        else -> "登录状态已加密保存在本机，可随时退出"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = if (isLoggedIn && userError != null) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
            }
            Spacer(Modifier.width(10.dp))
            if (isLoggedIn) {
                OutlinedButton(onClick = onLogoutClick) { Text("退出登录") }
            } else {
                Button(onClick = onLoginClick) { Text("登录虎扑") }
            }
        }
    }
}

@Composable
private fun MenuCard(onItemClick: (ProfileMenuItem) -> Unit) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 1.dp,
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            PROFILE_MENU.forEachIndexed { index, item ->
                MenuRow(item = item, onClick = { onItemClick(item) })
                if (index != PROFILE_MENU.lastIndex) {
                    HorizontalDivider(
                        modifier = Modifier.padding(start = 50.dp),
                        thickness = 0.5.dp,
                        color = MaterialTheme.colorScheme.outlineVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun MenuRow(item: ProfileMenuItem, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = item.icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.width(14.dp))
        Text(
            text = item.title,
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.weight(1f),
        )
        Icon(
            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}