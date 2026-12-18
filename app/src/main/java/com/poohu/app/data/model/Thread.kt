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
    val fid: String = "",
    val topicId: String = "",
    val isLocked: Boolean = false,
)

/** 帖子回复楼层。 */
data class HupuThreadReply(
    val pid: String,
    val floor: Int,
    val authorName: String,
    val authorPuid: String = "",
    val avatarUrl: String?,
    val contentHtml: String,
    val createdAtText: String,
    val location: String?,
    val lights: Int,
    val subReplyCount: Int,
    val isStarter: Boolean,
    val quoteAuthor: String? = null,
    val quoteContentHtml: String? = null,
    /** 本地点亮态（虎扑 SSR 不返回当前用户是否已点亮）。 */
    val isLit: Boolean = false,
)

/** 楼中楼子回复（m.hupu.com/api/v2/bbs-reply-detail）。 */
data class HupuSubReply(
    val pid: String,
    val authorName: String,
    val authorPuid: String = "",
    val avatarUrl: String?,
    val contentHtml: String,
    val createdAtText: String,
    val location: String? = null,
    val lights: Int = 0,
    val nestedCount: Int = 0,
    val isStarter: Boolean = false,
    val quoteAuthor: String? = null,
    val quoteContentHtml: String? = null,
    val isLit: Boolean = false,
)

/** 一层楼中楼分页数据。 */
data class HupuFloorReplies(
    val parentPid: String,
    val replies: List<HupuSubReply>,
    val hasMore: Boolean,
)