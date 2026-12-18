package com.poohu.app.ui.thread

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.poohu.app.data.hupu.HupuUrls
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

data class ThreadTextSpan(
    val start: Int,
    val end: Int,
    val bold: Boolean = false,
    val color: Int? = null,
    val link: String? = null,
)

sealed interface ThreadBlock {
    data class Text(
        val text: String,
        val spans: List<ThreadTextSpan>,
    ) : ThreadBlock

    data class Image(val url: String) : ThreadBlock
}

/** 把虎扑帖子/回复的简单 HTML 解析成按顺序排列的文本与图片块。 */
fun parseThreadBlocks(html: String): List<ThreadBlock> {
    if (html.isBlank()) return emptyList()
    val blocks = mutableListOf<ThreadBlock>()
    val buffer = StringBuilder()
    val spans = mutableListOf<ThreadTextSpan>()

    var boldDepth = 0
    var currentColor: Int? = null
    val colorStack = ArrayDeque<Int?>()
    val spanBoldStack = ArrayDeque<Boolean>()
    var currentLink: String? = null
    val linkStack = ArrayDeque<String?>()

    fun flushParagraph() {
        if (buffer.isNotEmpty()) {
            val raw = buffer.toString()
            val start = raw.indexOfFirst { !it.isWhitespace() }
            val end = raw.indexOfLast { !it.isWhitespace() } + 1
            if (start >= 0 && end > start) {
                val text = raw.substring(start, end)
                val trimmedSpans = spans.mapNotNull { span ->
                    val s = (span.start - start).coerceAtLeast(0)
                    val e = (span.end - start).coerceAtMost(text.length)
                    if (e > s) span.copy(start = s, end = e) else null
                }
                blocks += ThreadBlock.Text(text, trimmedSpans)
            }
            buffer.clear()
            spans.clear()
        }
    }

    var i = 0
    while (i < html.length) {
        if (html[i] == '<') {
            val close = html.indexOf('>', i + 1)
            if (close < 0) {
                i++
                continue
            }
            val rawTag = html.substring(i + 1, close).trim()
            val lower = rawTag.lowercase()
            val closing = lower.startsWith("/")
            val tagName = lower.removePrefix("/").substringBefore(' ').substringBefore('/').trim()
            when {
                tagName == "img" -> {
                    flushParagraph()
                    val src = parseImageSrc(rawTag)
                    HupuUrls.imageUrl(src?.let(::decodeHtmlEntities))?.let { url ->
                        if (url.startsWith("https://") || url.startsWith("http://")) {
                            blocks += ThreadBlock.Image(url)
                        }
                    }
                }

                tagName == "p" || tagName == "div" || tagName == "br" -> {
                    flushParagraph()
                }

                tagName == "span" -> {
                    if (!closing) {
                        colorStack.addLast(currentColor)
                        parseSpanColor(rawTag)?.let { currentColor = it }
                        val boldSpan = isBoldSpan(rawTag)
                        spanBoldStack.addLast(boldSpan)
                        if (boldSpan) boldDepth++
                    } else {
                        if (colorStack.isNotEmpty()) currentColor = colorStack.removeLast()
                        if (spanBoldStack.removeLastOrNull() == true) {
                            boldDepth = (boldDepth - 1).coerceAtLeast(0)
                        }
                    }
                }

                tagName == "strong" || tagName == "b" -> {
                    if (!closing) {
                        boldDepth++
                    } else {
                        boldDepth = (boldDepth - 1).coerceAtLeast(0)
                    }
                }

                tagName == "a" -> {
                    if (!closing) {
                        linkStack.addLast(currentLink)
                        currentLink = parseHref(rawTag)
                    } else {
                        if (linkStack.isNotEmpty()) currentLink = linkStack.removeLast()
                    }
                }
            }
            i = close + 1
        } else {
            val nextTag = html.indexOf('<', i)
            val chunkEnd = if (nextTag < 0) html.length else nextTag
            val decoded = decodeHtmlEntities(html.substring(i, chunkEnd))
            if (decoded.isNotEmpty()) {
                val start = buffer.length
                buffer.append(decoded)
                val end = buffer.length
                if (boldDepth > 0 || currentColor != null || currentLink != null) {
                    spans += ThreadTextSpan(
                        start = start,
                        end = end,
                        bold = boldDepth > 0,
                        color = currentColor,
                        link = currentLink,
                    )
                }
            }
            i = chunkEnd
        }
    }
    flushParagraph()
    return blocks
}

fun blocksToPlainText(blocks: List<ThreadBlock>): String =
    blocks.filterIsInstance<ThreadBlock.Text>()
        .joinToString("\n") { it.text }
        .trim()

private fun parseImageSrc(rawTag: String): String? {
    val src = Regex("""\bsrc\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)
        .find(rawTag)?.groupValues?.getOrNull(1)?.trim()
    if (!src.isNullOrEmpty()) return src
    return Regex("""\bdata-origin\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)
        .find(rawTag)?.groupValues?.getOrNull(1)?.trim()
}

private fun isBoldSpan(rawTag: String): Boolean {
    if (Regex("""\bdata-type\s*=\s*["']bold["']""", RegexOption.IGNORE_CASE).containsMatchIn(rawTag)) {
        return true
    }
    val style = Regex("""\bstyle\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)
        .find(rawTag)?.groupValues?.getOrNull(1).orEmpty()
    return Regex("""font-weight\s*:\s*(bold|bolder|[6-9]00)""", RegexOption.IGNORE_CASE)
        .containsMatchIn(style)
}

private fun parseHref(rawTag: String): String? {
    val href = Regex("""\bhref\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)
        .find(rawTag)?.groupValues?.getOrNull(1)?.trim()
    return href?.takeIf { it.startsWith("https://") || it.startsWith("http://") }
}

private fun parseSpanColor(rawTag: String): Int? {
    val dataColor = Regex("""\bdata-color\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)
        .find(rawTag)?.groupValues?.getOrNull(1)?.trim()
    if (!dataColor.isNullOrEmpty()) parseCssColor(dataColor)?.let { return it }
    val style = Regex("""\bstyle\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)
        .find(rawTag)?.groupValues?.getOrNull(1)?.trim()
    if (!style.isNullOrEmpty()) {
        val colorText = Regex("""(?:^|;)\s*color\s*:\s*([^;]+)""", RegexOption.IGNORE_CASE)
            .find(style)?.groupValues?.getOrNull(1)?.trim()
        if (!colorText.isNullOrEmpty()) return parseCssColor(colorText)
    }
    return null
}

private fun parseCssColor(value: String): Int? {
    val text = value.trim()
    if (text.startsWith("#")) {
        val hex = text.removePrefix("#")
        val expanded = when (hex.length) {
            3 -> hex.map { "$it$it" }.joinToString("")
            6, 8 -> hex.take(6)
            else -> return null
        }
        return runCatching { (0xFF000000L or expanded.toLong(16)).toInt() }.getOrNull()
    }
    val rgb = Regex("""rgba?\(\s*(\d+)\s*,\s*(\d+)\s*,\s*(\d+)""", RegexOption.IGNORE_CASE)
        .find(text) ?: return null
    val r = rgb.groupValues[1].toIntOrNull()?.coerceIn(0, 255) ?: return null
    val g = rgb.groupValues[2].toIntOrNull()?.coerceIn(0, 255) ?: return null
    val b = rgb.groupValues[3].toIntOrNull()?.coerceIn(0, 255) ?: return null
    return android.graphics.Color.rgb(r, g, b)
}

private fun decodeHtmlEntities(text: String): String {
    if (!text.contains('&')) return text
    val out = StringBuilder(text.length)
    var i = 0
    while (i < text.length) {
        val ch = text[i]
        if (ch != '&') {
            out.append(ch)
            i++
            continue
        }
        val semi = text.indexOf(';', i + 1)
        if (semi < 0 || semi - i > 10) {
            out.append(ch)
            i++
            continue
        }
        val entity = text.substring(i + 1, semi)
        val decoded = when {
            entity.equals("nbsp", ignoreCase = true) -> " "
            entity.equals("amp", ignoreCase = true) -> "&"
            entity.equals("lt", ignoreCase = true) -> "<"
            entity.equals("gt", ignoreCase = true) -> ">"
            entity.equals("quot", ignoreCase = true) -> "\""
            entity == "#39" || entity.equals("apos", ignoreCase = true) -> "'"
            entity.startsWith("#x", ignoreCase = true) ->
                entity.substring(2).toIntOrNull(16)?.let { codePointToText(it) }
            entity.startsWith("#") ->
                entity.substring(1).toIntOrNull()?.let { codePointToText(it) }
            else -> null
        }
        if (decoded != null) {
            out.append(decoded)
            i = semi + 1
        } else {
            out.append(ch)
            i++
        }
    }
    return out.toString()
}

private fun codePointToText(code: Int): String? =
    if (code in 0..0x10FFFF) runCatching { String(Character.toChars(code)) }.getOrNull() else null

@Composable
fun ThreadRichContent(
    blocks: List<ThreadBlock>,
    modifier: Modifier = Modifier,
    fontSize: TextUnit = 16.sp,
    lineHeight: TextUnit = 26.sp,
    compact: Boolean = false,
) {
    val onSurface = MaterialTheme.colorScheme.onSurface
    val primary = MaterialTheme.colorScheme.primary
    val onImageClick = LocalPostImageClick.current
    // 正文/回复里的图片按出现顺序编号，点击后可在大图查看器里左右切换
    val imageUrls = remember(blocks) {
        blocks.filterIsInstance<ThreadBlock.Image>().map { it.url }
    }
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 12.dp),
    ) {
        blocks.forEach { block ->
            when (block) {
                is ThreadBlock.Text -> {
                    val annotated = remember(block, onSurface, primary) {
                        buildAnnotatedString {
                            append(block.text)
                            for (span in block.spans) {
                                val color = when {
                                    span.link != null -> primary
                                    span.color != null -> {
                                        if (span.color == android.graphics.Color.BLACK) onSurface
                                        else Color(span.color)
                                    }

                                    else -> Color.Unspecified
                                }
                                addStyle(
                                    style = SpanStyle(
                                        fontWeight = if (span.bold) FontWeight.Bold else null,
                                        color = color,
                                    ),
                                    start = span.start.coerceIn(0, length),
                                    end = span.end.coerceIn(0, length),
                                )
                            }
                        }
                    }
                    Text(
                        text = annotated,
                        fontSize = fontSize,
                        lineHeight = lineHeight,
                        color = onSurface,
                    )
                }

                is ThreadBlock.Image -> {
                    val index = imageUrls.indexOf(block.url)
                    ThreadImage(
                        url = block.url,
                        onClick = onImageClick?.let { click ->
                            { if (index >= 0) click(imageUrls, index) }
                        },
                    )
                }
            }
        }
    }
}

@Composable
fun ThreadImage(
    url: String,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
) {
    val bitmap by produceState(
        initialValue = ThreadImageLoader.cached(url),
        key1 = url,
    ) {
        value = if (ThreadImageLoader.cached(url) != null) {
            ThreadImageLoader.cached(url)
        } else {
            runCatching { ThreadImageLoader.load(url) }.getOrNull()
        }
    }
    val intrinsic = remember(url) { intrinsicImageSize(url) }
    val aspect = remember(bitmap, intrinsic) {
        val loaded = bitmap
        when {
            loaded != null && loaded.height > 0 -> loaded.width.toFloat() / loaded.height
            intrinsic != null && intrinsic.second > 0f -> intrinsic.first / intrinsic.second
            else -> 16f / 9f
        }
    }
    val originalWidth = intrinsic?.first ?: bitmap?.width?.toFloat()
    val smallWidth = originalWidth?.takeIf { it <= 240f }?.coerceIn(72f, 180f)
    BoxWithConstraints(modifier = modifier) {
        val maxWidth = if (smallWidth != null) smallWidth.dp else this.maxWidth
        val maxHeight: Dp = if (smallWidth != null) 220.dp else 420.dp
        val targetHeight = (maxWidth / aspect.coerceAtLeast(0.01f)).coerceAtMost(maxHeight)
        Box(
            modifier = Modifier
                .width(maxWidth)
                .height(targetHeight)
                .clip(RoundedCornerShape(if (smallWidth != null) 8.dp else 10.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
            contentAlignment = Alignment.Center,
        ) {
            val image = bitmap
            if (image != null) {
                Image(
                    bitmap = image.asImageBitmap(),
                    contentDescription = "查看大图",
                    modifier = Modifier.width(maxWidth).height(targetHeight),
                    contentScale = ContentScale.Fit,
                )
            }
        }
    }
}

private fun intrinsicImageSize(url: String): Pair<Float, Float>? {
    val match = Regex("""_o?w_(\d+)_h_(\d+)_""").find(url) ?: return null
    val w = match.groupValues[1].toFloatOrNull() ?: return null
    val h = match.groupValues[2].toFloatOrNull() ?: return null
    return if (w > 0f && h > 0f) w to h else null
}

/** 帖子正文图片加载：限制解码尺寸并按字节计量缓存，避免大图占满内存。 */
internal object ThreadImageLoader {
    private const val BODY_MAX_SIDE = 1200
    private const val VIEWER_MAX_SIDE = 2560
    private const val VIEWER_KEY_PREFIX = "viewer:"

    private val cache = object : LruCache<String, Bitmap>(20 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int =
            (value.byteCount / 1024).coerceAtLeast(1)
    }

    fun cached(url: String): Bitmap? = cache.get(url)

    /** 大图查看器用的高清版本（单独缓存键，避免复用正文的 1200px 缩略解码）。 */
    fun cachedFull(url: String): Bitmap? = cache.get(VIEWER_KEY_PREFIX + url)

    suspend fun load(url: String, maxSide: Int = BODY_MAX_SIDE, cacheKey: String = url): Bitmap? =
        withContext(Dispatchers.IO) {
            cache.get(cacheKey)?.let { return@withContext it }
            runCatching {
                val connection = (URL(url).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 10_000
                    readTimeout = 15_000
                    setRequestProperty("Accept", "image/*")
                    setRequestProperty("Referer", "https://bbs.hupu.com/")
                    setRequestProperty(
                        "User-Agent",
                        "Mozilla/5.0 (Linux; Android 14; Poohu/0.0.2) AppleWebKit/537.36 Chrome/124 Mobile Safari/537.36",
                    )
                }
                try {
                    if (connection.responseCode !in 200..299) return@runCatching null
                    val bytes = connection.inputStream.use { it.readBytes() }
                    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                    var sample = 1
                    while (bounds.outWidth / sample > maxSide || bounds.outHeight / sample > maxSide) {
                        sample *= 2
                    }
                    val options = BitmapFactory.Options().apply { inSampleSize = sample }
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
                } finally {
                    connection.disconnect()
                }
            }.getOrNull()?.also { cache.put(cacheKey, it) }
        }

    suspend fun loadFull(url: String): Bitmap? =
        load(url, maxSide = VIEWER_MAX_SIDE, cacheKey = VIEWER_KEY_PREFIX + url)
}