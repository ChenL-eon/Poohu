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
    private const val MAX_DISK_CACHE_BYTES = 128L * 1024 * 1024
    private const val PRUNE_BYTES_THRESHOLD = 8L * 1024 * 1024
    private const val PRUNE_INTERVAL_MS = 60_000L

    private val memory = object : LruCache<String, Bitmap>(12 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int =
            (value.byteCount / 1024).coerceAtLeast(1)
    }

    private val pruneLock = Any()
    @Volatile private var lastPruneAt = 0L
    @Volatile private var bytesWrittenSincePrune = 0L

    fun cached(url: String): Bitmap? = memory.get(url)

    fun clearMemory() = memory.evictAll()

    suspend fun load(context: Context, url: String): Bitmap? {
        memory.get(url)?.let { return it }
        return withContext(Dispatchers.IO) {
            memory.get(url)?.let { return@withContext it }
            val dir = cacheDir(context)
            val now = System.currentTimeMillis()
            if (lastPruneAt == 0L) pruneDiskCache(dir, now)
            val file = File(dir, sha1(url) + ".thumb")
            val cachedBytes = if (file.exists() && file.length() > 0) {
                runCatching { file.readBytes() }.getOrNull()
            } else {
                null
            }
            if (cachedBytes != null) {
                val cachedBitmap = decode(cachedBytes)
                if (cachedBitmap != null) {
                    runCatching { file.setLastModified(now) }
                    memory.put(url, cachedBitmap)
                    return@withContext cachedBitmap
                }
                // 损坏或无法解码的旧缓存删掉后重新下载
                runCatching { file.delete() }
            }
            val data = download(url) ?: return@withContext null
            val bitmap = decode(data) ?: return@withContext null
            val written = runCatching {
                dir.mkdirs()
                file.writeBytes(data)
            }.isSuccess
            if (written) {
                bytesWrittenSincePrune += data.size.toLong()
                val sincePrune = now - lastPruneAt
                if (bytesWrittenSincePrune >= PRUNE_BYTES_THRESHOLD || sincePrune >= PRUNE_INTERVAL_MS) {
                    pruneDiskCache(dir, now)
                }
            }
            memory.put(url, bitmap)
            bitmap
        }
    }

    private fun cacheDir(context: Context): File = File(context.cacheDir, "thumbs")

    /** 按最近使用时间淘汰最旧缩略图，把磁盘缓存控制在 128MB 以内。 */
    private fun pruneDiskCache(dir: File, now: Long) {
        synchronized(pruneLock) {
            if (now - lastPruneAt < PRUNE_INTERVAL_MS && bytesWrittenSincePrune < PRUNE_BYTES_THRESHOLD) return
            val files = dir.listFiles { file -> file.isFile && file.name.endsWith(".thumb") }?.toList()
                ?: run {
                    lastPruneAt = now
                    bytesWrittenSincePrune = 0L
                    return
                }
            var total = 0L
            for (file in files) total += file.length()
            if (total > MAX_DISK_CACHE_BYTES) {
                files.sortedBy { it.lastModified() }.forEach { file ->
                    if (total > MAX_DISK_CACHE_BYTES) {
                        val size = file.length()
                        if (file.delete()) total -= size
                    }
                }
            }
            lastPruneAt = now
            bytesWrittenSincePrune = 0L
        }
    }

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