package com.poohu.app.ui.profile

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.poohu.app.data.hupu.HupuCookieSession
import com.poohu.app.ui.appContainer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class ProfileUiState(
    val isLoggedIn: Boolean = false,
)

class ProfileViewModel(private val cookieSession: HupuCookieSession) : ViewModel() {

    private val _uiState = MutableStateFlow(ProfileUiState(isLoggedIn = cookieSession.isLoggedIn.value))
    val uiState: StateFlow<ProfileUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            cookieSession.isLoggedIn.collect { loggedIn ->
                _uiState.value = ProfileUiState(isLoggedIn = loggedIn)
            }
        }
    }

    fun logout() {
        cookieSession.clear()
    }

    companion object {
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                ProfileViewModel(appContainer().cookieSession)
            }
        }
    }
}