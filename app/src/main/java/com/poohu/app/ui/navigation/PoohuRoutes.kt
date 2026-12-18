package com.poohu.app.ui.navigation

import android.net.Uri

/** 非一级页面的路由。 */
object PoohuRoutes {
    const val SETTINGS = "settings"
    const val ABOUT = "about"
    const val LOGIN = "login"
    const val MATCH_DETAIL = "match_detail?url={url}"

    fun matchDetail(detailUrl: String): String = "match_detail?url=${Uri.encode(detailUrl)}"
}