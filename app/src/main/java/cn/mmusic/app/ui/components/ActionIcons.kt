package cn.mmusic.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * 播放页/列表页的操作图标。
 *
 * 带数字的操作（评论数、播放量等）用**角标**而不是把数字塞在图标下面，
 * 这样图标大小恒定，数字也不会把图标挤小。
 */
@Composable
fun BadgedActionIcon(
    icon: ImageVector,
    description: String,
    count: Int? = null,
    tint: Color = Color(0xFFDDDDDD),
    badgeColor: Color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.12f),
    iconSize: Int = 24,
    boxSize: androidx.compose.ui.unit.Dp = 44.dp,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(boxSize)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = description,
            tint = tint,
            modifier = Modifier.size(iconSize.dp),
        )
        if (count != null && count > 0) {
            // 用「万」这种短写法，角标才不会被撑长
            val text = when {
                count >= 100_000_000 -> "${count / 100_000_000}亿"
                count >= 10_000 -> "${count / 10_000}万"
                else -> count.toString()
            }
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .offset(x = 2.dp, y = 2.dp)
                    .background(badgeColor, RoundedCornerShape(50))
                    .padding(horizontal = 4.dp, vertical = 1.dp),
            ) {
                Text(
                    text = text,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                )
            }
        }
    }
}

/** P3②：固定槽位版带角标操作图标（包提供图标则用包图标，否则回退 Material）。 */
@Composable
fun BadgedSkinIcon(
    slot: String,
    fallback: ImageVector,
    description: String,
    count: Int? = null,
    tint: Color = Color(0xFFDDDDDD),
    badgeColor: Color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.12f),
    iconSize: Int = 24,
    boxSize: androidx.compose.ui.unit.Dp = 44.dp,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(boxSize)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        SkinIcon(
            slot = slot,
            fallback = fallback,
            contentDescription = description,
            tint = tint,
            modifier = Modifier.size(iconSize.dp),
        )
        if (count != null && count > 0) {
            val text = when {
                count >= 100_000_000 -> "${count / 100_000_000}亿"
                count >= 10_000 -> "${count / 10_000}万"
                else -> count.toString()
            }
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .offset(x = 2.dp, y = 2.dp)
                    .background(badgeColor, RoundedCornerShape(50))
                    .padding(horizontal = 4.dp, vertical = 1.dp),
            ) {
                Text(text, color = Color(0xFFDDDDDD), fontSize = 9.sp)
            }
        }
    }
}
