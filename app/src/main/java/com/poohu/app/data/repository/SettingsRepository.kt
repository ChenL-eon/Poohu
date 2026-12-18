package com.poohu.app.data.repository

import com.poohu.app.data.model.HomeTab
import com.poohu.app.data.settings.AppSettings
import com.poohu.app.data.settings.ThemeMode
import kotlinx.coroutines.flow.Flow

interface SettingsRepository {
    /** 设置变化流：一旦写入会立刻发射最新值，UI 直接订阅即可。 */
    val settings: Flow<AppSettings>

    suspend fun setThemeMode(mode: ThemeMode)

    suspend fun setShowExcerpt(enabled: Boolean)

    /** 保存首页标签顺序与隐藏项 */
    suspend fun setHomeTabConfig(order: List<HomeTab>, hidden: Set<HomeTab>)
}