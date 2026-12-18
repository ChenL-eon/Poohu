package com.poohu.app.ui.components

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

/**
 * 轻量队徽图片加载器：内存 LruCache + 简单下载，避免为了几十个队徽引入整套图片库。
 * 只用于小尺寸图标（队徽），没有磁盘缓存，应用重启后会重新拉取。
 */
object TeamLogoLoader {

    private const val MAX_LOGOS = 80
    private const val USER_AGENT =
        "Mozilla/5.0 (Linux; Android 14; Poohu/1.0) AppleWebKit/537.36 Chrome/124 Mobile Safari/537.36"

    private val cache = LruCache<String, Bitmap>(MAX_LOGOS)

    fun cached(url: String): Bitmap? = cache.get(url)

    suspend fun load(url: String): Bitmap? {
        cache.get(url)?.let { return it }
        return withContext(Dispatchers.IO) {
            cache.get(url)?.let { return@withContext it }
            runCatching {
                val connection = (URL(url).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 8_000
                    readTimeout = 10_000
                    setRequestProperty("Accept", "image/*")
                    setRequestProperty("User-Agent", USER_AGENT)
                }
                try {
                    if (connection.responseCode !in 200..299) return@runCatching null
                    val bytes = connection.inputStream.use { it.readBytes() }
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                } finally {
                    connection.disconnect()
                }
            }.getOrNull()?.also { bitmap ->
                cache.put(url, bitmap)
            }
        }
    }
}