package com.poohu.app.data.model

/**
 * 「我的」页内容数据模型：
 * 我的帖子 / 我的回复 / 我的收藏来自虎扑 PC 个人中心接口；
 * 浏览历史仅保存在本机。
 */
data class HupuSpaceUser(
    val euid: String,
    val name: String = "",
    val avatar: String = "",
)

data class SpaceThreadItem(
    val tid: String,
    val title: String,
    val forumName: String = "",
    val topicName: String = "",
    val replies: Int = 0,
    val recommendNum: Int = 0,
    val createdAtText: String = "",
    val summary: String = "",
    val cover: String? = null,
) {
    val badge: String
        get() = listOf(forumName, topicName).firstOrNull { it.isNotBlank() }.orEmpty()
}

data class SpaceReplyItem(
    val pid: String,
    val tid: String,
    val title: String = "",
    val content: String = "",
    val formatTime: String = "",
    val lights: Int = 0,
    val cover: String? = null,
)

enum class HistoryType(val label: String) {
    MATCH("比赛"),
    PLAYER("评分"),
    THREAD("帖子"),
}

/**
 * 本地浏览历史条目。
 * - MATCH: target 为详情页 URL
 * - PLAYER: target=outBizType, secondary=outBizNo, tertiary=name
 * - THREAD: target=tid
 */
data class HistoryEntry(
    val id: String,
    val type: HistoryType,
    val title: String,
    val subtitle: String,
    val target: String,
    val secondary: String = "",
    val tertiary: String = "",
    val viewedAt: Long,
)