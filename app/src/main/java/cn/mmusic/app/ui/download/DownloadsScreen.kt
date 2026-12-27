package cn.mmusic.app.ui.download

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.IconButton
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.runtime.Composable
import cn.mmusic.app.ui.components.EmptyBox
import cn.mmusic.app.ui.components.AppTopBar
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalContext
import cn.mmusic.app.data.DownloadItem
import cn.mmusic.app.data.DownloadStore
import cn.mmusic.app.data.QualityLevels
import cn.mmusic.app.data.model.Track
import cn.mmusic.app.player.Playback
import android.net.Uri

@Composable
fun DownloadsScreen(onBack: () -> Unit, onOpenPlayer: () -> Unit = {}) {
    val items by DownloadStore.items.collectAsState()
    var pendingDelete by remember { mutableStateOf<DownloadItem?>(null) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val mvRepo = androidx.compose.runtime.remember {
        cn.mmusic.app.data.api.MvRepository(
            cn.mmusic.app.data.api.NeteaseClient(cn.mmusic.app.data.api.CookieStore(context)),
        )
    }
    // R-205/R-270：打开列表时把目录里已有、但索引缺失的音视频补回来
    LaunchedEffect(Unit) {
        runCatching { cn.mmusic.app.data.VideoDownloads.sync(context) }
        runCatching { cn.mmusic.app.data.AudioDownloads.sync(context) }
    }

    Column(Modifier.fillMaxSize()) {
        AppTopBar(title = "下载管理", onBack = onBack)
        if (items.isEmpty()) {
            EmptyBox("还没有下载的内容")
            return@Column
        }
        LazyColumn(contentPadding = PaddingValues(vertical = 8.dp), modifier = Modifier.fillMaxSize()) {
            items(items) { item ->
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(item.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            if (item.kind == "video") {
                                "视频 · ${item.artist} · ${item.sizeBytes / 1024 / 1024} MB"
                            } else {
                                val source = if (item.source == Track.SOURCE_XIMALAYA) "听书" else QualityLevels.label(item.quality)
                                "${item.artist} · $source · ${item.sizeBytes / 1024 / 1024} MB"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }
                    TextButton(onClick = {
                        if (item.kind == "video") {
                            // R-205：本地视频走视频播放页；R-206：按 id 查网易补封面（离线时 cover 为 null → 默认封面）
                            scope.launch {
                                val cover = runCatching { mvRepo.coverOf(item.mvId, item.vid) }.getOrNull()
                                Playback.playLocalQueue(
                                    listOf(
                                        Playback.LocalItem(
                                            uri = Uri.parse(item.uri),
                                            title = item.name,
                                            artist = item.artist,
                                            isVideo = true,
                                            coverUrl = cover,
                                            videoId = item.vid?.takeIf { it.isNotBlank() } ?: item.mvId.takeIf { it > 0 }?.toString(),
                                        ),
                                    ),
                                    0,
                                )
                                onOpenPlayer()
                            }
                        } else {
                            Playback.playLocal(Uri.parse(item.uri), item.name, item.artist)
                        }
                    }) { Text("播放") }
                    // R-607：重新下载（覆盖已存在文件）——唯一入口；默认行为仍是「已存在即跳过」。
                    IconButton(onClick = {
                        cn.mmusic.app.player.Downloads.enqueueOverwrite(context, item)
                        android.widget.Toast.makeText(
                            context,
                            "已加入重新下载",
                            android.widget.Toast.LENGTH_SHORT,
                        ).show()
                    }) {
                        Icon(Icons.Default.Refresh, contentDescription = "重新下载")
                    }
                    IconButton(onClick = { pendingDelete = item }) {
                        Icon(Icons.Default.Delete, contentDescription = "删除")
                    }
                }
            }
        }
    }

    pendingDelete?.let { item ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("删除下载") },
            text = { Text("删除《${item.name}》？对应文件也会一起删除。") },
            confirmButton = {
                TextButton(onClick = {
                    val deleted = runCatching {
                        context.contentResolver.delete(Uri.parse(item.uri), null, null)
                    }.isSuccess
                    DownloadStore.removeByKey(item.key)
                    pendingDelete = null
                    android.widget.Toast.makeText(
                        context,
                        if (deleted) "已删除" else "已从列表移除（文件可能已被外部删除）",
                        android.widget.Toast.LENGTH_SHORT,
                    ).show()
                }) { Text("删除") }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) { Text("取消") }
            },
        )
    }
}
