package com.poohu.app.ui.navigation

import android.net.Uri

/** 非一级页面的路由。 */
object PoohuRoutes {
    const val SETTINGS = "settings"
    const val ABOUT = "about"
    const val LOGIN = "login"
    const val MY_POSTS = "my_posts"
    const val MY_REPLIES = "my_replies"
    const val MY_FAVORITES = "my_favorites"
    const val HISTORY = "history"
    const val THREAD_DETAIL = "thread_detail?tid={tid}&title={title}"
    const val MATCH_DETAIL = "match_detail?url={url}"
    const val RATING_DETAIL = "rating_detail?type={type}&no={no}&name={name}"

    fun threadDetail(tid: String, title: String): String =
        "thread_detail?tid=${Uri.encode(tid)}&title=${Uri.encode(title)}"

    fun matchDetail(detailUrl: String): String = "match_detail?url=${Uri.encode(detailUrl)}"

    fun ratingDetail(outBizType: String, outBizNo: String, name: String): String =
        "rating_detail?type=${Uri.encode(outBizType)}&no=${Uri.encode(outBizNo)}&name=${Uri.encode(name)}"
}