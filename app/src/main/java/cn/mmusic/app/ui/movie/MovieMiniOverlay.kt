package cn.mmusic.app.ui.movie

import cn.mmusic.app.ui.components.SkinIcon

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Player
import cn.mmusic.app.ui.theme.isDarkTheme
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * 小窗的按钮/手势层：和视频画面同一矩形，画在 Surface 之上、其他一切之上。
 *
 * - 点画面：回到播放页（非全屏）
 * - 拖动：拖动期间暂停播放（画面自然静止，不会拖影），画面用布局位移跟手；松手/吸附结束后恢复播放
 * - 上甩（距离+速度+时长都满足）：吸附到顶部居右；下甩：吸附回默认位置
 * - 只有「播放/暂停」和「关闭」两个按钮；关闭才释放播放器
 */
@Composable
fun MovieMiniOverlay(
    containerSize: DpSize,
    defaultRect: Rect,
    topRect: Rect,
    onRestore: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val player by VideoSession.playerFlow.collectAsStateWithLifecycle()
    val layout by VideoLayoutState.state.collectAsStateWithLifecycle()
    val p = player ?: return
    if (!layout.isMini) return
    val bounds = layout.bounds
    if (bounds.width <= 0f || bounds.height <= 0f) return

    val density = LocalDensity.current
    val dark = isDarkTheme()
    val skinLayout = cn.mmusic.app.ui.theme.LocalSkinLayout.current
    val borderColor = if (dark) {
        Color.White.copy(alpha = skinLayout.miniBorderAlpha.coerceIn(0f, 1f))
    } else Color(0xFF4A4A4A)

    var playing by remember(p) { mutableStateOf(p.isPlaying) }
    DisposableEffect(p) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                playing = isPlaying
            }
        }
        p.addListener(listener)
        onDispose { p.removeListener(listener) }
    }

    val drag = VideoLayoutState.dragOffset
    val scope = rememberCoroutineScope()
    var animJob by remember { mutableStateOf<Job?>(null) }

    val rootW = with(density) { containerSize.width.toPx() }
    val rootH = with(density) { containerSize.height.toPx() }
    val w = bounds.width
    val h = bounds.height


    fun finish(target: Rect) {
        // 记住小窗位置（比例），下次最小化时回到这里
        if (rootW > 0f && rootH > 0f) {
            cn.mmusic.app.data.Settings.setMiniPosition(
                "movie",
                (target.left / rootW).coerceIn(0f, 1f),
                (target.top / rootH).coerceIn(0f, 1f),
            )
        }
        androidx.compose.runtime.snapshots.Snapshot.withMutableSnapshot {
            drag.value = Offset.Zero
            VideoLayoutState.moveMini(target)
        }
    }

    fun snapTo(target: Rect) {
        val from = drag.value
        val to = Offset(target.left - bounds.left, target.top - bounds.top)
        animJob?.cancel()
        animJob = scope.launch {
            animate(0f, 1f, animationSpec = tween(160, easing = FastOutSlowInEasing)) { fraction, _ ->
                drag.value = lerp(from, to, fraction)
            }
            finish(target)
        }
    }

    // 共用小窗框架（阶段 5）：FLOATING 式样的手势层在 cn.mmusic.app.playback.mini.FloatingMiniWindow
    cn.mmusic.app.playback.mini.FloatingMiniWindow(
        bounds = bounds,
        containerSize = containerSize,
        dragOffset = drag,
        onTap = onRestore,
        onDragStart = { animJob?.cancel() },
        onDragEnd = { total, speed, gestureMs ->
            when (cn.mmusic.app.playback.mini.decideFling(total, speed, gestureMs, rootH)) {
                cn.mmusic.app.playback.mini.FlingTarget.TOP -> snapTo(topRect)
                cn.mmusic.app.playback.mini.FlingTarget.DEFAULT -> snapTo(defaultRect)
                else -> finish(
                    Rect(
                        bounds.left + drag.value.x,
                        bounds.top + drag.value.y,
                        bounds.left + drag.value.x + w,
                        bounds.top + drag.value.y + h,
                    ),
                )
            }
        },
        modifier = modifier,
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .border(1.5.dp, borderColor, RoundedCornerShape(skinLayout.miniCorner.dp)),
        ) {
            // 播放/暂停在左上角，关闭在左下角
            MiniAction(
                icon = if (playing) Icons.Default.Pause else Icons.Default.PlayArrow,
                slot = if (playing) "mini-pause" else "mini-play",
                description = if (playing) "暂停" else "播放",
                modifier = Modifier.align(Alignment.TopStart).padding(6.dp),
            ) {
                if (p.isPlaying) p.pause() else p.play()
            }
            MiniAction(
                icon = Icons.Default.Close,
                slot = "mini-close",
                description = "关闭",
                modifier = Modifier.align(Alignment.BottomStart).padding(6.dp),
            ) { onClose() }
        }
    }
}

/**
 * 小圆按钮（尺寸走版式 token miniButton，默认 24dp）：不能用 IconButton（它强制 48dp 最小点击区）。
 */
@Composable
private fun MiniAction(
    icon: ImageVector,
    description: String,
    slot: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Box(
        modifier
            .size(cn.mmusic.app.ui.theme.LocalSkinLayout.current.miniButton.dp)
            .background(Color.Black.copy(alpha = 0.32f), CircleShape)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        SkinIcon(
            slot = slot,
            fallback = icon,
            contentDescription = description,
            tint = Color.White,
            modifier = Modifier.size((cn.mmusic.app.ui.theme.LocalSkinLayout.current.miniButton * (14f / 24f)).dp),
        )
    }
}
