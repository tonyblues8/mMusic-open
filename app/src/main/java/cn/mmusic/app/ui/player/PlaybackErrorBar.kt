package cn.mmusic.app.ui.player

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

/**
 * 共享播放错误条（R-430）：音乐播放页 / MV / 影视播放页用同一套「人话 + 可选动作」。
 * - 文案统一由 PlaybackFailures / PlaybackPolicy 产出（不在这里拼技术词）；
 * - 动作由调用方给（重试/换源…）；没有动作时只显示提示；
 * - `onDark`：叠在视频/深色播放页上（白字）；`centered`：居中排版（音乐 / MV）。
 */
@Composable
fun PlaybackErrorBar(
    message: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    onDark: Boolean = false,
    centered: Boolean = false,
    note: String? = null,
) {
    val msgColor = if (onDark) Color.White else MaterialTheme.colorScheme.error
    val actionColor = if (onDark) Color.White else MaterialTheme.colorScheme.primary
    val noteColor = if (onDark) Color.White.copy(alpha = 0.8f) else MaterialTheme.colorScheme.onSurfaceVariant
    Column(
        modifier,
        horizontalAlignment = if (centered) Alignment.CenterHorizontally else Alignment.Start,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.Warning, null, tint = msgColor, modifier = Modifier.size(14.dp))
            Spacer(Modifier.width(4.dp))
            Text(
                text = message,
                color = msgColor,
                style = MaterialTheme.typography.bodySmall,
                textAlign = if (centered) TextAlign.Center else TextAlign.Start,
                modifier = if (centered) Modifier else Modifier.weight(1f, fill = false),
            )
            if (!centered && actionLabel != null && onAction != null) {
                Spacer(Modifier.width(8.dp))
                Text(
                    text = actionLabel,
                    color = actionColor,
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .clickable(onClick = onAction)
                        .padding(horizontal = 6.dp, vertical = 4.dp),
                )
            }
        }
        if (centered && actionLabel != null && onAction != null) {
            TextButton(onClick = onAction) { Text(actionLabel, color = actionColor) }
        }
        note?.let {
            Text(it, color = noteColor, style = MaterialTheme.typography.bodySmall)
        }
    }
}
