package cn.mmusic.app.ui.movie

import android.graphics.Color as AndroidColor
import android.os.SystemClock
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.unit.IntOffset
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.mmusic.app.data.movie.DanmakuMessage
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlin.math.abs

private data class ActiveDanmaku(val msg: DanmakuMessage, val startedAt: Long, val lane: Int)

@Composable
fun DanmakuOverlay(
    messages: List<DanmakuMessage>,
    positionMs: Long,
    enabled: Boolean,
    modifier: Modifier = Modifier,
) {
    var active by remember { mutableStateOf<List<ActiveDanmaku>>(emptyList()) }
    var shown by remember { mutableStateOf<Set<Long>>(emptySet()) }
    var tick by remember { mutableStateOf(SystemClock.uptimeMillis()) }
    val currentMessages by rememberUpdatedState(messages)
    val currentPosition by rememberUpdatedState(positionMs)
    val density = LocalDensity.current

    LaunchedEffect(enabled) {
        if (!enabled) {
            active = emptyList(); shown = emptySet()
            return@LaunchedEffect
        }
        while (isActive) {
            delay(80)
            tick = SystemClock.uptimeMillis()
            val now = tick
            active = active.filter { now - it.startedAt < 7000 }
            val due = currentMessages.filter {
                abs(it.timeMs - currentPosition) < 800 && it.id !in shown
            }
            if (due.isNotEmpty()) {
                val base = active.size
                active = active + due.mapIndexed { i, m ->
                    ActiveDanmaku(m, now, (base + i) % 4)
                }
                shown = shown + due.map { it.id }
            }
        }
    }

    if (!enabled) return
    BoxWithConstraints(modifier.fillMaxSize()) {
        val widthPx = constraints.maxWidth.toFloat()
        active.forEach { a ->
            val elapsed = (tick - a.startedAt) / 1000f
            val x = widthPx - (widthPx + 260f) * (elapsed / 7f)
            if (x < widthPx + 260f) {
                Text(
                    a.msg.text,
                    color = Color.White,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    style = TextStyle(shadow = Shadow(Color.Black, blurRadius = 4f)),
                    modifier = Modifier.offset {
                        IntOffset(x.toInt(), with(density) { (a.lane * 24 + 56).dp.roundToPx() })
                    },
                )
            }
        }
    }
}
