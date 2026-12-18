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
)