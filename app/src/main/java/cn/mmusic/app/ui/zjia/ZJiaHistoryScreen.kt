package cn.mmusic.app.ui.zjia

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import cn.mmusic.app.data.resume.ResumeRepository
import cn.mmusic.app.data.zjia.ZJiaHistoryEntry
import cn.mmusic.app.ui.components.AppTopBar
import cn.mmusic.app.ui.components.EmptyBox
import cn.mmusic.app.ui.components.SongRow
import cn.mmusic.app.ui.components.formatPlayerTime

/** Z家播放历史（R-557）：音频/视频最近播放与进度，点击即从续播位置进入。 */
@Composable
fun ZJiaHistoryScreen(
    onBack: () -> Unit,
    onOpen: (ZJiaHistoryEntry) -> Unit,
) {
    val context = LocalContext.current
    val revision by ResumeRepository.zJiaHistoryRevision.collectAsState()
    var entries by remember { mutableStateOf(ResumeRepository.zJiaHistory(context)) }
    LaunchedEffect(revision) {
        entries = ResumeRepository.zJiaHistory(context)
    }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        AppTopBar(title = "播放历史", onBack = onBack)
        if (entries.isEmpty()) {
            Box(Modifier.weight(1f).fillMaxWidth()) {
                EmptyBox("还没有播放历史\n播放过的 Z家 音频/视频会出现在这里")
            }
        } else {
            Text(
                "共 ${entries.size} 条",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
            LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
                itemsIndexed(
                    entries,
                    key = { _, entry -> "${entry.kind}:${entry.url}" },
                ) { index, entry ->
                    SongRow(
                        index = index,
                        title = entry.title.ifBlank { if (entry.isVideo) "未命名视频" else "未命名音频" },
                        subtitle = historySubtitle(entry),
                        coverUrl = entry.coverUrl?.takeIf { it.isNotBlank() },
                        duration = if (entry.durationMs > 0) formatPlayerTime(entry.durationMs) else "",
                        onClick = { onOpen(entry) },
                    )
                }
            }
        }
    }
}

private fun historySubtitle(entry: ZJiaHistoryEntry): String {
    val type = if (entry.isVideo) "视频" else "音频"
    if (entry.positionMs <= 0L) return type
    val seen = if (entry.isVideo) "上次看到" else "上次听到"
    return "$type · $seen ${formatPlayerTime(entry.positionMs)}"
}
