package cn.mmusic.app.ui.login

import android.graphics.BitmapFactory
import android.util.Base64
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import cn.mmusic.app.data.ximalaya.XimalayaApi
import cn.mmusic.app.data.ximalaya.XimalayaCrypto
import cn.mmusic.app.data.ximalaya.XimalayaLoginException
import cn.mmusic.app.data.ximalaya.XimalayaStore
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** 扫码登录/等待状态的轮询间隔；官方 web 页面约 1 秒轮询一次。 */
private const val QR_POLL_INTERVAL_MS = 1_500L

/** 二维码客户端兜底有效期；过期状态码未实测，不写死，只用倒计时/刷新兜底。 */
private const val QR_TTL_SECONDS = 180

private const val CODE_IDLE_MS = 600L
private const val MIN_CODE_LENGTH = 4
private const val MAX_CODE_LENGTH = 8

private const val GEETEST_H5_SDK_URL = "https://s1.xmcdn.com/yx/static-source/last/dist/js/gt4.js"
private const val GEETEST_APK_SDK_URL = "https://static.geetest.com/v4/gt4.js"

/**
 * 喜马拉雅登录页：界面与网易登录页同一视觉语言；三个 Tab：
 * 扫码登录 / 验证码登录（H5 短信 cookie）/ APK登录（APK 9.5.1.3 uid/token）。
 */
@Composable
fun XimalayaLoginScreen(
    onLoggedIn: () -> Unit,
    onCancel: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    remember {
        XimalayaStore.init(context)
        true
    }
    val api = remember { XimalayaApi() }
    var tab by remember { mutableIntStateOf(0) }

    Column(
        modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).padding(top = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (onCancel != null) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
                IconButton(onClick = onCancel) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                }
            }
        }
        Text("mMusic", style = MaterialTheme.typography.headlineLarge)
        Text(
            "登录你的喜马拉雅账号",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 8.dp, bottom = 20.dp),
        )

        TabRow(selectedTabIndex = tab, modifier = Modifier.padding(horizontal = 16.dp)) {
            Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text("扫码登录") })
            Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text("验证码登录") })
            Tab(selected = tab == 2, onClick = { tab = 2 }, text = { Text("APK登录") })
        }

        when (tab) {
            0 -> XimalayaQrSection(api, onLoggedIn)
            1 -> XimalayaSmsSection(SmsMode.H5, api, onLoggedIn)
            else -> XimalayaSmsSection(SmsMode.APK, api, onLoggedIn)
        }
    }
}

@Composable
private fun XimalayaQrSection(api: XimalayaApi, onLoggedIn: () -> Unit) {
    var qrImage by remember { mutableStateOf<ImageBitmap?>(null) }
    var statusText by remember { mutableStateOf("正在生成二维码…") }
    var errorText by remember { mutableStateOf<String?>(null) }
    var expired by remember { mutableStateOf(false) }
    var secondsLeft by remember { mutableIntStateOf(QR_TTL_SECONDS) }
    var reloadKey by remember { mutableIntStateOf(0) }

    LaunchedEffect(reloadKey) {
        errorText = null
        expired = false
        qrImage = null
        secondsLeft = QR_TTL_SECONDS
        statusText = "正在生成二维码…"
        var cookie = XimalayaStore.webCookie()
        val qr = try {
            api.genQr(cookie)
        } catch (e: Exception) {
            errorText = "生成二维码失败：${e.message ?: "未知错误"}"
            return@LaunchedEffect
        }
        cookie = qr.cookie
        val image = decodeQrImage(qr.imgBase64)
        if (image == null) {
            errorText = "二维码图片解析失败"
            return@LaunchedEffect
        }
        qrImage = image
        statusText = "打开喜马拉雅 App 扫码登录"

        val deadline = System.currentTimeMillis() + QR_TTL_SECONDS * 1_000L
        while (true) {
            val remaining = ((deadline - System.currentTimeMillis() + 999) / 1_000).toInt()
            if (remaining <= 0) {
                expired = true
                statusText = "二维码已过期"
                break
            }
            secondsLeft = remaining
            delay(QR_POLL_INTERVAL_MS)
            val result = try {
                api.checkQr(qr.qrId, cookie)
            } catch (e: Exception) {
                statusText = "网络异常，重试中…"
                continue
            }
            cookie = result.cookie
            if (result.ret == 0) {
                if (!XimalayaStore.hasWebToken(cookie)) {
                    errorText = "登录成功但响应缺少凭据，请重新生成二维码"
                    break
                }
                XimalayaStore.saveWebCookie(cookie)
                statusText = "登录成功"
                onLoggedIn()
                return@LaunchedEffect
            }
            // 官方 web 登录页确认：32000=等待扫码，32001=已过期，0=成功。
            if (result.ret == 32001 || result.msg.contains("过期") || result.msg.contains("失效")) {
                expired = true
                statusText = "二维码已过期"
                break
            }
            statusText = result.msg.ifBlank { "等待扫码…" }
        }
    }

    Column(
        modifier = Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(240.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(Color.White),
            contentAlignment = Alignment.Center,
        ) {
            val img = qrImage
            if (img != null) {
                Image(
                    bitmap = img,
                    contentDescription = "喜马拉雅登录二维码",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.size(212.dp),
                )
            } else if (errorText == null) {
                CircularProgressIndicator()
            }
        }

        Text(
            text = errorText ?: statusText,
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
            color = if (errorText != null) MaterialTheme.colorScheme.error
            else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 24.dp),
        )

        if (qrImage != null && !expired && errorText == null) {
            Text(
                text = "二维码 ${secondsLeft}s 后过期",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 6.dp),
            )
        }

        if (errorText != null || expired) {
            TextButton(onClick = { reloadKey++ }) { Text("重新生成二维码") }
        }
    }
}

private enum class SmsMode(
    val cooldownSeconds: Int,
    val captchaId: String,
    val sdkUrl: String,
) {
    H5(60, XimalayaCrypto.H5_CAPTCHA_ID, GEETEST_H5_SDK_URL),
    APK(180, XimalayaCrypto.APK_CAPTCHA_ID, GEETEST_APK_SDK_URL),
}

@Composable
private fun XimalayaSmsSection(mode: SmsMode, api: XimalayaApi, onLoggedIn: () -> Unit) {
    var phone by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    var encryptedMobile by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var hint by remember { mutableStateOf<String?>(null) }
    var sending by remember { mutableStateOf(false) }
    var loggingIn by remember { mutableStateOf(false) }
    var countdown by remember { mutableIntStateOf(0) }
    var autoSubmitted by remember { mutableStateOf(false) }
    var showCaptcha by remember { mutableStateOf(false) }
    var webCookie by remember { mutableStateOf(XimalayaStore.webCookie()) }

    val scope = rememberCoroutineScope()
    val codeFocus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current

    fun submitLogin() {
        if (loggingIn) return
        if (encryptedMobile.isBlank()) {
            error = "请先获取短信验证码"
            return
        }
        if (!Regex("^\\d{4,8}$").matches(code)) {
            error = "验证码格式无效：需要 4–8 位数字"
            return
        }
        scope.launch {
            loggingIn = true
            error = null
            try {
                if (mode == SmsMode.H5) {
                    val nonce1 = api.h5Nonce(webCookie)
                    webCookie = nonce1.cookie
                    val verified = api.h5Verify(encryptedMobile, code, nonce1.nonce, webCookie)
                    webCookie = verified.cookie
                    val nonce2 = api.h5Nonce(webCookie)
                    webCookie = nonce2.cookie
                    val login = api.h5Login(encryptedMobile, verified.smsKey, nonce2.nonce, webCookie)
                    webCookie = login.cookie
                    if (!XimalayaStore.hasWebToken(webCookie)) {
                        throw XimalayaLoginException("登录成功但响应里没有登录凭据，请重试")
                    }
                    XimalayaStore.saveWebCookie(webCookie)
                } else {
                    val deviceId = XimalayaStore.deviceId()
                    val nonce1 = api.apkNonce(deviceId)
                    val smsKey = api.apkVerify(deviceId, encryptedMobile, code, nonce1)
                    val nonce2 = api.apkNonce(deviceId)
                    val auth = api.apkLogin(deviceId, encryptedMobile, smsKey, nonce2)
                    XimalayaStore.saveApkAuth(auth.uid, auth.token)
                }
                hint = "登录成功"
                onLoggedIn()
            } catch (e: Throwable) {
                val msg = e.message ?: "登录失败"
                error = msg
                autoSubmitted = false
                android.util.Log.d("mMusic", "ximalaya ${mode.name} login fail: $msg")
            } finally {
                loggingIn = false
            }
        }
    }

    fun sendWithCaptcha(fdsOtp: String) {
        if (sending) return
        val normalized = normalizePhone(phone, mode)
        sending = true
        error = null
        hint = null
        scope.launch {
            try {
                val encrypted = XimalayaCrypto.encryptMobile(normalized)
                if (mode == SmsMode.H5) {
                    val nonce = api.h5Nonce(webCookie)
                    webCookie = nonce.cookie
                    val step = api.h5SendSms(encrypted, nonce.nonce, fdsOtp, webCookie)
                    webCookie = step.cookie
                } else {
                    val deviceId = XimalayaStore.deviceId()
                    val nonce = api.apkNonce(deviceId)
                    api.apkSendSms(deviceId, encrypted, nonce, fdsOtp)
                }
                encryptedMobile = encrypted
                countdown = mode.cooldownSeconds
                hint = "验证码已发送"
                autoSubmitted = false
                runCatching { codeFocus.requestFocus() }
                keyboard?.show()
            } catch (e: Throwable) {
                error = e.message ?: "发送失败"
            } finally {
                sending = false
            }
        }
    }

    // 发送成功后的倒计时。
    LaunchedEffect(countdown) {
        if (countdown > 0) {
            delay(1_000)
            countdown -= 1
        }
    }

    // 与网易登录页一致：停手后自动提交，不依赖验证码位数。
    LaunchedEffect(code, phone, encryptedMobile, countdown) {
        if (loggingIn || sending) return@LaunchedEffect
        if (encryptedMobile.isBlank() || countdown <= 0) return@LaunchedEffect
        if (code.length < MIN_CODE_LENGTH || code.length > MAX_CODE_LENGTH) return@LaunchedEffect
        if (autoSubmitted) return@LaunchedEffect
        delay(CODE_IDLE_MS)
        if (!loggingIn && code.length >= MIN_CODE_LENGTH && code.length <= MAX_CODE_LENGTH) {
            autoSubmitted = true
            keyboard?.hide()
            submitLogin()
        }
    }

    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        OutlinedTextField(
            value = phone,
            onValueChange = { input ->
                val next = if (mode == SmsMode.H5) {
                    input.filter { it.isDigit() }.take(13)
                } else {
                    input.filter { it.isDigit() || it == '+' }.take(18)
                }
                if (next != phone) {
                    if (encryptedMobile.isNotBlank()) {
                        encryptedMobile = ""
                        code = ""
                        countdown = 0
                        hint = "手机号已修改，请重新获取验证码"
                    }
                    phone = next
                    autoSubmitted = false
                }
            },
            label = { Text("手机号") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Phone,
                imeAction = ImeAction.Next,
            ),
            modifier = Modifier.fillMaxWidth(),
        )

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = code,
                onValueChange = { input ->
                    val digits = input.filter { it.isDigit() }.take(MAX_CODE_LENGTH)
                    if (digits != code) autoSubmitted = false
                    code = digits
                },
                label = { Text("验证码") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.NumberPassword,
                    imeAction = ImeAction.Done,
                ),
                keyboardActions = KeyboardActions(
                    onDone = {
                        autoSubmitted = true
                        keyboard?.hide()
                        submitLogin()
                    },
                ),
                modifier = Modifier.weight(1f).focusRequester(codeFocus),
            )
            TextButton(
                onClick = {
                    val message = validatePhone(phone, mode)
                    if (message != null) {
                        error = message
                        return@TextButton
                    }
                    error = null
                    hint = null
                    showCaptcha = true
                },
                enabled = countdown == 0 && !sending,
                modifier = Modifier.padding(top = 8.dp),
            ) {
                Text(if (countdown > 0) "${countdown}s" else "获取验证码")
            }
        }

        Button(
            onClick = {
                autoSubmitted = true
                keyboard?.hide()
                submitLogin()
            },
            enabled = !loggingIn,
            modifier = Modifier.fillMaxWidth(),
        ) {
            if (loggingIn) {
                CircularProgressIndicator(Modifier.padding(2.dp), strokeWidth = 2.dp)
            } else {
                Text("登录")
            }
        }

        hint?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        error?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        }
    }

    if (showCaptcha) {
        GeeTestWebViewDialog(
            captchaId = mode.captchaId,
            sdkUrl = mode.sdkUrl,
            onSuccess = { fdsOtp ->
                showCaptcha = false
                sendWithCaptcha(fdsOtp)
            },
            onFailure = { message ->
                showCaptcha = false
                error = message
            },
        )
    }
}

private fun normalizePhone(raw: String, mode: SmsMode): String {
    if (mode == SmsMode.H5) {
        val digits = raw.filter { it.isDigit() }
        return if (digits.length == 13 && digits.startsWith("86")) digits.substring(2) else digits
    }
    return raw.trim().replace(" ", "")
}

private fun validatePhone(raw: String, mode: SmsMode): String? {
    val phone = normalizePhone(raw, mode)
    return if (mode == SmsMode.H5) {
        if (Regex("^1[3-9]\\d{9}$").matches(phone)) null
        else "手机号格式无效：请填 11 位数字（不含 +86）。"
    } else {
        if (Regex("^\\+?\\d{6,18}$").matches(phone)) null
        else "手机号格式无效：需要 6–18 位数字，可带 + 国际区号。"
    }
}

private fun decodeQrImage(base64: String): ImageBitmap? = runCatching {
    val raw = base64.substringAfter("base64,", base64)
    val bytes = Base64.decode(raw, Base64.DEFAULT)
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
}.getOrNull()
