package com.poohu.app.ui.login

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.poohu.app.data.hupu.HupuCookieSession
import com.poohu.app.ui.appContainer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class LoginViewModel(private val cookieSession: HupuCookieSession) : ViewModel() {

    private val _saved = MutableStateFlow(false)

    /** 本次登录页是否已经捕获到有效登录态（避免页面多次回调重复处理） */
    val saved: StateFlow<Boolean> = _saved.asStateFlow()

    fun restoreSession() {
        cookieSession.restore()
    }

    /** 从 WebView 的 Cookie 里检测并保存登录态，检测到 ua cookie 返回 true。 */
    fun captureLogin(): Boolean {
        if (_saved.value) return false
        val authenticated = cookieSession.capture()
        if (authenticated) _saved.value = true
        return authenticated
    }

    companion object {
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                LoginViewModel(appContainer().cookieSession)
            }
        }
    }
}