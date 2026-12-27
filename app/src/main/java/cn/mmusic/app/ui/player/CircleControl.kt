package cn.mmusic.app.ui.player

import cn.mmusic.app.ui.components.SkinIcon
import cn.mmusic.app.ui.components.SkinTextIcon

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** 播放器圆形按钮（0.9.365 / R-421 从影视页抽出的共享组件）：弹幕/头/播放/全屏/尾/下一集共用。 */
@Composable
fun CircleControl(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: androidx.compose.ui.graphics.vector.ImageVector? = null,
    text: String? = null,
    slot: String? = null,
    description: String = "",
    enabled: Boolean = true,
    size: androidx.compose.ui.unit.Dp = 46.dp,
    iconSize: androidx.compose.ui.unit.Dp = 23.dp,
    textSize: androidx.compose.ui.unit.TextUnit = 15.sp,
) {
    Box(
        modifier.size(size).clip(CircleShape)
            .background(Color(0xFF2B2B2B).copy(alpha = if (enabled) 0.88f else 0.55f))
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        if (icon != null) {
            SkinIcon(
                slot = slot.orEmpty(),
                fallback = icon,
                contentDescription = description,
                tint = Color.White.copy(alpha = if (enabled) 1f else 0.45f),
                modifier = Modifier.size(iconSize),
            )
        } else if (slot != null) {
            SkinTextIcon(
                slot = slot,
                text = text.orEmpty(),
                color = Color.White.copy(alpha = if (enabled) 1f else 0.45f),
                fontSize = textSize,
                iconSize = iconSize,
            )
        } else {
            Text(text.orEmpty(), color = Color.White.copy(alpha = if (enabled) 1f else 0.45f), fontSize = textSize, fontWeight = FontWeight.Bold)
        }
    }
}

