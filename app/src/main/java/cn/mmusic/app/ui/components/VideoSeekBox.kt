package cn.mmusic.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.media3.common.Player

/**
 * 视频画面上的横向拖动快退/快进（R-138）。
 * 按住向右拖 = 前进，向左拖 = 后退；拖动距离按「整个画面宽度 = 60 秒」换算。
 * 竖滑翻页仍交给外层的 Pager，这个手势只吃横向拖动。
 */
@Composable
fun VideoSeekBox(
    player: () -> Player?,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    var hint by remember { mutableStateOf<String?>(null) }
    var seeked by remember { mutableStateOf<Long?>(null) }
    Box(
        modifier = modifier.pointerInput(Unit) {
            var startPosition = 0L
            var duration = 0L
            var draggedPx = 0f
            detectHorizontalDragGestures(
                onDragStart = {
                    val p = player()
                    startPosition = p?.currentPosition ?: 0L
                    duration = p?.duration?.coerceAtLeast(0L) ?: 0L
                    draggedPx = 0f
                    hint = null
                },
                onDragEnd = {
                    if (seeked != null) {
                        hint = null
                        seeked = null
                    }
                },
                onDragCancel = {
                    hint = null
                    seeked = null
                },
                onHorizontalDrag = { change, dragAmount ->
                    val p = player() ?: return@detectHorizontalDragGestures
                    change.consume()
                    draggedPx += dragAmount
                    if (duration <= 0L) return@detectHorizontalDragGestures
                    val width = size.width.toFloat().coerceAtLeast(1f)
                    // 整个画面宽度对应 60 秒
                    val deltaMs = (draggedPx / width * 60_000L).toLong()
                    val target = (startPosition + deltaMs).coerceIn(0L, duration)
                    p.seekTo(target)
                    seeked = target
                    hint = buildString {
                        append(if (deltaMs >= 0) "快进 " else "快退 ")
                        append(kotlin.math.abs(deltaMs) / 1000)
                        append("s  ")
                        append(fmtMs(target))
                        append(" / ")
                        append(fmtMs(duration))
                    }
                },
            )
            android.util.Log.d("mMusic", "video seek drag: ${draggedPx.toInt()}px")
        },
    ) {
        content()
        hint?.let { text ->
            Box(
                Modifier
                    .align(Alignment.Center)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(0xAA000000))
                    .padding(horizontal = 14.dp, vertical = 8.dp),
            ) {
                Text(text, color = MaterialTheme.colorScheme.onBackground, style = MaterialTheme.typography.titleSmall)
            }
        }
    }
}

private fun fmtMs(ms: Long): String {
    val total = (ms / 1000).coerceAtLeast(0)
    return "%d:%02d".format(total / 60, total % 60)
}
