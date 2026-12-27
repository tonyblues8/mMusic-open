package cn.mmusic.app.ui.maccms

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import cn.mmusic.app.data.api.CookieStore
import cn.mmusic.app.data.api.NeteaseClient
import cn.mmusic.app.data.maccms.MaccmsAuth
import cn.mmusic.app.data.maccms.MaccmsUser
import cn.mmusic.app.data.maccms.PhoneNumberProvider
import cn.mmusic.app.data.ximalaya.XimalayaStore
import cn.mmusic.app.data.model.imageSized
import cn.mmusic.app.ui.components.AppCover
import kotlinx.coroutines.launch
import org.json.JSONObject

/** 我的页顶部：mMusic 主账号 Hero（参考网易云个人页） */
@Composable
fun MaccmsAccountCard(
    profile: cn.mmusic.app.data.api.Profile? = null,
    onOpenHistory: () -> Unit = {},
    onOpenLocal: () -> Unit = {},
    onOpenDownloads: () -> Unit = {},
    onOpenLiked: () -> Unit = {},
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val state by MaccmsAuth.state.collectAsState()
    val ximalaya by XimalayaStore.state.collectAsState()
    var showLogin by remember { mutableStateOf(false) }
    var showAccount by remember { mutableStateOf(false) }
    var showPasswordWarning by remember { mutableStateOf(false) }
    var warningDismissed by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        MaccmsAuth.init(context)
        MaccmsAuth.refresh()
        XimalayaStore.init(context)
    }
    // R-280：新号/老号一视同仁：只要服务端标记「仍是默认密码」就弹警告
    LaunchedEffect(state.user?.user_id, state.user?.password_is_default) {
        if (state.user?.password_is_default == true && !warningDismissed) {
            showPasswordWarning = true
        }
    }

    val u = state.user
    val p = accountPalette()
    Column(
        Modifier
            .fillMaxWidth()
            .background(
                androidx.compose.ui.graphics.Brush.verticalGradient(listOf(p.heroTop, p.heroBottom)),
            )
            .padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                "mMusic",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = p.heroText,
            )
        }
        Spacer(Modifier.height(14.dp))
        Box(
            Modifier
                .size(92.dp)
                .border(4.dp, p.avatarBorder, CircleShape)
                .padding(4.dp)
                .clip(CircleShape)
                .clickable { if (u == null) showLogin = true else showAccount = true },
            contentAlignment = Alignment.Center,
        ) {
        if (u != null && u.user_portrait.isNotBlank()) {
            AppCover(
                url = u.user_portrait.imageSized(300),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Box(
                Modifier.fillMaxSize().background(p.heroText.copy(alpha = 0.18f)),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    if (u == null) "mM" else u.displayName.take(1),
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                    color = p.heroText,
                )
            }
        }
        }
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                maskAccountName(u?.displayName?.ifBlank { "mMusic 用户" } ?: "mMusic 主账号"),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = p.heroText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (u != null) {
                Spacer(Modifier.width(8.dp))
                Text(
                    u.group_name.ifBlank { "会员" },
                    style = MaterialTheme.typography.labelSmall,
                    color = p.badgeText,
                    modifier = Modifier
                        .background(p.badgeBg, RoundedCornerShape(8.dp))
                        .padding(horizontal = 8.dp, vertical = 2.dp),
                )
            }
        }
        Text(
            u?.let { "${maskAccountName(it.user_phone.ifBlank { it.user_name })} · ${it.user_points} 积分" }
                ?: "登录后同步影视 / 听书 / 家庭媒体",
            style = MaterialTheme.typography.bodySmall,
            color = p.heroSub,
            modifier = Modifier.padding(top = 4.dp),
        )
        if (u != null) {
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                HeroStat("积分", u.user_points.toString(), p)
                HeroStat("用户组", u.group_name.ifBlank { "-" }, p)
                HeroStat("网易", if (profile == null) "未登录" else "已登录", p)
                HeroStat("喜马拉雅", if (ximalaya.loggedIn) "已登录" else "未登录", p)
            }
            if (u.password_is_default) {
                Text(
                    "默认密码 111111，请尽快修改",
                    style = MaterialTheme.typography.labelSmall,
                    color = p.badgeText,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
        } else {
            Spacer(Modifier.height(10.dp))
            MmButton("登录 mMusic 账号", onClick = { showLogin = true })
        }
        Spacer(Modifier.height(12.dp))
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        ) {
            MmButton("最近", onClick = onOpenHistory)
            MmButton("本地", onClick = onOpenLocal)
            MmButton("下载", onClick = onOpenDownloads)
            MmButton("收藏", onClick = onOpenLiked)
        }
    }

    if (showPasswordWarning) {
        AlertDialog(
            onDismissRequest = { showPasswordWarning = false; warningDismissed = true },
            title = { Text("安全提醒") },
            text = {
                Text("当前账号仍在使用默认密码 111111，请立即修改密码，避免被他人登录。")
            },
            confirmButton = {
                Button(onClick = {
                    showPasswordWarning = false
                    showAccount = true
                }) { Text("去修改") }
            },
            dismissButton = {
                TextButton(onClick = { showPasswordWarning = false; warningDismissed = true }) { Text("稍后") }
            },
        )
    }
    if (showLogin) {
        MaccmsLoginDialog(
            onDismiss = { showLogin = false },
            onLoggedIn = { showLogin = false },
        )
    }
    if (showAccount && state.user != null) {
        MaccmsAccountDialog(user = state.user!!, onDismiss = { showAccount = false })
    }
}

@Composable
private fun MaccmsLoginDialog(onDismiss: () -> Unit, onLoggedIn: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var phone by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var newUser by remember { mutableStateOf(false) }
    var showHint by remember { mutableStateOf(false) }

    fun startOneClick(actualPhone: String) {
        if (busy) return
        scope.launch {
            busy = true
            error = null
            phone = actualPhone
            val (err, isNew) = MaccmsAuth.oneClick(actualPhone)
            busy = false
            if (err == null) {
                // 新号/老号都直接关；账号卡会根据 password_is_default 弹「默认密码」警告
                onLoggedIn()
            } else {
                error = err
            }
        }
    }

    val phonePermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { grants ->
        val granted = PhoneNumberProvider.permissions.all { grants[it] == true }
        if (!granted) {
            error = "未授权读取本机号码，请手动输入手机号"
        } else {
            val num = PhoneNumberProvider.read(context)
            if (num == null) {
                error = "SIM 卡未存储号码，请手动输入手机号"
            } else {
                startOneClick(num)
            }
        }
    }

    fun requestOneClick() {
        if (busy) return
        if (phone.length == 11) {
            startOneClick(phone)
            return
        }
        if (PhoneNumberProvider.hasPermission(context)) {
            val num = PhoneNumberProvider.read(context)
            if (num == null) error = "SIM 卡未存储号码，请手动输入手机号" else startOneClick(num)
        } else {
            phonePermissionLauncher.launch(PhoneNumberProvider.permissions)
        }
    }

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text("登录 mMusic 账号") },
        text = {
            Column {
                Text("手机号", style = MaterialTheme.typography.labelSmall)
                OutlinedTextField(
                    value = phone,
                    onValueChange = { phone = it.filter { c -> c.isDigit() }.take(11) },
                    singleLine = true,
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.Phone),
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                Text("密码（默认 111111）", style = MaterialTheme.typography.labelSmall)
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth(),
                )
                error?.let {
                    Spacer(Modifier.height(8.dp))
                    Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }

            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                TextButton(onClick = { requestOneClick() }, enabled = !busy) { Text("本机号一键登录") }
                Button(
                    onClick = {
                        if (busy) return@Button
                        scope.launch {
                            busy = true
                            error = null
                            val err = MaccmsAuth.login(phone, password)
                            busy = false
                            if (err == null) onLoggedIn() else error = err
                        }
                    },
                    enabled = !busy && phone.length == 11 && password.isNotBlank(),
                ) { Text(if (busy) "登录中…" else "登录") }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !busy) { Text("取消") } },
    )
}

@Composable
private fun MaccmsAccountDialog(user: MaccmsUser, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val p = accountPalette()
    var showChangePwd by remember { mutableStateOf(false) }
    var msg by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }

    fun run(action: suspend () -> String?) {
        if (busy) return
        scope.launch {
            busy = true
            val err = action()
            busy = false
            msg = err ?: "操作成功"
        }
    }

    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .fillMaxWidth()
                .background(p.panelSoft, RoundedCornerShape(26.dp))
                .padding(20.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("mMusic 账号", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = p.heroText)
                Spacer(Modifier.weight(1f))
                Text("×", fontSize = 26.sp, color = p.heroSub, modifier = Modifier.clickable(onClick = onDismiss).padding(horizontal = 4.dp))
            }
            Spacer(Modifier.height(14.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(68.dp).border(3.dp, p.avatarBorder, CircleShape).padding(3.dp).clip(CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    if (user.user_portrait.isNotBlank()) {
                        AppCover(
                            url = user.user_portrait.imageSized(200),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                        Box(Modifier.fillMaxSize().background(p.heroText.copy(alpha = 0.16f)), contentAlignment = Alignment.Center) {
                            Text("M", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = p.danger)
                        }
                    }
                }
                Spacer(Modifier.width(12.dp))
                Column {
                    Text(
                        maskAccountName(user.displayName),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = p.heroText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        user.group_name.ifBlank { "会员" },
                        fontSize = 12.sp,
                        color = p.badgeText,
                        modifier = Modifier.background(p.badgeBg, RoundedCornerShape(10.dp)).padding(horizontal = 8.dp, vertical = 2.dp),
                    )
                }
            }
            Spacer(Modifier.height(14.dp))
            InfoRow("用户组", user.group_name.ifBlank { "-" }, p)
            InfoRow("积分", user.user_points.toString(), p)
            InfoRow("手机号", maskAccountName(user.user_phone.ifBlank { user.user_name }), p)
            InfoRow("网易", if (user.user_netease_uid.isNullOrBlank()) "未绑定" else "已绑定", p)
            if (user.password_is_default) {
                Text("仍在使用默认密码 111111，请修改", fontSize = 12.sp, color = p.danger, modifier = Modifier.padding(top = 6.dp))
            }
            Spacer(Modifier.height(14.dp))
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                MmButton("修改密码", onClick = { showChangePwd = true })
            }
            Spacer(Modifier.height(8.dp))
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                MmButton(
                if (user.user_netease_uid.isNullOrBlank()) "绑定当前网易账号" else "解除网易绑定",
                onClick = {
                    if (busy) return@MmButton
                    if (user.user_netease_uid.isNullOrBlank()) {
                        run {
                            val uid = runCatching {
                                val body = NeteaseClient(CookieStore(context)).get("/login/status")
                                JSONObject(body).optJSONObject("data")
                                    ?.optJSONObject("profile")?.optLong("userId") ?: 0L
                            }.getOrDefault(0L)
                            if (uid <= 0) "请先登录网易云账号" else MaccmsAuth.bindNetease(uid)
                        }
                    } else {
                        run { MaccmsAuth.unbindNetease() }
                    }
                },
                enabled = !busy,
                )
            }
            msg?.let {
                Spacer(Modifier.height(8.dp))
                Text(it, fontSize = 12.sp, color = p.danger)
            }
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                MmDangerLink("退出 mMusic 账号", onClick = {
                    scope.launch { MaccmsAuth.logout(); onDismiss() }
                }, modifier = Modifier.padding(top = 8.dp))
            }
        }
    }
    if (showChangePwd) {
        MaccmsChangePasswordDialog(
            onClose = { showChangePwd = false },
            onSuccess = { showChangePwd = false; onDismiss() },
        )
    }
}

@Composable
private fun InfoRow(label: String, value: String, p: AccountPalette) {
    Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, fontSize = 14.sp, color = p.heroSub, modifier = Modifier.weight(1f))
        Text(value, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = p.heroText, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    Spacer(Modifier.height(1.dp))
    Box(Modifier.fillMaxWidth().height(1.dp).background(p.line))
}

@Composable
private fun MaccmsChangePasswordDialog(onClose: () -> Unit, onSuccess: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val p = accountPalette()
    var oldPwd by remember { mutableStateOf("") }
    var newPwd by remember { mutableStateOf("") }
    var confirmPwd by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    Dialog(onDismissRequest = { if (!busy) onClose() }) {
        Column(Modifier.fillMaxWidth().background(p.panelSoft, RoundedCornerShape(26.dp)).padding(20.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("修改密码", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = p.heroText)
                Spacer(Modifier.weight(1f))
                Text("×", fontSize = 26.sp, color = p.heroSub, modifier = Modifier.clickable(enabled = !busy) { onClose() }.padding(4.dp))
            }
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(value = oldPwd, onValueChange = { oldPwd = it }, singleLine = true, visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth(), placeholder = { Text("旧密码") })
            OutlinedTextField(value = newPwd, onValueChange = { newPwd = it }, singleLine = true, visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth(), placeholder = { Text("新密码（至少 6 位）") })
            OutlinedTextField(value = confirmPwd, onValueChange = { confirmPwd = it }, singleLine = true, visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth(), placeholder = { Text("确认新密码") })
            error?.let { Text(it, fontSize = 12.sp, color = p.danger, modifier = Modifier.padding(top = 6.dp)) }
            Spacer(Modifier.height(12.dp))
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            MmButton(
                if (busy) "提交中…" else "确认修改",
                onClick = {
                    if (busy) return@MmButton
                    if (oldPwd.isBlank() || newPwd.length < 6 || newPwd != confirmPwd) {
                        error = "新密码至少 6 位，且两次输入要一致"
                        return@MmButton
                    }
                    scope.launch {
                        busy = true
                        val err = MaccmsAuth.changePassword(oldPwd, newPwd, confirmPwd)
                        busy = false
                        if (err == null) {
                            android.widget.Toast.makeText(context, "密码已修改", android.widget.Toast.LENGTH_SHORT).show()
                            onSuccess()
                        } else error = err
                    }
                },
                enabled = !busy,
            )
            }
        }
    }
}

@Composable
private fun HeroStat(label: String, value: String, p: AccountPalette) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, style = MaterialTheme.typography.titleSmall, color = p.heroText, fontWeight = FontWeight.SemiBold)
        Text(label, style = MaterialTheme.typography.labelSmall, color = p.heroSub.copy(alpha = 0.8f))
    }
}
