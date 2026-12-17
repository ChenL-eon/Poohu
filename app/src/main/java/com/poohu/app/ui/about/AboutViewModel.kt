package com.poohu.app.ui.about

import android.app.Application
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.poohu.app.data.repository.UpdateRepository
import com.poohu.app.data.update.AppUpdate
import com.poohu.app.ui.appContainer
import com.poohu.app.ui.util.appVersionName
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** 检查更新的状态机：空闲 → 检查中 → 有结果（已是最新 / 有新版本 / 失败）→ 关闭弹窗回到空闲。 */
sealed interface UpdateCheckState {
    data object Idle : UpdateCheckState
    data object Checking : UpdateCheckState
    data class UpToDate(val currentVersion: String) : UpdateCheckState
    data class UpdateAvailable(val update: AppUpdate) : UpdateCheckState
    data class Failed(val message: String) : UpdateCheckState
}

data class AboutUiState(
    val versionName: String = "",
    val updateState: UpdateCheckState = UpdateCheckState.Idle,
)

class AboutViewModel(
    private val updateRepository: UpdateRepository,
    versionName: String,
) : ViewModel() {

    private val _uiState = MutableStateFlow(AboutUiState(versionName = versionName))
    val uiState: StateFlow<AboutUiState> = _uiState.asStateFlow()

    fun checkForUpdate() {
        if (_uiState.value.updateState is UpdateCheckState.Checking) return
        val current = _uiState.value.versionName
        _uiState.update { it.copy(updateState = UpdateCheckState.Checking) }
        viewModelScope.launch {
            try {
                val update = updateRepository.checkForUpdate(current)
                _uiState.update {
                    it.copy(
                        updateState = if (update != null) {
                            UpdateCheckState.UpdateAvailable(update)
                        } else {
                            UpdateCheckState.UpToDate(current)
                        },
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(updateState = UpdateCheckState.Failed(e.message ?: "网络异常"))
                }
            }
        }
    }

    /** 关闭结果弹窗 / 提示后回到空闲状态。 */
    fun dismissUpdateResult() {
        _uiState.update { it.copy(updateState = UpdateCheckState.Idle) }
    }

    companion object {
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val app = this[APPLICATION_KEY] as Application
                AboutViewModel(
                    updateRepository = appContainer().updateRepository,
                    versionName = app.appVersionName(),
                )
            }
        }
    }
}