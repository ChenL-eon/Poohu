package com.poohu.app.data.hupu

import android.content.Context
import android.webkit.CookieManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * 虎扑登录态管理：
 * 登录走官方网页（WebView），登录成功后从 CookieManager 抓取虎扑各域名的 Cookie，
 * 合并成一条 Cookie header 加密保存；发请求时按需读取。是否登录以 Cookie 里是否存在非空的 `ua` 字段为准。
 * 思路参考 Miaopu（GPL-3.0）。
 */
class HupuCookieSession(context: Context) {
    private val secureStore = SecureCookieStore(context.applicationContext)
    private val loadLock = Any()

    // 延迟到真正用到 WebView Cookie 时再初始化，避免应用启动就拉起 Chromium
    private val cookieManager: CookieManager by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        CookieManager.getInstance().apply { setAcceptCookie(true) }
    }

    private val _isLoggedIn = MutableStateFlow(false)
    val isLoggedIn: StateFlow<Boolean> = _isLoggedIn.asStateFlow()

    @Volatile
    private var loaded = false

    @Volatile
    private var cachedHeader = ""

    @Volatile
    private var syncedToWebView = false

    /** 应用启动时读取本地保存的登录态（只读 prefs + 解密，不触碰 WebView）。 */
    fun preload() {
        val header = ensureLoaded()
        _isLoggedIn.value = header.isNotBlank() && isAuthenticated(header)
    }

    /** 把已保存的 Cookie 写回 WebView，打开登录页时保持原有登录态。 */
    fun restore() {
        val stored = ensureLoaded()
        if (stored.isBlank() || syncedToWebView) return
        val manager = cookieManager
        splitCookieHeader(stored).forEach { cookie ->
            HupuUrls.cookieOrigins.forEach { origin -> manager.setCookie(origin, cookie) }
        }
        manager.flush()
        syncedToWebView = true
    }

    /**
     * 从 WebView 的 CookieManager 读取虎扑各域名的 Cookie 并合并。
     * 检测到有效登录态（存在 ua）才写入加密存储并返回 true。
     */
    fun capture(): Boolean {
        val manager = cookieManager
        val merged = linkedMapOf<String, String>()
        HupuUrls.cookieOrigins.forEach { origin ->
            splitCookieHeader(manager.getCookie(origin).orEmpty()).forEach { cookie ->
                val name = cookie.substringBefore('=').trim()
                if (name.isNotBlank()) merged[name] = cookie
            }
        }
        if (merged.isEmpty()) return false
        val header = merged.values.joinToString("; ")
        val authenticated = isAuthenticated(header)
        if (authenticated) {
            secureStore.write(header)
            synchronized(loadLock) {
                cachedHeader = header
                loaded = true
                syncedToWebView = true
            }
            _isLoggedIn.value = true
        }
        manager.flush()
        return authenticated
    }

    /** 给业务请求拼接 Cookie 头用；未登录返回空串。 */
    fun cookieHeader(): String = ensureLoaded()

    /** 退出登录：清内存缓存、清加密存储、清 WebView Cookie。 */
    fun clear() {
        synchronized(loadLock) {
            cachedHeader = ""
            loaded = true
            syncedToWebView = false
        }
        _isLoggedIn.value = false
        secureStore.clear()
        val manager = cookieManager
        manager.removeAllCookies { manager.flush() }
    }

    private fun ensureLoaded(): String {
        if (loaded) return cachedHeader
        return synchronized(loadLock) {
            if (loaded) return@synchronized cachedHeader
            val stored = secureStore.read().orEmpty()
            cachedHeader = stored
            loaded = true
            stored
        }
    }

    companion object {
        fun splitCookieHeader(header: String): List<String> {
            if (header.isBlank()) return emptyList()
            val result = ArrayList<String>()
            var start = 0
            val length = header.length
            while (start <= length) {
                val end = header.indexOf(';', start).let { if (it < 0) length else it }
                var s = start
                var e = end
                while (s < e && header[s].isWhitespace()) s++
                while (e > s && header[e - 1].isWhitespace()) e--
                if (s < e) {
                    val eq = header.indexOf('=', s)
                    if (eq > s && eq < e) {
                        var keyEnd = eq
                        while (keyEnd > s && header[keyEnd - 1].isWhitespace()) keyEnd--
                        if (keyEnd > s) result.add(header.substring(s, e))
                    }
                }
                start = end + 1
            }
            return result
        }

        /** 虎扑登录后的 Cookie 里会有 ua 字段，用它作为是否已登录的判断依据。 */
        fun isAuthenticated(header: String): Boolean {
            if (header.isBlank()) return false
            var start = 0
            val length = header.length
            while (start <= length) {
                val end = header.indexOf(';', start).let { if (it < 0) length else it }
                var s = start
                var e = end
                while (s < e && header[s].isWhitespace()) s++
                while (e > s && header[e - 1].isWhitespace()) e--
                if (s < e) {
                    val eq = header.indexOf('=', s)
                    if (eq > s && eq < e) {
                        var keyEnd = eq
                        while (keyEnd > s && header[keyEnd - 1].isWhitespace()) keyEnd--
                        if (keyEnd - s == 2 && header.regionMatches(s, "ua", 0, 2, ignoreCase = true)) {
                            var valueStart = eq + 1
                            while (valueStart < e && header[valueStart].isWhitespace()) valueStart++
                            if (valueStart < e) return true
                        }
                    }
                }
                start = end + 1
            }
            return false
        }
    }
}