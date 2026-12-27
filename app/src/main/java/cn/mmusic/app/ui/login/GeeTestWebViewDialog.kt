package cn.mmusic.app.ui.login

import android.annotation.SuppressLint
import android.os.Handler
import android.os.Looper
import android.webkit.JavascriptInterface
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import java.util.concurrent.atomic.AtomicBoolean
import java.net.URI

/**
 * App 内 WebView 只承载 GeeTest 4 challenge，成功后把 getValidate() 的字段以
 * JSON（fdsOtp）回传给 Kotlin；手机号/验证码/加密/签名全部走原生接口。
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun GeeTestWebViewDialog(
    captchaId: String,
    sdkUrl: String,
    onSuccess: (String) -> Unit,
    onFailure: (String) -> Unit,
) {
    val context = LocalContext.current
    val successState = rememberUpdatedState(onSuccess)
    val failureState = rememberUpdatedState(onFailure)
    val done = remember { AtomicBoolean(false) }
    val mainHandler = remember { Handler(Looper.getMainLooper()) }
    var webView by remember { mutableStateOf<WebView?>(null) }
    val bridge = remember(captchaId) {
        GeeTestBridge(
            done = done,
            // R-617 SEC-106：只在顶层页仍是 ximalaya 的 https 页面时才接受 bridge 结果。
            onSuccess = { payload ->
                mainHandler.post {
                    val origin = webView?.url
                    android.util.Log.w("mMusic", "geetest success origin=$origin allowed=${isAllowedGeeTestOrigin(origin)}")
                    if (isAllowedGeeTestOrigin(origin)) successState.value(payload)
                    else failureState.value("安全验证来源不可信")
                }
            },
            onFailure = { message ->
                mainHandler.post {
                    val origin = webView?.url
                    android.util.Log.w("mMusic", "geetest failure origin=$origin allowed=${isAllowedGeeTestOrigin(origin)} message=${message?.take(200)}")
                    if (isAllowedGeeTestOrigin(origin)) failureState.value(message)
                    else failureState.value("安全验证来源不可信")
                }
            },
        )
    }

    fun cancel() {
        if (done.compareAndSet(false, true)) failureState.value("安全验证已取消")
    }

    DisposableEffect(captchaId, sdkUrl) {
        val view = WebView(context).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            settings.mixedContentMode = android.webkit.WebSettings.MIXED_CONTENT_NEVER_ALLOW
            settings.setSupportZoom(false)
            settings.builtInZoomControls = false
            settings.loadWithOverviewMode = true
            settings.useWideViewPort = true
            setBackgroundColor(android.graphics.Color.TRANSPARENT)
            addJavascriptInterface(bridge, "AndroidBridge")
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView?, request: android.webkit.WebResourceRequest?): Boolean {
                    // 子 frame（GeeTest 挑战页）允许任何 https；只限制顶层跳转的目标 origin。
                    if (request?.url?.scheme?.lowercase() != "https") return true
                    android.util.Log.w("mMusic", "geetest nav main=${request.isForMainFrame} url=${request.url}")
                    return request.isForMainFrame && !isAllowedGeeTestOrigin(request.url.toString())
                }

                override fun onPageFinished(view: WebView?, url: String?) {
                    android.util.Log.w("mMusic", "geetest pageFinished url=$url allowed=${isAllowedGeeTestOrigin(url)}")
                }
            }
            // R-632：historyUrl 必须给同一 base，否则 loadDataWithBaseURL 后 webView.url = about:blank，
            // R-617 的 origin 检查在验证成功时误判「安全验证来源不可信」。JS location.href 一直是 base。
            val baseUrl = "https://passport.ximalaya.com/"
            loadDataWithBaseURL(
                baseUrl,
                buildGeeTestHtml(captchaId, sdkUrl),
                "text/html",
                "UTF-8",
                baseUrl,
            )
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

    Dialog(
        onDismissRequest = { cancel() },
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.55f))) {
            val current = webView
            if (current != null) {
                AndroidView(factory = { current }, modifier = Modifier.fillMaxSize())
            }
            TextButton(
                onClick = { cancel() },
                modifier = Modifier.align(Alignment.TopEnd),
            ) {
                Text("取消", color = Color.White)
            }
        }
    }
}

/** R-617 SEC-106：GeeTest bridge 结果只接受 https 的 ximalaya 页面。 */
internal fun isAllowedGeeTestOrigin(url: String?): Boolean {
    if (url.isNullOrBlank()) return false
    return runCatching {
        val u = URI(url)
        u.scheme.equals("https", ignoreCase = true) &&
            (u.host.equals("ximalaya.com", ignoreCase = true) ||
                u.host?.endsWith(".ximalaya.com", ignoreCase = true) == true)
    }.getOrDefault(false)
}

private class GeeTestBridge(
    private val done: AtomicBoolean,
    private val onSuccess: (String) -> Unit,
    private val onFailure: (String) -> Unit,
) {
    @JavascriptInterface
    fun onValidate(json: String?) {
        if (!done.compareAndSet(false, true)) return
        val payload = json.orEmpty()
        if (payload.isBlank()) onFailure("安全验证失败，请重试") else onSuccess(payload)
    }

    @JavascriptInterface
    fun onError(message: String?) {
        if (!done.compareAndSet(false, true)) return
        onFailure(message?.takeIf { it.isNotBlank() } ?: "安全验证失败，请重试")
    }
}

private fun buildGeeTestHtml(captchaId: String, sdkUrl: String): String {
    val safeId = captchaId.replace("'", "")
    val safeUrl = sdkUrl.replace("'", "")
    return """
        <!doctype html>
        <html><head><meta charset="utf-8">
        <meta name="viewport" content="width=device-width, initial-scale=1.0">
        <style>html,body{margin:0;padding:0;height:100%;background:transparent}#captcha{width:100%;height:100%}</style>
        <script src="$safeUrl"></script>
        </head><body><div id="captcha"></div>
        <script>
        (function(){
          function fail(message){
            var text = (message && message.msg) ? message.msg : (message ? String(message) : '安全验证失败，请重试');
            AndroidBridge.onError(text);
          }
          window.onerror = function(message){ fail(message || '安全验证加载失败'); };
          if (typeof initGeetest4 !== 'function') { fail('安全验证加载失败'); return; }
          try {
            initGeetest4({captchaId: '$safeId', product: 'bind', language: 'zho', hideSuccess: true}, function(captcha){
              try {
                captcha.appendTo('#captcha');
                if (captcha.onReady) {
                  captcha.onReady(function(){ captcha.showCaptcha(); });
                }
                captcha.onSuccess(function(){
                  var result = captcha.getValidate();
                  if (!result) { fail('安全验证失败，请重试'); return; }
                  if (!result.captcha_id) result.captcha_id = '$safeId';
                  try { captcha.destroy(); } catch (e) {}
                  AndroidBridge.onValidate(JSON.stringify(result));
                });
                captcha.onError(function(error){ fail(error); });
                if (captcha.onClose) captcha.onClose(function(){ AndroidBridge.onError('安全验证已取消'); });
                captcha.showCaptcha();
              } catch (error) { fail(error); }
            });
          } catch (error) { fail(error); }
        })();
        </script>
        </body></html>
    """.trimIndent()
}
