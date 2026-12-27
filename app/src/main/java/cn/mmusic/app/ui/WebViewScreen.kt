package cn.mmusic.app.ui

import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView

/** 应用内网页（banner 这类外链不再跳 Chrome，直接在内嵌 WebView 打开） */
@Composable
fun WebViewScreen(url: String, title: String, onBack: () -> Unit) {
    val httpsOnly = url.startsWith("https://", ignoreCase = true)
    if (!httpsOnly) {
        Column(Modifier.fillMaxSize()) {
            cn.mmusic.app.ui.components.AppTopBar(title = title.ifBlank { url }, onBack = onBack)
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("安全策略：App 内网页仅支持 HTTPS 地址")
            }
        }
        return
    }
    var loading by remember { mutableStateOf(true) }
    val appContext = androidx.compose.ui.platform.LocalContext.current
    val webView = remember {
        WebView(appContext).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            settings.mixedContentMode = android.webkit.WebSettings.MIXED_CONTENT_NEVER_ALLOW
            // 网页也强制跟随 App：深色底 + 统一前景色 #F7F7F7（R-153）
            setBackgroundColor(android.graphics.Color.parseColor("#0E0E0E"))
            if (android.os.Build.VERSION.SDK_INT >= 33) {
                runCatching { settings.setAlgorithmicDarkeningAllowed(true) }
            }
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(
                    view: WebView?,
                    request: android.webkit.WebResourceRequest?,
                ): Boolean = request?.url?.scheme?.lowercase() != "https"

                override fun shouldInterceptRequest(
                    view: WebView?,
                    request: android.webkit.WebResourceRequest?,
                ): android.webkit.WebResourceResponse? {
                    if (request?.url?.scheme?.lowercase() == "http") {
                        return android.webkit.WebResourceResponse(
                            "text/plain", "utf-8", 403, "HTTPS only", emptyMap(),
                            java.io.ByteArrayInputStream(ByteArray(0)),
                        )
                    }
                    return null
                }

                override fun onPageFinished(view: WebView?, url: String?) {
                    loading = false
                    // 注入样式：所有 DOM 文字/箭头/链接统一 #F7F7F7，背景压成深色
                    view?.evaluateJavascript(
                        """
                        (function(){
                          var s=document.createElement('style');
                          s.innerHTML='html,body{background:#0E0E0E !important;color:#F7F7F7 !important}' +
                            '*{color:#F7F7F7 !important}' +
                            'a,span,p,div,h1,h2,h3,h4,h5,h6,strong,em,b,i,li,dt,dd,button,input,textarea{color:#F7F7F7 !important;background-color:transparent !important}' +
                            'svg,svg *{fill:#F7F7F7 !important;stroke:#F7F7F7 !important}' +
                            ':root{color-scheme:dark}';
                          document.documentElement.appendChild(s);
                        })();
                        """.trimIndent(),
                        null,
                    )
                }
            }
        }
    }
    Column(Modifier.fillMaxSize()) {
        cn.mmusic.app.ui.components.AppTopBar(title = title.ifBlank { url }, onBack = onBack)
        if (loading) {
            LinearProgressIndicator(Modifier.fillMaxWidth())
        }
        Box(Modifier.fillMaxSize()) {
            AndroidView(
                factory = { webView },
                update = { it.loadUrl(url) },
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}
