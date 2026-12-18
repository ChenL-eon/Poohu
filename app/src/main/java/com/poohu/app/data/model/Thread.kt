package com.poohu.app.data.model

/** 帖子详情（原生页）主楼数据。 */
data class HupuThreadDetail(
    val tid: String,
    val title: String,
    val topicName: String,
    val authorName: String,
    val authorAvatarUrl: String?,
    val createdAtText: String,
    val location: String?,
    val viewCount: Int,
    val replyCount: Int,
    val lightCount: Int,
    val contentHtml: String,
    val replies: List<HupuThreadReply>,
    val page: Int,
    val totalPages: Int,
)

/** 帖子回复楼层。 */
data class HupuThreadReply(
    val pid: String,
    val floor: Int,
    val authorName: String,
    val avatarUrl: String?,
    val contentHtml: String,
    val createdAtText: String,
    val location: String?,
    val lights: Int,
    val subReplyCount: Int,
    val isStarter: Boolean,
    val quoteAuthor: String? = null,
    val quoteContentHtml: String? = null,
)