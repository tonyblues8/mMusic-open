package cn.mmusic.app.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import cn.mmusic.app.ui.components.SkinIcon
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * 共享「播放/暂停」按钮（R-430）：音乐播放页的圆形大按钮、MV 的暂停浮层共用。
 * 不是 IconButton（它强制 48dp 最小点击区、带默认水波），按播放器需要自定大小/底色/进度态。
 */
@Composable
fun PlayPauseButton(
    isPlaying: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 76.dp,
    iconSize: Dp = 42.dp,
    loading: Boolean = false,
    tint: Color = LocalContentColor.current,
    backgroundColor: Color = Color.Transparent,
    contentDescription: String? = null,
) {
    Box(
        modifier
            .size(size)
            .clip(CircleShape)
            .background(backgroundColor)
            .clickable { onClick() },
        contentAlignment = Alignment.Center,
    ) {
        if (loading) {
            CircularProgressIndicator(Modifier.size(iconSize * 0.66f), strokeWidth = 2.dp, color = tint)
        } else {
            SkinIcon(
                slot = if (isPlaying) "player-pause" else "player-play",
                fallback = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                contentDescription = contentDescription ?: if (isPlaying) "暂停" else "播放",
                tint = tint,
                modifier = Modifier.size(iconSize),
            )
        }
    }
}
