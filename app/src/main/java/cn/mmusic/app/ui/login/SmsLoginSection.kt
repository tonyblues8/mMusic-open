package cn.mmusic.app.ui.login

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import cn.mmusic.app.data.api.LoginRepository
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** 停手多久算"填完了"：太短会误触发，太长又会让人等 */
private const val CODE_IDLE_MS = 600L

/**
 * 自动提交的最低位数。
 * 注意这是"至少这么多位才自动试一次"，**不是**认定验证码就是这么多位：
 * 4/6/8 位的验证码都能自动登录，位数更少的可以点键盘「完成」或「登录」按钮。
 */
private const val MIN_CODE_LENGTH = 4

/** 输入上限只做防呆，真正的位数由服务端校验 */
private const val MAX_CODE_LENGTH = 8

@Composable
fun SmsLoginSection(repo: LoginRepository, onLoggedIn: () -> Unit) {
    var phone by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var hint by remember { mutableStateOf<String?>(null) }
    var sending by remember { mutableStateOf(false) }
    var loggingIn by remember { mutableStateOf(false) }
    var countdown by remember { mutableIntStateOf(0) }
    // 自动登录只触发一次，避免用户改一位又自动提交
    var autoSubmitted by remember { mutableStateOf(false) }

    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    val codeFocus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current

    // 发送成功后的 60 秒倒计时，避免被风控
    LaunchedEffect(countdown) {
        if (countdown > 0) {
            delay(1_000)
            countdown -= 1
        }
    }

    fun submitLogin() {
        if (loggingIn) return
        if (phone.length < 11 || code.isBlank()) {
            error = "手机号和验证码都要填"
            return
        }
        scope.launch {
            loggingIn = true
            error = null
            val result = try {
                // 网络差的时候不能一直转圈，超时就报错并允许重试
                kotlinx.coroutines.withTimeout(20_000) { repo.loginByCaptcha(phone, code) }
            } catch (e: Throwable) {
                Result.failure(e)
            } finally {
                loggingIn = false
            }
            android.util.Log.d("mMusic", "loginByCaptcha ${if (result.isSuccess) "ok" else "fail: ${result.exceptionOrNull()?.message}"}")
            result.onSuccess { onLoggedIn() }
                .onFailure {
                    // 登录失败时给一个明确提示，用户能看出是"没成功"而不是"按钮没反应"
                    val msg = it.message ?: "登录失败"
                    error = msg
                    android.widget.Toast.makeText(context, msg, android.widget.Toast.LENGTH_LONG).show()
                }
        }
    }

    // 自动登录：不依赖"验证码是几位"这种硬编码。
    // 用户每敲一个字符都会重启这个 effect，停手 CODE_IDLE_MS 毫秒后才提交，
    // 所以 4 位、6 位还是别的位数都能自动登录；中途继续输入会自动取消。
    LaunchedEffect(code, phone) {
        if (phone.length < 11 || countdown <= 0 || loggingIn || code.length < MIN_CODE_LENGTH) return@LaunchedEffect
        if (autoSubmitted) return@LaunchedEffect
        delay(CODE_IDLE_MS)
        // 停顿这段时间里没有新输入，才认为填完了
        if (!loggingIn && code.length >= MIN_CODE_LENGTH) {
            autoSubmitted = true
            keyboard?.hide()
            submitLogin()
        }
    }

    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        OutlinedTextField(
            value = phone,
            onValueChange = { input ->
                phone = input.filter { it.isDigit() }.take(11)
                autoSubmitted = false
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
                // 键盘点「完成」立即提交（最明确的手动信号）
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
                    if (phone.length < 11) {
                        error = "请先填 11 位手机号"
                        return@TextButton
                    }
                    scope.launch {
                        sending = true
                        error = null
                        hint = null
                        val failure = runCatching { repo.sendCaptcha(phone) }
                            .getOrElse { it.message ?: "发送失败" }
                        sending = false
                        if (failure == null) {
                            countdown = 60
                            hint = "验证码已发送"
                            autoSubmitted = false
                            // 发送成功后直接把光标放到验证码输入框，省一次点击
                            runCatching { codeFocus.requestFocus() }
                            keyboard?.show()
                        } else {
                            error = failure
                        }
                    }
                },
                enabled = countdown == 0 && !sending,
                modifier = Modifier.padding(top = 8.dp),
            ) {
                Text(if (countdown > 0) "${countdown}s" else "获取验证码")
            }
        }

        Button(
            onClick = { submitLogin() },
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
}
