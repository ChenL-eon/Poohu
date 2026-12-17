package com.poohu.app.data.settings

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.poohu.app.data.repository.SettingsRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException

private val Context.settingsDataStore by preferencesDataStore(name = "poohu_settings")

class DataStoreSettingsRepository(private val context: Context) : SettingsRepository {

    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val SHOW_EXCERPT = booleanPreferencesKey("show_excerpt")
    }

    override val settings: Flow<AppSettings> = context.settingsDataStore.data
        .catch { e ->
            // 文件损坏等读取异常时退回默认值，不让设置页崩溃
            if (e is IOException) emit(emptyPreferences()) else throw e
        }
        .map(::toAppSettings)

    override suspend fun setThemeMode(mode: ThemeMode) {
        context.settingsDataStore.edit { prefs -> prefs[Keys.THEME_MODE] = mode.name }
    }

    override suspend fun setShowExcerpt(enabled: Boolean) {
        context.settingsDataStore.edit { prefs -> prefs[Keys.SHOW_EXCERPT] = enabled }
    }

    private fun toAppSettings(prefs: Preferences): AppSettings = AppSettings(
        themeMode = prefs[Keys.THEME_MODE]
            ?.let { name -> ThemeMode.entries.firstOrNull { it.name == name } }
            ?: ThemeMode.SYSTEM,
        showExcerpt = prefs[Keys.SHOW_EXCERPT] ?: true,
    )
}