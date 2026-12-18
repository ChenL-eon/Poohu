package com.poohu.app.data.model

/** 首页一级标签：推荐保留全站混合流，NBA/CBA/足球顶部带对应赛程，其余仅资讯。 */
enum class HomeTab(val id: String, val label: String) {
    RECOMMEND("recommend", "推荐"),
    NBA("nba", "NBA"),
    CBA("cba", "CBA"),
    FOOTBALL("football", "足球"),
    WALKING_STREET("walking_street", "步行街"),
    GEAR("gear", "装备");

    val hasMatchSection: Boolean
        get() = this == NBA || this == CBA || this == FOOTBALL

    companion object {
        val defaultOrder: List<HomeTab> = entries.toList()

        fun fromId(id: String): HomeTab? = entries.firstOrNull { it.id == id }
    }
}