package com.poohu.app.ui.web

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.poohu.app.PoohuApplication
import com.poohu.app.data.hupu.HupuUrls

/**
 * 虎扑帖子详情：内嵌官方移动网页，复用本机保存的虎扑登录 Cookie。
 * 仅允许在虎扑相关域名内跳转，避免离开应用站点。
 */
@Composable
fun HupuThreadWebRoute(
    tid: String,
    title: String,
    onBack: () -> Unit,
) {
    var webView by remember { mutableStateOf<WebView?>(null) }
    var loading by remember { mutableStateOf(true) }
    var progress by remember { mutableIntStateOf(0) }
    var canGoBack by remember { mutableStateOf(false) }
    var pageTitle by remember(tid) { mutableStateOf(title.ifBlank { "帖子详情" }) }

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
                        .padding(start = 4.dp, end = 12.dp, top = 6.dp, bottom = 6.dp),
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
                            text = pageTitle,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = "虎扑原帖",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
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
                (ctx.applicationContext as PoohuApplication).container.cookieSession.restore()
                createThreadWebView(
                    context = ctx,
                    onProgress = { value ->
                        progress = value
                        loading = value < 100
                    },
                    onPageFinished = { view, _ ->
                        loading = false
                        canGoBack = view.canGoBack()
                        view.title?.takeIf { it.isNotBlank() }?.let { pageTitle = it }
                    },
                    onPageStarted = { loading = true },
                ).also { created ->
                    webView = created
                    // 等待 WebView 完成首次布局后再加载，确保页面拿到正确视口
                    val listener = object : ViewTreeObserver.OnGlobalLayoutListener {
                        override fun onGlobalLayout() {
                            if (created.width > 0 && created.height > 0) {
                                created.viewTreeObserver.removeOnGlobalLayoutListener(this)
                                created.loadUrl("https://m.hupu.com/bbs/$tid.html")
                            }
                        }
                    }
                    created.viewTreeObserver.addOnGlobalLayoutListener(listener)
                }
            },
            update = { view ->
                canGoBack = view.canGoBack()
            },
        )
    }
}

@SuppressLint("SetJavaScriptEnabled")
private fun createThreadWebView(
    context: android.content.Context,
    onProgress: (Int) -> Unit,
    onPageStarted: () -> Unit,
    onPageFinished: (WebView, String?) -> Unit,
): WebView {
    val cookieManager = CookieManager.getInstance().apply { setAcceptCookie(true) }
    return WebView(context).apply {
        settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            allowFileAccess = false
            allowContentAccess = false
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            javaScriptCanOpenWindowsAutomatically = false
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
                return !HupuUrls.isTrustedWebUrl(request?.url?.toString())
            }

            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                super.onPageStarted(view, url, favicon)
                onPageStarted()
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                // 虎扑移动端帖子页用 100vh 做滚动容器，在 WebView 中可能算出 0 高度导致正文空白
                view?.evaluateJavascript(
                    "(function(){if(document.getElementById('poohu-web-fix'))return;var s=document.createElement('style');s.id='poohu-web-fix';s.textContent='html,body{height:auto!important;overflow-y:auto!important}[class*=\"index_hp-m-post-page\"]{height:auto!important;overflow-y:visible!important}';document.head.appendChild(s);})()",
                    null,
                )
                onPageFinished(view ?: this@apply, url)
            }
        }
    }
}