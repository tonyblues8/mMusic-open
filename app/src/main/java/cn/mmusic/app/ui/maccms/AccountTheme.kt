package cn.mmusic.app.ui.maccms

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.mmusic.app.ui.theme.isDarkTheme

/** 我的页账号区的一套皮肤 token；同组件在同一皮肤内只用这一套。 */
data class AccountPalette(
    val heroTop: Color,
    val heroBottom: Color,
    val heroText: Color,
    val heroSub: Color,
    val badgeBg: Color,
    val badgeText: Color,
    val panel: Color,
    val panelSoft: Color,
    val line: Color,
    val buttonBg: Color,
    val buttonFg: Color,
    val danger: Color,
    val avatarBorder: Color,
)

@Composable
fun accountPalette(): AccountPalette = if (isDarkTheme()) {
    AccountPalette(
        heroTop = Color(0xFF8B1E1E),
        heroBottom = Color(0xFF1E0C0A),
        heroText = Color.White,
        heroSub = Color(0xFFFFE1DC),
        badgeBg = Color(0xFF5C2622),
        badgeText = Color(0xFFFFDDD2),
        panel = MaterialTheme.colorScheme.surface,
        panelSoft = MaterialTheme.colorScheme.surfaceVariant,
        line = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.15f),
        buttonBg = MaterialTheme.colorScheme.surfaceVariant,
        buttonFg = MaterialTheme.colorScheme.onBackground,
        danger = MaterialTheme.colorScheme.error,
        avatarBorder = Color.White,
    )
} else {
    AccountPalette(
        heroTop = Color(0xFFFFF6F0),
        heroBottom = Color(0xFFFFD6C8),
        heroText = Color(0xFF2B1210),
        heroSub = Color(0xFF6E463E),
        badgeBg = Color(0xFFF4D6CC),
        badgeText = Color(0xFF502822),
        panel = Color(0xFFF7F2F0),
        panelSoft = Color(0xFFFBF7F5),
        line = Color(0xFFE4DAD5),
        buttonBg = Color(0xFFEBE2DE),
        buttonFg = Color(0xFF2B1210),
        danger = Color(0xFFC62828),
        avatarBorder = Color(0xFF4A4A4A),
    )
}

/** 账号区唯一按钮组件：胶囊、44dp、16sp、同皮肤同底同字。 */
@Composable
fun MmButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    height: androidx.compose.ui.unit.Dp = 38.dp,
) {
    val p = accountPalette()
    Box(
        modifier
            .height(height)
            .background(p.buttonBg.copy(alpha = if (enabled) 1f else 0.45f), RoundedCornerShape(19.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            color = p.buttonFg.copy(alpha = if (enabled) 1f else 0.5f),
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
        )
    }
}

@Composable
fun MmDangerLink(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val p = accountPalette()
    Text(
        text,
        color = p.danger,
        fontSize = 15.sp,
        fontWeight = FontWeight.SemiBold,
        modifier = modifier.clickable(onClick = onClick).padding(vertical = 8.dp),
    )
}

/** 手机号只显示头 3 + 尾 4；非手机号原样返回，外层用单行省略。 */
fun maskAccountName(name: String): String {
    val digits = name.filter { it.isDigit() }
    return if (digits.length == 11 && name.trim().length == 11) {
        "${digits.take(3)}****${digits.takeLast(4)}"
    } else name
}
