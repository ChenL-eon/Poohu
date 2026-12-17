package com.poohu.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable

private val LightColors = lightColorScheme(
    primary = HupuRed,
    onPrimary = androidx.compose.ui.graphics.Color.White,
    primaryContainer = androidx.compose.ui.graphics.Color(0xFFFFE4E0),
    onPrimaryContainer = androidx.compose.ui.graphics.Color(0xFF5C1109),
    secondary = androidx.compose.ui.graphics.Color(0xFF5F6368),
    onSecondary = androidx.compose.ui.graphics.Color.White,
    secondaryContainer = androidx.compose.ui.graphics.Color(0xFFEDEEF2),
    onSecondaryContainer = androidx.compose.ui.graphics.Color(0xFF1F2126),
    background = LightBackground,
    onBackground = LightOnSurface,
    surface = LightSurface,
    onSurface = LightOnSurface,
    surfaceVariant = LightSurfaceVariant,
    onSurfaceVariant = LightOnSurfaceVariant,
    outline = LightOutline,
    outlineVariant = androidx.compose.ui.graphics.Color(0xFFE6E8ED),
)

private val DarkColors = darkColorScheme(
    primary = HupuRedDark,
    onPrimary = androidx.compose.ui.graphics.Color(0xFF3A0905),
    primaryContainer = androidx.compose.ui.graphics.Color(0xFF5C1A13),
    onPrimaryContainer = androidx.compose.ui.graphics.Color(0xFFFFDAD5),
    secondary = androidx.compose.ui.graphics.Color(0xFFB8BCC6),
    onSecondary = androidx.compose.ui.graphics.Color(0xFF2A2D33),
    secondaryContainer = androidx.compose.ui.graphics.Color(0xFF2A2D35),
    onSecondaryContainer = androidx.compose.ui.graphics.Color(0xFFE2E4EA),
    background = DarkBackground,
    onBackground = DarkOnSurface,
    surface = DarkSurface,
    onSurface = DarkOnSurface,
    surfaceVariant = DarkSurfaceVariant,
    onSurfaceVariant = DarkOnSurfaceVariant,
    outline = DarkOutline,
    outlineVariant = androidx.compose.ui.graphics.Color(0xFF2B303A),
)

/**
 * 不启用 Android 12 动态取色，保持虎扑红这个品牌色在所有设备上一致。
 */
@Composable
fun PoohuTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        typography = PoohuTypography,
        content = content,
    )
}