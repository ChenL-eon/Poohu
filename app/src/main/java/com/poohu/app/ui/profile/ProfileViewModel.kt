package com.poohu.app.ui.profile

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.poohu.app.data.hupu.HupuCookieSession
import com.poohu.app.data.model.UserProfile
import com.poohu.app.data.repository.UserRepository
import com.poohu.app.ui.appContainer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ProfileUiState(
    val isLoading: Boolean = true,
    val profile: UserProfile? = null,
    val isLoggedIn: Boolean = false,
)

class ProfileViewModel(
    private val repository: UserRepository,
    private val cookieSession: HupuCookieSession,
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        ProfileUiState(isLoggedIn = cookieSession.isLoggedIn.value),
    )
    val uiState: StateFlow<ProfileUiState> = _uiState.asStateFlow()

    init {
        load()
        viewModelScope.launch {
            cookieSession.isLoggedIn.collect { loggedIn ->
                _uiState.update { it.copy(isLoggedIn = loggedIn) }
            }
        }
    }

    fun logout() {
        cookieSession.clear()
    }

    private fun load() {
        viewModelScope.launch {
            try {
                val profile = repository.getProfile()
                _uiState.update { it.copy(isLoading = false, profile = profile) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update { it.copy(isLoading = false, profile = null) }
            }
        }
    }

    companion object {
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val container = appContainer()
                ProfileViewModel(container.userRepository, container.cookieSession)
            }
        }
    }
}