package com.poohu.app.ui.navigation

import android.net.Uri

/** 非一级页面的路由。 */
object PoohuRoutes {
    const val SETTINGS = "settings"
    const val ABOUT = "about"
    const val LOGIN = "login"
    const val MATCH_DETAIL = "match_detail?url={url}"
    const val RATING_DETAIL = "rating_detail?type={type}&no={no}&name={name}"

    fun matchDetail(detailUrl: String): String = "match_detail?url=${Uri.encode(detailUrl)}"

    fun ratingDetail(outBizType: String, outBizNo: String, name: String): String =
        "rating_detail?type=${Uri.encode(outBizType)}&no=${Uri.encode(outBizNo)}&name=${Uri.encode(name)}"
}