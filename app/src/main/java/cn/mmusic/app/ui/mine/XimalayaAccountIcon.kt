package cn.mmusic.app.ui.mine

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import cn.mmusic.app.R
import cn.mmusic.app.data.ximalaya.XimalayaApi
import cn.mmusic.app.data.ximalaya.XimalayaProfile
import cn.mmusic.app.data.ximalaya.XimalayaStore
import cn.mmusic.app.ui.components.AppCover
import cn.mmusic.app.ui.maccms.MmDangerLink
import cn.mmusic.app.ui.maccms.accountPalette

/** 喜马拉雅账号图标：灰=未登录，彩色=已登录；点击分别进登录 / 账号弹窗（账号信息/退出）。 */
@Composable
fun XimalayaAccountIcon(onLogin: () -> Unit) {
    val context = LocalContext.current
    remember {
        XimalayaStore.init(context)
        true
    }
    val state by XimalayaStore.state.collectAsState()
    var showDialog by remember { mutableStateOf(false) }
    var profileLoading by remember { mutableStateOf(false) }
    var profileError by remember { mutableStateOf<String?>(null) }
    val api = remember { XimalayaApi() }
    val loggedIn = state.loggedIn

    // 0.9.389 的登录保存了 cookie，但没取昵称/头像；打开账号弹窗时按需补齐。
    LaunchedEffect(showDialog, state.webLoggedIn, state.apkLoggedIn) {
        if (!showDialog) return@LaunchedEffect
        profileError = null
        if (state.webLoggedIn && (state.webProfile.uid.isBlank() || state.webProfile.nickname.isBlank())) {
            profileLoading = true
            runCatching { api.fetchWebProfile(XimalayaStore.webCookie()) }
                .onSuccess { XimalayaStore.saveWebProfile(it) }
                .onFailure { profileError = it.message ?: "账号信息获取失败" }
            profileLoading = false
        }
        if (state.apkLoggedIn && (state.apkProfile.uid.isBlank() || state.apkProfile.nickname.isBlank())) {
            val token = XimalayaStore.apkToken()
            if (token.isNotBlank()) {
                profileLoading = true
                runCatching {
                    api.fetchApkProfile(XimalayaStore.deviceId(), state.apkUid, token)
                }.onSuccess { XimalayaStore.saveApkProfile(it) }
                    .onFailure { if (profileError == null) profileError = it.message ?: "账号信息获取失败" }
                profileLoading = false
            }
        }
    }

    Box(
        Modifier
            .size(34.dp)
            .clip(CircleShape)
            .clickable { if (!loggedIn) onLogin() else showDialog = true },
        contentAlignment = Alignment.Center,
    ) {
        Image(
            painter = painterResource(R.drawable.ic_ximalaya_logo),
            contentDescription = "喜马拉雅账号",
            contentScale = ContentScale.Crop,
            colorFilter = if (loggedIn) {
                null
            } else {
                ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0f) })
            },
            modifier = Modifier.size(30.dp).clip(CircleShape).alpha(if (loggedIn) 1f else 0.55f),
        )
    }

    if (showDialog && loggedIn) {
        val p = accountPalette()
        val webProfile = state.webProfile
        val apkProfile = state.apkProfile
        val displayProfile: XimalayaProfile = when {
            state.webLoggedIn -> webProfile
            state.apkLoggedIn -> apkProfile
            else -> XimalayaProfile()
        }
        val displayUid = displayProfile.uid.ifBlank {
            if (state.apkLoggedIn) state.apkUid else ""
        }
        val displayNickname = displayProfile.nickname.ifBlank { "喜马拉雅用户" }

        Dialog(onDismissRequest = { showDialog = false }) {
            Column(
                Modifier.fillMaxWidth().background(p.panelSoft, RoundedCornerShape(26.dp)).padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "喜马拉雅账号",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = p.heroText,
                    )
                    Spacer(Modifier.weight(1f))
                    Text(
                        "×",
                        fontSize = 26.sp,
                        color = p.heroSub,
                        modifier = Modifier.clip(CircleShape).clickable { showDialog = false }.padding(4.dp),
                    )
                }
                Spacer(Modifier.height(14.dp))
                Box(
                    Modifier.size(68.dp).border(3.dp, p.avatarBorder, CircleShape).padding(3.dp).clip(CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    if (displayProfile.avatar.isNotBlank()) {
                        AppCover(
                            url = displayProfile.avatar,
                            contentDescription = "喜马拉雅头像",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                        Image(
                            painter = painterResource(R.drawable.ic_ximalaya_logo),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.size(56.dp).clip(CircleShape),
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                Text(
                    displayNickname,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = p.heroText,
                )
                Text(
                    "UID：${displayUid.ifBlank { "未知" }}",
                    fontSize = 12.sp,
                    color = p.heroSub,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    "网页登录：${if (state.webLoggedIn) "已登录" else "未登录"}",
                    fontSize = 13.sp,
                    color = p.heroText,
                )
                Text(
                    "APK 登录：${if (state.apkLoggedIn) "已登录" else "未登录"}" +
                        if (state.apkUid.isNotBlank()) "（UID ${state.apkUid}）" else "",
                    fontSize = 13.sp,
                    color = p.heroSub,
                )
                if (profileLoading) {
                    Spacer(Modifier.height(6.dp))
                    Text("正在读取账号信息…", fontSize = 12.sp, color = p.heroSub)
                } else {
                    profileError?.let {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "账号信息获取失败：$it",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
                Spacer(Modifier.height(18.dp))
                Box(Modifier.fillMaxWidth().height(1.dp).background(p.line))
                Spacer(Modifier.height(8.dp))
                MmDangerLink("退出喜马拉雅账号", onClick = {
                    showDialog = false
                    XimalayaStore.clearAll()
                })
            }
        }
    }
}
