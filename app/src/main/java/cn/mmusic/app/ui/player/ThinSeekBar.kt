package cn.mmusic.app.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.dp

/** 和音频播放器一致的细进度条：2dp 轨道 + 12dp 圆点，无 Material Slider 大块。 */
@Composable
fun ThinSeekBar(
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    activeColor: Color = Color.White,
    activeBrush: Brush? = null,
    trackColor: Color = Color.White.copy(alpha = 0.25f),
    /** 音频播放器复用：已缓冲进度；为空不绘制 */
    bufferedFraction: Float? = null,
    bufferedColor: Color = Color.White.copy(alpha = 0.35f),
    onFinished: () -> Unit = {},
    onInteractionStart: () -> Unit = {},
) {
    val min = valueRange.start
    val max = valueRange.endInclusive.coerceAtLeast(min + 1f)
    val progress = ((value - min) / (max - min)).coerceIn(0f, 1f)
    var width by remember { mutableFloatStateOf(1f) }

    Box(
        modifier
            .fillMaxWidth()
            .height(26.dp)
            .onSizeChanged { width = it.width.toFloat().coerceAtLeast(1f) }
            .pointerInput(min, max) {
                detectTapGestures(
                    onPress = { onInteractionStart() },
                    onTap = { offset ->
                        onValueChange(min + (offset.x / width).coerceIn(0f, 1f) * (max - min))
                        onFinished()
                    },
                )
            }
            .pointerInput(min, max) {
                detectHorizontalDragGestures(
                    onDragStart = { onInteractionStart() },
                    onHorizontalDrag = { change, _ ->
                        onValueChange(min + (change.position.x / width).coerceIn(0f, 1f) * (max - min))
                    },
                    onDragEnd = { onFinished() },
                    onDragCancel = { onFinished() },
                )
            },
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(Modifier.fillMaxWidth().height(2.dp).background(trackColor))
        if (bufferedFraction != null) {
            Box(
                Modifier.fillMaxWidth(bufferedFraction.coerceIn(0f, 1f)).height(2.dp)
                    .background(bufferedColor),
            )
        }
        Box(
            Modifier.fillMaxWidth(progress).height(2.dp)
                .background(if (activeBrush != null) activeBrush else Brush.horizontalGradient(listOf(activeColor, activeColor))),
        )
        Box(
            Modifier
                .graphicsLayer { translationX = progress * width - 6.dp.toPx() }
                .size(12.dp)
                .clip(CircleShape)
                .background(activeColor),
        )
    }
}
