package com.poohu.app.data.settings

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
)