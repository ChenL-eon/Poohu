package com.poohu.app.ui.thread

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException

/** 帖子/回复正文里点击图片时上报：当前这块内容的全部图片地址 + 被点的是第几张。 */
val LocalPostImageClick = staticCompositionLocalOf<((List<String>, Int) -> Unit)?> { null }

data class ImageViewerState(
    val images: List<String>,
    val index: Int,
)

/**
 * 全屏大图查看器：
 * - 左右滑动切换同一篇帖子/同一条回复里的多张图；
 * - 双指捏合缩放（1x~5x）、双击放大/还原；
 * - 放大后单指拖动查看细节，此时不触发翻页；
 * - 未放大时单指轻点空白或返回键关闭；未放大时单指滑动交给 Pager 翻页。
 */
@Composable
fun PostImageViewer(
    state: ImageViewerState,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler(onBack = onDismiss)
    val pageCount = state.images.size
    if (pageCount == 0) return

    val pagerState = rememberPagerState(
        initialPage = state.index.coerceIn(0, pageCount - 1),
        pageCount = { pageCount },
    )
    var zoomed by remember { mutableStateOf(false) }
    LaunchedEffect(pagerState.currentPage) { zoomed = false }

    Box(modifier = modifier.fillMaxSize().background(Color.Black)) {
        HorizontalPager(
            state = pagerState,
            userScrollEnabled = !zoomed,
            modifier = Modifier.fillMaxSize(),
        ) { page ->
            ZoomableImage(
                url = state.images[page],
                onZoomChanged = { zoomed = it },
                onDismissRequest = onDismiss,
            )
        }

        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .background(Color.Black.copy(alpha = 0.35f))
                .padding(horizontal = 4.dp, vertical = 4.dp),
        ) {
            IconButton(
                onClick = onDismiss,
                modifier = Modifier.align(Alignment.CenterStart),
            ) {
                Icon(
                    imageVector = Icons.Filled.Close,
                    contentDescription = "关闭大图",
                    tint = Color.White,
                )
            }
            if (pageCount > 1) {
                Text(
                    text = "${pagerState.currentPage + 1} / $pageCount",
                    style = MaterialTheme.typography.titleSmall,
                    color = Color.White,
                    modifier = Modifier.align(Alignment.Center),
                )
            }
        }

        if (pageCount > 1) {
            Text(
                text = "左右滑动切换 · 双指或双击放大",
                style = MaterialTheme.typography.labelSmall,
                color = Color.White.copy(alpha = 0.65f),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 18.dp),
            )
        }
    }
}

@Composable
private fun ZoomableImage(
    url: String,
    onZoomChanged: (Boolean) -> Unit,
    onDismissRequest: () -> Unit,
) {
    // 先用正文里已经加载好的 1200px 版本垫着，高清版下载完再替换，避免打开大图先黑屏
    var bitmap by remember(url) {
        mutableStateOf(ThreadImageLoader.cachedFull(url) ?: ThreadImageLoader.cached(url))
    }
    var loading by remember(url) { mutableStateOf(bitmap == null) }
    var failed by remember(url) { mutableStateOf(false) }
    var retryToken by remember(url) { mutableIntStateOf(0) }

    LaunchedEffect(url, retryToken) {
        ThreadImageLoader.cachedFull(url)?.let {
            bitmap = it
            loading = false
            failed = false
            return@LaunchedEffect
        }
        loading = true
        failed = false
        val full = try {
            ThreadImageLoader.loadFull(url)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
        if (full != null) {
            bitmap = full
            failed = false
        } else if (bitmap == null) {
            failed = true
        }
        loading = false
    }

    var scale by remember(url) { mutableFloatStateOf(1f) }
    var offset by remember(url) { mutableStateOf(Offset.Zero) }
    var container by remember { mutableStateOf(IntSize.Zero) }

    fun clampOffset(raw: Offset, targetScale: Float): Offset {
        val maxX = container.width * (targetScale - 1f) / 2f
        val maxY = container.height * (targetScale - 1f) / 2f
        return Offset(raw.x.coerceIn(-maxX, maxX), raw.y.coerceIn(-maxY, maxY))
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onSizeChanged { container = it }
            // 双击 / 单击
            .pointerInput(url) {
                detectTapGestures(
                    onTap = { if (scale <= 1.01f) onDismissRequest() },
                    onDoubleTap = { position ->
                        if (scale > 1.01f) {
                            scale = 1f
                            offset = Offset.Zero
                            onZoomChanged(false)
                        } else {
                            val target = 2.5f
                            val cx = container.width / 2f
                            val cy = container.height / 2f
                            val z = target / scale
                            val raw = offset * z +
                                Offset((position.x - cx) * (1f - z), (position.y - cy) * (1f - z))
                            scale = target
                            offset = clampOffset(raw, target)
                            onZoomChanged(true)
                        }
                    },
                )
            }
            // 双指缩放 + 放大后的单指拖动
            .pointerInput(url) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    while (true) {
                        val event = awaitPointerEvent()
                        val pressedCount = event.changes.count { it.pressed }
                        if (pressedCount == 0) break
                        if (pressedCount == 1 && scale <= 1.01f) {
                            // 未放大：不消费单指滑动，交给外层 Pager 翻页
                            if (event.changes.any { it.isConsumed }) break
                            continue
                        }
                        val zoomChange = event.calculateZoom()
                        val panChange = event.calculatePan()
                        val oldScale = scale
                        val newScale = (oldScale * zoomChange).coerceIn(1f, MAX_SCALE)
                        val z = if (oldScale > 0f) newScale / oldScale else 1f
                        val centroid = event.calculateCentroid(useCurrent = true)
                        val cx = container.width / 2f
                        val cy = container.height / 2f
                        val anchor = Offset((centroid.x - cx) * (1f - z), (centroid.y - cy) * (1f - z))
                        if (newScale <= 1.01f) {
                            scale = 1f
                            offset = Offset.Zero
                            onZoomChanged(false)
                        } else {
                            scale = newScale
                            offset = clampOffset(offset * z + anchor + panChange, newScale)
                            onZoomChanged(true)
                        }
                        event.changes.forEach { change ->
                            if (change.positionChanged()) change.consume()
                        }
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        val image = bitmap
        when {
            image != null -> Image(
                bitmap = image.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                        translationX = offset.x
                        translationY = offset.y
                    },
            )

            failed -> Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Text(
                    text = "图片加载失败",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White.copy(alpha = 0.8f),
                )
                TextButton(onClick = { retryToken++ }) {
                    Text(text = "重试", color = Color.White)
                }
            }

            loading -> CircularProgressIndicator(
                color = Color.White,
                strokeWidth = 2.5.dp,
                modifier = Modifier.size(32.dp),
            )
        }
    }
}

private const val MAX_SCALE = 5f