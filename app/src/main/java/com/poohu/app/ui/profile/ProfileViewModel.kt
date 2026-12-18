package com.poohu.app.ui.profile

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.poohu.app.data.hupu.HupuAuthRequiredException
import com.poohu.app.data.hupu.HupuCookieSession
import com.poohu.app.data.hupu.HupuSpaceRepository
import com.poohu.app.data.model.HupuSpaceUser
import com.poohu.app.ui.appContainer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ProfileUiState(
    val isLoggedIn: Boolean = false,
    val isLoadingUser: Boolean = false,
    val user: HupuSpaceUser? = null,
    val userError: String? = null,
)

class ProfileViewModel(
    private val cookieSession: HupuCookieSession,
    private val spaceRepository: HupuSpaceRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(ProfileUiState(isLoggedIn = cookieSession.isLoggedIn.value))
    val uiState: StateFlow<ProfileUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            cookieSession.isLoggedIn.collectLatest { loggedIn ->
                if (!loggedIn) {
                    _uiState.value = ProfileUiState(isLoggedIn = false)
                } else {
                    _uiState.value = ProfileUiState(isLoggedIn = true, isLoadingUser = true)
                    loadUser()
                }
            }
        }
    }

    fun retryLoadUser() {
        val state = _uiState.value
        if (!state.isLoggedIn || state.isLoadingUser) return
        _uiState.update { it.copy(isLoadingUser = true, userError = null) }
        viewModelScope.launch { loadUser() }
    }

    private suspend fun loadUser() {
        // 把 WebView 中最新登录 Cookie 同步进合并 Cookie，再请求个人中心
        runCatching {
            cookieSession.restore()
            cookieSession.capture()
        }
        try {
            val user = spaceRepository.currentUser()
            _uiState.update { state ->
                if (!state.isLoggedIn) state
                else state.copy(isLoadingUser = false, user = user, userError = null)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val message = when (e) {
                is HupuAuthRequiredException -> "登录状态已失效，请重新登录"
                else -> e.message?.takeIf { it.isNotBlank() } ?: "账号信息获取失败"
            }
            _uiState.update { state ->
                if (!state.isLoggedIn) state
                else state.copy(isLoadingUser = false, userError = message)
            }
        }
    }

    fun logout() {
        cookieSession.clear()
    }

    companion object {
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val container = appContainer()
                ProfileViewModel(container.cookieSession, container.spaceRepository)
            }
        }
    }
}