package com.poohu.app.data.model

/**
 * 虎扑评分与评论业务模型。
 * 数据来源：虎扑评分树 / 评论列表接口，字段映射参考 Miaopu（GPL-3.0）。
 */

/** 评分对象：一场比赛下的球员（或其它可评分项）。 */
data class RatingTarget(
    val outBizType: String,
    val outBizNo: String,
    val name: String,
    val description: String?,
    val imageUrl: String?,
    val scoreAverage: Double,
    val scoreCount: Int,
    val commentCount: Int,
    val userScore: Int,
    val canScore: Boolean,
    val canComment: Boolean,
    val scoreDistribution: Map<Int, Int>,
    val teamId: String? = null,
    val category: String? = null,
) {
    /** 虎扑打分取偶数 2/4/6/8/10，展示时换算成 2~10 分。 */
    val displayScore: String
        get() = if (scoreCount > 0) String.format(java.util.Locale.US, "%.1f", scoreAverage) else "暂无"
}

/** 比赛详情页顶部的评分树。 */
data class MatchRatingDetail(
    val title: String,
    val description: String?,
    val targets: List<RatingTarget>,
)

/** 单个评分对象的详情（含热评摘要）。 */
data class RatingTargetDetail(
    val target: RatingTarget,
    val hotCommentPreviews: List<HupuComment>,
)

/** 一条评论或回复。 */
data class HupuComment(
    val id: String,
    val subjectId: String,
    val author: String,
    val avatarUrl: String?,
    val content: String,
    val date: String,
    val location: String?,
    val score: Int,
    val lightCount: Int,
    val hasLight: Boolean,
    val replyCount: Int,
    val previewReplies: List<HupuComment> = emptyList(),
    val parentCommentId: String? = null,
    val parentAuthor: String? = null,
    val publishTime: Long? = null,
    val imageUrls: List<String> = emptyList(),
)

/** 一页评论列表。 */
data class CommentPage(
    val comments: List<HupuComment>,
    val totalCount: Int,
    val nextPublishTime: Long?,
    val hasMore: Boolean,
)

/** 回复目标：parentId 是被回复的那条评论（可以是顶级评论，也可以是楼中楼回复）。 */
data class ReplyTarget(
    val rootCommentId: String,
    val parentCommentId: String,
    val author: String,
)