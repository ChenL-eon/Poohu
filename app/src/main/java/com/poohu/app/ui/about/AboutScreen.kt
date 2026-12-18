package com.poohu.app.ui.about

import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.poohu.app.data.update.AppUpdate
import com.poohu.app.ui.util.AppLinks
import com.poohu.app.ui.util.openExternalUrl

private const val DISCLAIMER =
    "Poohu 是一个第三方虎扑安卓客户端，仅用于个人学习与技术交流，与虎扑官方无关，" +
        "也不会上架任何应用商店。应用名称、商标及相关内容归其各自所有者所有。" +
        "本项目原创代码基于 GPL-3.0 许可开源，登录与赛程实现思路参考了 Miaopu（GPL-3.0）。"

@Composable
fun AboutRoute(
    onBack: () -> Unit,
    viewModel: AboutViewModel = viewModel(factory = AboutViewModel.Factory),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current

    // 检查失败用 Toast 轻提示，提示完把状态复位，方便再次点击
    val updateState = uiState.updateState
    LaunchedEffect(updateState) {
        if (updateState is UpdateCheckState.Failed) {
            Toast.makeText(context, "检查更新失败：${updateState.message}", Toast.LENGTH_SHORT).show()
            viewModel.dismissUpdateResult()
        }
    }

    AboutScreen(
        uiState = uiState,
        onBack = onBack,
        onCheckUpdate = viewModel::checkForUpdate,
        onDismissUpdateResult = viewModel::dismissUpdateResult,
        onOpenUrl = { url -> context.openExternalUrl(url) },
    )
}

@Composable
fun AboutScreen(
    uiState: AboutUiState,
    onBack: () -> Unit,
    onCheckUpdate: () -> Unit,
    onDismissUpdateResult: () -> Unit,
    onOpenUrl: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    when (val state = uiState.updateState) {
        is UpdateCheckState.UpToDate -> AlertDialog(
            onDismissRequest = onDismissUpdateResult,
            title = { Text("已是最新版本") },
            text = { Text("当前版本 ${state.currentVersion} 已是最新，无需更新。") },
            confirmButton = {
                TextButton(onClick = onDismissUpdateResult) { Text("知道了") }
            },
        )

        is UpdateCheckState.UpdateAvailable -> UpdateAvailableDialog(
            update = state.update,
            onDismiss = onDismissUpdateResult,
            onDownload = { url ->
                onOpenUrl(url)
                onDismissUpdateResult()
            },
        )

        else -> Unit
    }

    Column(modifier = modifier.fillMaxSize()) {
        AboutHeader(onBack = onBack)
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 12.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            BrandBlock(versionName = uiState.versionName)

            AboutSection(title = "更新") {
                UpdateRow(
                    isChecking = uiState.updateState is UpdateCheckState.Checking,
                    onClick = onCheckUpdate,
                )
            }

            AboutSection(title = "应用信息") {
                InfoRow(title = "版本号", trailing = uiState.versionName)
                SectionDivider()
                ActionRow(
                    title = "开源地址",
                    trailing = "GitHub",
                    onClick = { onOpenUrl(AppLinks.REPOSITORY_URL) },
                )
                SectionDivider()
                ActionRow(
                    title = "更新日志",
                    trailing = "Releases",
                    onClick = { onOpenUrl(AppLinks.RELEASES_URL) },
                )
                SectionDivider()
                InfoRow(title = "数据来源", trailing = "虎扑公开赛程接口 + 演示数据")
                SectionDivider()
                ActionRow(
                    title = "开源许可",
                    trailing = "GPL-3.0",
                    onClick = { onOpenUrl(AppLinks.LICENSE_URL) },
                )
                SectionDivider()
                ActionRow(
                    title = "参考项目 · 喵扑",
                    trailing = "GitHub",
                    onClick = { onOpenUrl(AppLinks.MIAPOU_URL) },
                )
                SectionDivider()
                InfoRow(title = "技术栈", trailing = "Kotlin · Jetpack Compose")
            }

            AboutSection(title = "声明") {
                Text(
                    text = DISCLAIMER,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(16.dp),
                )
            }

            Text(
                text = "Poohu · 第三方虎扑安卓客户端（学习自用）",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
            )
        }
    }
}

@Composable
private fun AboutHeader(onBack: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 4.dp, end = 16.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onBack) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = "返回",
            )
        }
        Text(
            text = "关于",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
        )
    }
}

@Composable
private fun BrandBlock(versionName: String) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 16.dp, bottom = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(76.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Text(
                    text = "虎",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onPrimary,
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        Text(
            text = "Poohu",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = "版本 $versionName",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = "第三方虎扑安卓客户端 · 学习自用",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun AboutSection(
    title: String,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column {
        Text(
            text = title,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 6.dp, bottom = 6.dp),
        )
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surface,
            shadowElevation = 1.dp,
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                content = content,
            )
        }
    }
}

@Composable
private fun SectionDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(start = 16.dp),
        thickness = 0.5.dp,
        color = MaterialTheme.colorScheme.outlineVariant,
    )
}

@Composable
private fun UpdateRow(
    isChecking: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = !isChecking, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "检查更新",
                style = MaterialTheme.typography.bodyLarge,
                color = if (isChecking) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = "从 GitHub Releases 获取最新版本",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.width(12.dp))
        if (isChecking) {
            CircularProgressIndicator(
                modifier = Modifier.size(18.dp),
                strokeWidth = 2.dp,
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = "检查中…",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
            )
        } else {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun ActionRow(
    title: String,
    onClick: () -> Unit,
    trailing: String? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.weight(1f),
        )
        if (!trailing.isNullOrBlank()) {
            Text(
                text = trailing,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
            )
            Spacer(Modifier.width(4.dp))
        }
        Icon(
            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun InfoRow(title: String, trailing: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = trailing,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun UpdateAvailableDialog(
    update: AppUpdate,
    onDismiss: () -> Unit,
    onDownload: (String) -> Unit,
) {
    val downloadUrl = update.apkUrl ?: update.releaseUrl
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("发现新版本 ${update.version}") },
        text = {
            Column {
                if (update.title.isNotBlank()) {
                    Text(
                        text = update.title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Spacer(Modifier.height(8.dp))
                }
                Text(
                    text = update.notes.ifBlank { "暂无更新说明" },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .heightIn(max = 220.dp)
                        .verticalScroll(rememberScrollState()),
                )
                Spacer(Modifier.height(12.dp))
                Text(
                    text = if (update.apkUrl != null) {
                        "是否用浏览器下载新版 APK？"
                    } else {
                        "该版本未附带 APK，是否前往 Release 页面查看？"
                    },
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onDownload(downloadUrl) }) { Text("前往下载") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("稍后再说") }
        },
    )
}