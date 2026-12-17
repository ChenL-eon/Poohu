package com.poohu.app.data.model

data class UserProfile(
    val nickname: String,
    val hupuId: String,
    val level: Int,
    val signature: String,
    val joinedDays: Int,
    val following: Int,
    val followers: Int,
    val postCount: Int,
    val replyCount: Int,
)