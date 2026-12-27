package cn.mmusic.app.ui.mine

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.width
import cn.mmusic.app.ui.maccms.MmButton
import cn.mmusic.app.ui.maccms.MmDangerLink
import cn.mmusic.app.ui.maccms.accountPalette
import cn.mmusic.app.R
import cn.mmusic.app.data.api.Profile
import cn.mmusic.app.data.model.imageSized
import cn.mmusic.app.ui.components.AppCover

/** 网易账号小图标：灰=未登录，彩色=已登录；点击分别进登录 / 账号弹窗（签到、退出）。 */
@Composable
fun NeteaseAccountIcon(
    profile: Profile?,
    signedIn: Boolean,
    signingIn: Boolean,
    onLogin: () -> Unit,
    onSignIn: () -> Unit,
    onLogout: () -> Unit,
) {
    var showDialog by remember { mutableStateOf(false) }
    Box(
        Modifier
            .size(34.dp)
            .clip(CircleShape)
            .clickable { if (profile == null) onLogin() else showDialog = true },
        contentAlignment = Alignment.Center,
    ) {
        Image(
            painter = painterResource(R.drawable.ic_netease_logo),
            contentDescription = "网易云账号",
            contentScale = ContentScale.Crop,
            // 未登录不能整块 tint 成主题色：源图是不透明的彩色圆角方块，暗色主题下会变成一块纯白。
            // 用去饱和 + 半透明保留 logo 形状，就是“灰色图标”。
            colorFilter = if (profile == null) {
                ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0f) })
            } else {
                null
            },
            modifier = Modifier.size(30.dp).clip(CircleShape).alpha(if (profile == null) 0.55f else 1f),
        )
    }
    if (showDialog && profile != null) {
        val p = accountPalette()
        Dialog(onDismissRequest = { showDialog = false }) {
            Column(
                Modifier.fillMaxWidth().background(p.panelSoft, RoundedCornerShape(26.dp)).padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("网易云账号", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = p.heroText)
                    Spacer(Modifier.weight(1f))
                    Text("×", fontSize = 26.sp, color = p.heroSub, modifier = Modifier.clip(CircleShape).clickable { showDialog = false }.padding(4.dp))
                }
                Spacer(Modifier.height(14.dp))
                Box(
                    Modifier.size(68.dp).border(3.dp, p.avatarBorder, CircleShape).padding(3.dp).clip(CircleShape),
                ) {
                    AppCover(
                        url = profile.avatarUrl?.imageSized(200),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                Spacer(Modifier.height(10.dp))
                Text(profile.nickname ?: "网易云用户", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = p.heroText)
                Text("网易云 ID：${profile.userId}", fontSize = 12.sp, color = p.heroSub)
                Spacer(Modifier.height(8.dp))
                Text(
                    if (signedIn) "已登录" else "已登录",
                    fontSize = 12.sp,
                    color = p.badgeText,
                    modifier = Modifier.background(p.badgeBg, RoundedCornerShape(10.dp)).padding(horizontal = 10.dp, vertical = 2.dp),
                )
                Spacer(Modifier.height(18.dp))
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    MmButton(
                        when { signedIn -> "今日已签到"; signingIn -> "签到中…"; else -> "签到" },
                        onClick = onSignIn,
                        enabled = !signedIn && !signingIn,
                    )
                }
                Spacer(Modifier.height(12.dp))
                Box(Modifier.fillMaxWidth().height(1.dp).background(p.line))
                Spacer(Modifier.height(8.dp))
                MmDangerLink("退出网易账号", onClick = { showDialog = false; onLogout() })
            }
        }
    }
}
