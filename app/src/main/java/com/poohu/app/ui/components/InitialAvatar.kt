package com.poohu.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

private val AvatarPalette = listOf(
    Color(0xFFE23B2E),
    Color(0xFFF08C00),
    Color(0xFF1E88E5),
    Color(0xFF2E9E5B),
    Color(0xFF7B4FD6),
    Color(0xFF00897B),
    Color(0xFFC2185B),
    Color(0xFF5C6BC0),
)

/**
 * 没有真实头像时的占位头像：根据昵称哈希取一个固定底色，显示首字。
 * 接入真实接口后换成 Coil 的 AsyncImage。
 */
@Composable
fun InitialAvatar(
    name: String,
    modifier: Modifier = Modifier,
    size: Dp = 36.dp,
) {
    val color = AvatarPalette[(name.hashCode() and Int.MAX_VALUE) % AvatarPalette.size]
    val fontSize = with(LocalDensity.current) { (size * 0.42f).toSp() }
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(color),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = name.take(1),
            color = Color.White,
            fontWeight = FontWeight.Bold,
            fontSize = fontSize,
        )
    }
}