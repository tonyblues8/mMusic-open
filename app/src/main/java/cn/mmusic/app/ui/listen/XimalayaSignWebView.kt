package cn.mmusic.app.ui.listen

import android.annotation.SuppressLint
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.webkit.JavascriptInterface
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.delay
import java.util.concurrent.atomic.AtomicBoolean

/**
 * 隐藏 WebView：加载随包内置的 dws2.0.0.js，生成喜马拉雅 rank/v4/element 需要的 xm-sign。
 * 只通过 bridge 回传签名，不暴露任何业务调用；调用方拿到签名后应立即移除此 WebView。
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun XimalayaSignWebView(
    onSign: (String) -> Unit,
    onError: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val successState = rememberUpdatedState(onSign)
    val errorState = rememberUpdatedState(onError)
    val done = remember { AtomicBoolean(false) }
    val mainHandler = remember { Handler(Looper.getMainLooper()) }
    val bridge = remember {
        XimalayaSignBridge(
            done = done,
            signCallback = { value -> mainHandler.post { successState.value(value) } },
            errorCallback = { message -> mainHandler.post { errorState.value(message) } },
        )
    }
    var webView by remember { mutableStateOf<WebView?>(null) }

    LaunchedEffect(Unit) {
        delay(60_000)
        if (done.compareAndSet(false, true)) {
            Log.w("mMusic", "xm-sign timeout")
            errorState.value("排行榜签名超时，请重试")
        }
    }

    DisposableEffect(Unit) {
        val view = WebView(context).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            // 只加载随包签名的本地 sign.html：关闭文件系统访问与 file:// JS 跨源访问。
            // 资产目录（file:///android_asset）不受 allowFileAccess 影响。
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            @Suppress("DEPRECATION")
            settings.allowFileAccessFromFileURLs = false
            @Suppress("DEPRECATION")
            settings.allowUniversalAccessFromFileURLs = false
            settings.mixedContentMode = android.webkit.WebSettings.MIXED_CONTENT_NEVER_ALLOW
            settings.setSupportZoom(false)
            settings.builtInZoomControls = false
            setBackgroundColor(android.graphics.Color.TRANSPARENT)
            addJavascriptInterface(bridge, "AndroidBridge")
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(
                    view: WebView?,
                    request: android.webkit.WebResourceRequest?,
                ): Boolean = true

            }
            loadUrl("file:///android_asset/ximalaya/sign.html")
        }
        webView = view
        onDispose {
            runCatching {
                view.stopLoading()
                view.removeJavascriptInterface("AndroidBridge")
                view.destroy()
            }
            webView = null
        }
    }

    val current = webView
    if (current != null) {
        AndroidView(factory = { current }, modifier = modifier)
    }
}

private class XimalayaSignBridge(
    private val done: AtomicBoolean,
    private val signCallback: (String) -> Unit,
    private val errorCallback: (String) -> Unit,
) {
    @JavascriptInterface
    fun onSign(sign: String?) {
        if (!done.compareAndSet(false, true)) return
        val value = sign.orEmpty()
        if (value.contains("&&")) signCallback(value) else errorCallback("排行榜签名生成失败")
    }

    @JavascriptInterface
    fun onError(message: String?) {
        Log.w("mMusic", "xm-sign bridge onError: ${message.orEmpty()}")
        if (!done.compareAndSet(false, true)) return
        errorCallback(message?.takeIf { it.isNotBlank() } ?: "排行榜签名生成失败")
    }
}
