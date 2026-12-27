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
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import cn.mmusic.app.data.zjia.ZJiaFavoriteEntry
import cn.mmusic.app.data.zjia.ZJiaFavoriteStore
import cn.mmusic.app.data.zjia.ZJiaHistoryEntry
import cn.mmusic.app.ui.components.AppTopBar
import cn.mmusic.app.ui.components.EmptyBox
import cn.mmusic.app.ui.components.SongRow

/** Z家 音频/视频条目收藏（R-591）：本机存储，点击从头播并尝试恢复同目录队列。 */
@Composable
fun ZJiaFavoritesScreen(
    onBack: () -> Unit,
    onOpen: (ZJiaHistoryEntry) -> Unit,
) {
    val context = LocalContext.current
    val favorites by ZJiaFavoriteStore.favorites.collectAsState()
    LaunchedEffect(Unit) { ZJiaFavoriteStore.init(context) }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        AppTopBar(title = "我的收藏", onBack = onBack)
        if (favorites.isEmpty()) {
            Box(Modifier.weight(1f).fillMaxWidth()) {
                EmptyBox("还没有收藏\n在 Z家 音频/视频播放页点收藏，条目会出现在这里")
            }
        } else {
            Text(
                "共 ${favorites.size} 条",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
            LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
                itemsIndexed(
                    favorites,
                    key = { _, entry -> "${entry.kind}:${entry.url}" },
                ) { index, entry ->
                    SongRow(
                        index = index,
                        title = entry.title.ifBlank { if (entry.isVideo) "未命名视频" else "未命名音频" },
                        subtitle = favoriteSubtitle(entry),
                        coverUrl = entry.coverUrl?.takeIf { it.isNotBlank() },
                        duration = if (entry.isVideo) "视频" else "音频",
                        onClick = { onOpen(entry.toHistoryEntry()) },
                        onRemove = { ZJiaFavoriteStore.remove(context, entry) },
                        removeLabel = "取消收藏",
                    )
                }
            }
        }
    }
}

private fun favoriteSubtitle(entry: ZJiaFavoriteEntry): String {
    val folder = entry.folder?.trim('/')?.takeIf { it.isNotBlank() }
    val type = if (entry.isVideo) "视频" else "音频"
    return if (folder != null) "$type · $folder" else type
}
