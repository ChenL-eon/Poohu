package com.poohu.app.data.model

enum class PostCategory(val label: String) {
    WALKING_STREET("步行街"),
    BASKETBALL("篮球"),
    FOOTBALL("足球"),
    GEAR("装备"),
}

data class Post(
    val id: Long,
    val category: PostCategory,
    val title: String,
    val excerpt: String,
    val author: String,
    val publishedAt: String,
    val views: Int,
    val replies: Int,
    val likes: Int,
    val isPinned: Boolean = false,
    val isHot: Boolean = false,
    /** 虎扑真实专区名，如「篮球资讯」「步行街主干道」；假数据可为空。 */
    val topic: String = "",
    /** 作者头像地址，按需补齐；假数据可为空。 */
    val avatar: String = "",
    /** 列表缩略图地址（虎扑 SSR 的 cover / 步行街首图），无图帖子为空。 */
    val cover: String = "",
)

/** 列表帖子的作者信息（列表 SSR 不带作者，需要按 tid 单独补取）。 */
data class PostAuthor(
    val name: String,
    val avatar: String = "",
)