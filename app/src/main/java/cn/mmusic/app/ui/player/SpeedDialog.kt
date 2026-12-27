package cn.mmusic.app.ui.player

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import cn.mmusic.app.playback.PlaybackSpeed
import kotlin.math.abs

/** 共享倍速选择弹窗（R-430）：音乐播放页 / 影视播放页共用。选项与持久化在 [PlaybackSpeed]。 */
@Composable
fun SpeedDialog(current: Float, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("播放倍速") },
        text = {
            Column {
                PlaybackSpeed.VALUES.forEach { v ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable { PlaybackSpeed.set(v); onDismiss() }
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(
                            selected = abs(current - v) < 0.001f,
                            onClick = { PlaybackSpeed.set(v); onDismiss() },
                        )
                        Text(PlaybackSpeed.label(v))
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("关闭") } },
    )
}
