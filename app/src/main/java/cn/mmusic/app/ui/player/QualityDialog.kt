package cn.mmusic.app.ui.player

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import cn.mmusic.app.data.QualityLevels
import cn.mmusic.app.data.Settings
import cn.mmusic.app.player.Playback
import cn.mmusic.app.ui.theme.isDarkTheme

/** 音质选择弹层（R-178：从 PlayerScreen 抽出） */
@Composable
internal fun QualityDialog(actualLevel: String?, hint: String?, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("选择音质") },
        text = {
            Column {
                QualityLevels.ALL.forEach { (level, label) ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable {
                                Playback.setQuality(level)
                                onDismiss()
                            }
                            .padding(vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(
                            selected = (actualLevel ?: Settings.quality) == level,
                            onClick = {
                                Playback.setQuality(level)
                                onDismiss()
                            },
                        )
                        Text(label, style = MaterialTheme.typography.bodyLarge)
                    }
                }
                hint?.let {
                    Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelSmall)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Icon(Icons.Default.Close, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("关闭")
            }
        },
        containerColor = MaterialTheme.colorScheme.surface,
    )
}
