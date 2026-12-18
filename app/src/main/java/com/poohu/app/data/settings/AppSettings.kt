package com.poohu.app.data.settings

import com.poohu.app.data.model.HomeTab

enum class ThemeMode(val label: String) {
    SYSTEM("跟随系统"),
    LIGHT("浅色"),
    DARK("深色"),
}

/** 用户可配置项，全部持久化在 DataStore 里。 */
data class AppSettings(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    /** 首页帖子卡片是否显示摘要 */
    val showExcerpt: Boolean = true,
    /** 首页标签顺序（包含被隐藏的标签，方便恢复显示时保持原位置） */
    val homeTabOrder: List<HomeTab> = HomeTab.defaultOrder,
    /** 首页标签中被隐藏的部分 */
    val hiddenHomeTabs: Set<HomeTab> = emptySet(),
)