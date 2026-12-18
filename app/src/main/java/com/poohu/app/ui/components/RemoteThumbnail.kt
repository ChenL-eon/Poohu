package com.poohu.app.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * 列表缩略图：内存 LruCache + 磁盘缓存（cacheDir/thumbs）。
 * 虎扑列表里的图都是 320x240 左右的小图，解码后约 300KB 一张，内存缓存按 12MB 上限控制。
 */
object ThumbnailLoader {

    private const val USER_AGENT =
        "Mozilla/5.0 (Linux; Android 14; Poohu/1.0) AppleWebKit/537.36 Chrome/124 Mobile Safari/537.36"
    private const val MAX_DECODE_SIDE = 480

    private val memory = object : LruCache<String, Bitmap>(12 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int =
            (value.byteCount / 1024).coerceAtLeast(1)
    }

    fun cached(url: String): Bitmap? = memory.get(url)

    fun clearMemory() = memory.evictAll()

    suspend fun load(context: Context, url: String): Bitmap? {
        memory.get(url)?.let { return it }
        return withContext(Dispatchers.IO) {
            memory.get(url)?.let { return@withContext it }
            val file = File(cacheDir(context), sha1(url) + ".thumb")
            val bytes = if (file.exists() && file.length() > 0) {
                runCatching { file.readBytes() }.getOrNull()
            } else {
                null
            } ?: download(url)?.also { data ->
                runCatching {
                    file.parentFile?.mkdirs()
                    file.writeBytes(data)
                }
            } ?: return@withContext null
            decode(bytes)?.also { memory.put(url, it) }
        }
    }

    private fun cacheDir(context: Context): File = File(context.cacheDir, "thumbs")

    private fun download(url: String): ByteArray? = runCatching {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 8_000
            readTimeout = 12_000
            setRequestProperty("Accept", "image/*")
            setRequestProperty("Referer", "https://bbs.hupu.com/")
            setRequestProperty("User-Agent", USER_AGENT)
        }
        try {
            if (connection.responseCode !in 200..299) return@runCatching null
            connection.inputStream.use { it.readBytes() }
        } finally {
            connection.disconnect()
        }
    }.getOrNull()

    private fun decode(bytes: ByteArray): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        var sample = 1
        while (bounds.outWidth / sample > MAX_DECODE_SIDE || bounds.outHeight / sample > MAX_DECODE_SIDE) {
            sample *= 2
        }
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply {
            inSampleSize = sample
        })
    }

    private fun sha1(text: String): String =
        MessageDigest.getInstance("SHA-1").digest(text.toByteArray())
            .joinToString("") { "%02x".format(it) }
}

/** 帖子卡片右侧缩略图：4:3、圆角 8dp，和虎扑列表一致；加载中显示占位底色。 */
@Composable
fun RemoteThumbnail(
    url: String,
    modifier: Modifier = Modifier,
    contentDescription: String? = null,
) {
    val context = LocalContext.current.applicationContext
    val bitmap by produceState(initialValue = ThumbnailLoader.cached(url), key1 = url) {
        value = ThumbnailLoader.cached(url) ?: try {
            ThumbnailLoader.load(context, url)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant),
    ) {
        bitmap?.let { image ->
            Image(
                bitmap = image.asImageBitmap(),
                contentDescription = contentDescription,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
            )
        }
    }
}