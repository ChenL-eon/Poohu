package com.poohu.app.ui.login

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.viewmodel.compose.viewModel
import com.poohu.app.data.hupu.HupuUrls

/**
 * 虎扑登录页：内嵌虎扑官方 passport 登录页（WebView），
 * 用户在官方页面输入账号，登录成功后从 CookieManager 抓取 ua cookie 加密保存。
 * 登录实现思路参考 Miaopu（https://github.com/KiritoXDone/Miaopu，GPL-3.0）。
 */
@Composable
fun LoginRoute(
    onBack: () -> Unit,
    onLoginSuccess: () -> Unit,
    viewModel: LoginViewModel = viewModel(factory = LoginViewModel.Factory),
) {
    val saved by viewModel.saved.collectAsState()
    val context = LocalContext.current

    var webView by remember { mutableStateOf<WebView?>(null) }
    var loading by remember { mutableStateOf(true) }
    var progress by remember { mutableIntStateOf(0) }
    var canGoBack by remember { mutableStateOf(false) }

    fun reportSuccess() {
        Toast.makeText(context, "虎扑登录成功", Toast.LENGTH_SHORT).show()
        onLoginSuccess()
    }

    fun tryCapture() {
        if (viewModel.captureLogin()) reportSuccess()
    }

    fun manualCapture() {
        if (viewModel.captureLogin()) {
            reportSuccess()
        } else {
            Toast.makeText(context, "未检测到登录状态，请先完成登录", Toast.LENGTH_SHORT).show()
        }
    }

    BackHandler(enabled = canGoBack) {
        webView?.goBack()
    }

    DisposableEffect(Unit) {
        onDispose {
            webView?.let { view ->
                view.stopLoading()
                (view.parent as? ViewGroup)?.removeView(view)
                view.destroy()
            }
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Surface(color = MaterialTheme.colorScheme.surface, shadowElevation = 1.dp) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 4.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "返回",
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "登录虎扑",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = "仅在虎扑官方页面输入账号信息",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Spacer(Modifier.width(4.dp))
                    TextButton(onClick = { manualCapture() }, enabled = !saved) {
                        Text("完成登录")
                    }
                }
                if (loading && progress in 0..99) {
                    LinearProgressIndicator(
                        progress = { progress / 100f },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }

        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                viewModel.restoreSession()
                createHupuWebView(
                    context = ctx,
                    onProgress = { value ->
                        progress = value
                        loading = value < 100
                    },
                    onPageFinished = { view, url ->
                        loading = false
                        canGoBack = view.canGoBack()
                        if (HupuUrls.isTrustedWebUrl(url)) tryCapture()
                    },
                    onPageStarted = { loading = true },
                ).also { created ->
                    webView = created
                    created.loadUrl(HupuUrls.loginUrl())
                }
            },
            update = { view ->
                canGoBack = view.canGoBack()
            },
        )
    }
}

@SuppressLint("SetJavaScriptEnabled")
private fun createHupuWebView(
    context: android.content.Context,
    onProgress: (Int) -> Unit,
    onPageStarted: () -> Unit,
    onPageFinished: (WebView, String?) -> Unit,
): WebView {
    val cookieManager = CookieManager.getInstance().apply {
        setAcceptCookie(true)
    }
    return WebView(context).apply {
        settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            allowFileAccess = false
            allowContentAccess = false
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            javaScriptCanOpenWindowsAutomatically = true
            userAgentString = userAgentString + " Poohu/0.0.2"
        }
        cookieManager.setAcceptThirdPartyCookies(this, true)
        webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                onProgress(newProgress)
            }
        }
        webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                val url = request?.url?.toString()
                // 只允许留在虎扑 https 域名内，其余链接一律拦截
                return !HupuUrls.isTrustedWebUrl(url)
            }

            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                super.onPageStarted(view, url, favicon)
                onPageStarted()
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                onPageFinished(view ?: this@apply, url)
            }
        }
    }
}