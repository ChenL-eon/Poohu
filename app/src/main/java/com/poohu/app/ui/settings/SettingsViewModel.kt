package com.poohu.app.ui.settings

import android.app.Application
import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.poohu.app.data.repository.SettingsRepository
import com.poohu.app.data.settings.AppSettings
import com.poohu.app.data.settings.ThemeMode
import com.poohu.app.ui.appContainer
import com.poohu.app.ui.util.appVersionName
import com.poohu.app.ui.util.formatBytes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

data class SettingsUiState(
    val settings: AppSettings = AppSettings(),
    val versionName: String = "",
    val cacheSizeBytes: Long = 0L,
    val isClearingCache: Boolean = false,
    /** 一次性提示，UI 弹出 Toast 后调用 onMessageShown 清掉 */
    val message: String? = null,
)

class SettingsViewModel(
    private val settingsRepository: SettingsRepository,
    private val appContext: Context,
) : ViewModel() {

    private val _uiState = MutableStateFlow(SettingsUiState(versionName = appContext.appVersionName()))
    val uiState: StateFlow<SettingsUiState> = _uiState.asStateFlow()

    init {
        // 订阅持久化的设置：无论从界面改还是以后别处改，这里都会同步到最新值
        viewModelScope.launch {
            settingsRepository.settings.collect { settings ->
                _uiState.update { it.copy(settings = settings) }
            }
        }
        refreshCacheSize()
    }

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { settingsRepository.setThemeMode(mode) }
    }

    fun setShowExcerpt(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setShowExcerpt(enabled) }
    }

    fun clearCache() {
        if (_uiState.value.isClearingCache) return
        _uiState.update { it.copy(isClearingCache = true) }
        viewModelScope.launch {
            val freed = withContext(Dispatchers.IO) {
                val before = cacheSizeOf(appContext.cacheDir)
                appContext.cacheDir.listFiles()?.forEach { it.deleteRecursively() }
                val after = cacheSizeOf(appContext.cacheDir)
                (before - after).coerceAtLeast(0L)
            }
            val remaining = withContext(Dispatchers.IO) { cacheSizeOf(appContext.cacheDir) }
            _uiState.update {
                it.copy(
                    isClearingCache = false,
                    cacheSizeBytes = remaining,
                    message = if (freed > 0) "已清除 ${formatBytes(freed)} 缓存" else "没有可清理的缓存",
                )
            }
        }
    }

    fun onMessageShown() {
        _uiState.update { it.copy(message = null) }
    }

    private fun refreshCacheSize() {
        viewModelScope.launch {
            val size = withContext(Dispatchers.IO) { cacheSizeOf(appContext.cacheDir) }
            _uiState.update { it.copy(cacheSizeBytes = size) }
        }
    }

    companion object {
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val app = this[APPLICATION_KEY] as Application
                SettingsViewModel(
                    settingsRepository = appContainer().settingsRepository,
                    appContext = app.applicationContext,
                )
            }
        }
    }
}

/** 递归统计目录下所有文件的总字节数。 */
private fun cacheSizeOf(dir: File?): Long =
    dir?.walkTopDown()?.filter { it.isFile }?.sumOf { it.length() } ?: 0L