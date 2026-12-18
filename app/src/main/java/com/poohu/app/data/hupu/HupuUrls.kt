package com.poohu.app.data.hupu

import java.net.URI
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

/**
 * 虎扑相关的地址与 Cookie 域名。
 * 登录与赛程的接口设计参考了 Miaopu（https://github.com/KiritoXDone/Miaopu，GPL-3.0）。
 */
object HupuUrls {
    const val SCHEDULE_BASE = "https://match-api.hupu.com"
    const val DETAIL_BASE = "https://offline-download.hupu.com/online/prod/310016/detail.html"
    private const val PASSPORT_BASE = "https://passport.hupu.com/v2/login"

    /** 登录态 Cookie 可能出现、也需要写回 WebView 的域名。 */
    val cookieOrigins = listOf(
        "https://hupu.com",
        "https://passport.hupu.com",
        "https://offline-download.hupu.com",
        "https://games.mobileapi.hupu.com",
        "https://match-api.hupu.com",
        "https://bbs.mobileapi.hupu.com",
    )

    fun loginUrl(returnUrl: String = DETAIL_BASE): String {
        val encoded = encode(returnUrl)
        return "$PASSPORT_BASE?phone=1&jumpurl=$encoded&from=$encoded#/"
    }

    /** 公开只读赛程接口：不需要 Cookie，按 businessId（nba / cba / epl / commonhotsports ...）拉取。 */
    fun scheduleUrl(businessId: String): String =
        "$SCHEDULE_BASE/1/8.2.10/matchallapi/bff/standard/getScheduleListByTagForH5" +
            "?businessType=common&businessId=${encode(businessId)}&datasource=navigation"

    /** WebView 只允许停留在虎扑及虎扑图片相关域名，避免登录页被带到第三方站点。 */
    fun isTrustedWebUrl(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        val uri = runCatching { URI(url) }.getOrNull() ?: return false
        if (uri.scheme != "https") return false
        val host = uri.host?.lowercase() ?: return false
        return host == "hupu.com" ||
            host.endsWith(".hupu.com") ||
            host == "hoopchina.com.cn" ||
            host.endsWith(".hoopchina.com.cn")
    }

    private fun encode(value: String): String =
        URLEncoder.encode(value, StandardCharsets.UTF_8.toString())
}