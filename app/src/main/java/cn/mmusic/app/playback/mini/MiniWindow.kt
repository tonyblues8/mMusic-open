package cn.mmusic.app.playback.mini

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntOffset
import kotlin.math.roundToInt

/**
 * 小窗统一框架（阶段 5 / D-46）：**一套策略/几何/手势/持久化，两种式样**。
 *
 * | 式样 | 用途 | 行为 |
 * |---|---|---|
 * | [MiniWindowStyle.DOCKED] | 音频小播放条（[cn.mmusic.app.ui.player.MiniPlayer]） | 固定贴底栏上方、全宽、不拖动 |
 * | [MiniWindowStyle.FLOATING] | 影视小窗（[cn.mmusic.app.ui.movie.MovieMiniOverlay]） | 浮动矩形、拖拽/甩动吸附/位置记忆 |
 *
 * 共用部分：可见性策略（[MiniWindowPolicy]）、甩动/钳制几何（本文件）、位置持久化（Settings.miniX/miniY）。
 * 各自独有：内容与按钮（式样适配器）、FLOATING 的吸附动画。
 */
enum class MiniWindowStyle { DOCKED, FLOATING }

/** 甩动判定：距离 + 平均速度 + 手势时长三条同时满足，避免慢拖被误判 */
const val FLING_SPEED = 1300f
const val FLING_DISTANCE_RATIO = 0.08f
const val FLING_MAX_MS = 500L

enum class FlingTarget { NONE, TOP, DEFAULT }

/**
 * 甩动方向判定（纯函数，方便单测）。
 * @param delta 手势总位移（px）
 * @param speed 平均速度（px/s）= 总位移 / 手势时长
 * @param gestureMs 手势总时长（ms）
 * @param screenHeight 容器高度（px）
 */
fun decideFling(delta: Offset, speed: Float, gestureMs: Long, screenHeight: Float): FlingTarget {
    if (gestureMs > FLING_MAX_MS || speed < FLING_SPEED) return FlingTarget.NONE
    val far = screenHeight * FLING_DISTANCE_RATIO
    return when {
        delta.y < -far -> FlingTarget.TOP
        delta.y > far -> FlingTarget.DEFAULT
        else -> FlingTarget.NONE
    }
}

/** 拖动位移钳制：保证小窗始终在容器内（纯函数，方便单测） */
fun clampDragTranslation(
    bounds: Rect,
    translation: Offset,
    containerW: Float,
    containerH: Float,
): Offset {
    val maxX = (containerW - bounds.width).coerceAtLeast(0f)
    val maxY = (containerH - bounds.height).coerceAtLeast(0f)
    val left = (bounds.left + translation.x).coerceIn(0f, maxX)
    val top = (bounds.top + translation.y).coerceIn(0f, maxY)
    return Offset(left - bounds.left, top - bounds.top)
}

/**
 * FLOATING 式样的手势层：**手势节点固定在当前 bounds 不动**，只移动里面的视觉层（[dragOffset]）。
 * 如果手势层自己跟着动，Compose 会把指针坐标反向补偿，窗口就会拖在手指后面（L-154）。
 *
 * - 点（没拖过）→ [onTap]
 * - 拖动 → [dragOffset] = 钳制后的位移
 * - 松手 → [onDragEnd](总位移, 平均速度, 手势时长)（由式样决定甩到哪/停在哪）
 * - 开始拖 → [onDragStart]（式样用来取消正在跑的吸附动画）
 */
@Composable
fun FloatingMiniWindow(
    bounds: Rect,
    containerSize: DpSize,
    dragOffset: MutableState<Offset>,
    onTap: () -> Unit,
    onDragStart: () -> Unit = {},
    onDragEnd: (delta: Offset, speed: Float, gestureMs: Long) -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val density = LocalDensity.current
    val rootW = with(density) { containerSize.width.toPx() }
    val rootH = with(density) { containerSize.height.toPx() }
    val drag = dragOffset
    Box(
        modifier
            .offset { IntOffset(bounds.left.roundToInt(), bounds.top.roundToInt()) }
            .size(with(density) { bounds.width.toDp() }, with(density) { bounds.height.toDp() })
            .pointerInput(rootW, rootH, bounds) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    if (down.isConsumed) return@awaitEachGesture
                    onDragStart()
                    val start = drag.value
                    var lastTime = down.uptimeMillis
                    var total = Offset.Zero
                    var dragged = false
                    var last = down.position
                    do {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        val delta = change.position - last
                        last = change.position
                        lastTime = change.uptimeMillis
                        total += delta
                        if (!dragged && (start + total).getDistance() > viewConfiguration.touchSlop) {
                            dragged = true
                        }
                        if (dragged) {
                            change.consume()
                            drag.value = clampDragTranslation(bounds, start + total, rootW, rootH)
                        }
                    } while (event.changes.any { it.pressed })

                    if (!dragged) {
                        onTap()
                    } else {
                        val gestureMs = (lastTime - down.uptimeMillis).coerceAtLeast(1L)
                        val speed = total.getDistance() / (gestureMs / 1000f)
                        onDragEnd(total, speed, gestureMs)
                    }
                }
            },
    ) {
        Box(
            Modifier
                .offset { IntOffset(drag.value.x.roundToInt(), drag.value.y.roundToInt()) }
                .size(with(density) { bounds.width.toDp() }, with(density) { bounds.height.toDp() }),
        ) {
            content()
        }
    }
}
