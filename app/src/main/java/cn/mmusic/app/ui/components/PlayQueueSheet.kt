package cn.mmusic.app.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetState
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import cn.mmusic.app.data.model.Track
import cn.mmusic.app.ui.theme.isDarkTheme

/**
 * 音频播放列表（R-173）：播放队列 / 播放历史共用的底部弹层。
 * 所有需要展示「当前播放队列」的地方都调用这个组件，保证行样式一致。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlayQueueSheet(
    sheetState: SheetState,
    queue: List<Track>,
    history: List<Track>,
    currentTrackId: Long?,
    currentIndex: Int,
    onDismiss: () -> Unit,
    onJump: (Int) -> Unit,
    onRemove: (Int) -> Unit,
    onPlayHistory: (Int) -> Unit,
    onDownload: (Track) -> Unit = {},
    onDownloadAll: () -> Unit = {},
    onPlayNext: (Track) -> Unit = {},
    onDeleteDownload: (Track) -> Unit = {},
    /** 听书模式：同一队列 UI 隐藏音乐专属「播放历史/编辑」，单位改「集」；R-465 */
    isAudiobook: Boolean = false,
    /** Z家直链模式（R-552）：没有网易下载/收藏/历史，队列只保留跳转/移除/下一首。 */
    isDirect: Boolean = false,
    /** 直链/本地没有可下载地址时隐藏下载入口；默认 true 保持既有调用方。 */
    showDownload: Boolean = true,
) {
    val dark = isDarkTheme()
    val sheetColor = MaterialTheme.colorScheme.surface
    var tab by remember { mutableIntStateOf(0) }
    var editing by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf<Set<Int>>(emptySet()) }
    var showCollect by remember { mutableStateOf(false) }
    LaunchedEffect(isAudiobook) {
        if (isAudiobook) {
            tab = 0
            // R-480：从音乐队列切到听书队列时，清掉音乐编辑态，保证顶部“下载全部”始终可见
            editing = false
            selected = emptySet()
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = sheetColor,
    ) {
        Column(Modifier.fillMaxWidth().padding(bottom = 24.dp)) {
            val tabs = if (isAudiobook || isDirect) {
                listOf("播放列表 ${queue.size}")
            } else {
                listOf("播放列表 ${queue.size}", "播放历史 ${history.size}")
            }
            TabRow(selectedTabIndex = tab.coerceIn(0, tabs.lastIndex), containerColor = sheetColor) {
                tabs.forEachIndexed { index, label ->
                    Tab(selected = tab == index, onClick = { tab = index }, text = { Text(label) })
                }
            }
            if (tab == 0) {
                if (queue.isEmpty()) {
                    EmptyHint("队列是空的")
                } else {
                    Row(
                        Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (editing) {
                            Text(
                                "已选 ${selected.size} 项",
                                style = MaterialTheme.typography.labelMedium,
                                modifier = Modifier.weight(1f),
                            )
                            androidx.compose.material3.TextButton(onClick = {
                                selected = if (selected.size == queue.size) emptySet() else queue.indices.toSet()
                            }) { Text("全选") }
                            androidx.compose.material3.TextButton(onClick = {
                                editing = false
                                selected = emptySet()
                            }) { Text("完成") }
                        } else {
                            Text(
                                "共 ${queue.size} ${if (isAudiobook) "集" else "首"}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f),
                            )
                            if (showDownload) {
                                androidx.compose.material3.TextButton(onClick = onDownloadAll) {
                                    Text("下载全部")
                                }
                            }
                            if (!isAudiobook && !isDirect) {
                                IconButton(onClick = { editing = true }) {
                                    Icon(Icons.Default.Edit, contentDescription = "编辑播放列表")
                                }
                            }
                        }
                    }
                    val listState = rememberLazyListState()
                    // 打开列表时滚到正在播放的那首
                    LaunchedEffect(currentIndex) {
                        if (currentIndex in queue.indices) listState.animateScrollToItem(currentIndex)
                    }
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxWidth().height(if (editing) 340.dp else 380.dp),
                    ) {
                        itemsIndexed(queue) { index, track ->
                            if (editing) {
                                SelectableSongRow(
                                    track = track,
                                    checked = index in selected,
                                    onToggle = {
                                        selected = if (index in selected) selected - index else selected + index
                                    },
                                )
                            } else {
                                // R-236：队列里的本地歌曲直接按 uri 读文件标签，不依赖入队时的预填充
                                val local = rememberLocalRowInfo(track)
                                val durationText = rememberTrackDurationText(track)
                                SongRow(
                                    index = index,
                                    title = (local?.title ?: track.name).ifBlank {
                                        if (isAudiobook) "未知章节" else "未知歌曲"
                                    },
                                    subtitle = (local?.artist ?: track.artistsText).ifBlank {
                                        if (isAudiobook) "未知主播" else "未知歌手"
                                    },
                                    coverUrl = local?.cover ?: track.al?.picUrl,
                                    duration = durationText,
                                    isCurrent = track.id == currentTrackId || index == currentIndex,
                                    onClick = { onJump(index) },
                                    onPlayNext = { onPlayNext(track) },
                                    onDownload = if (showDownload) ({ onDownload(track) }) else null,
                                    onRemove = { onRemove(index) },
                                )
                            }
                        }
                    }
                    if (editing) {
                        val chosen = selected.mapNotNull { queue.getOrNull(it) }
                        EditActionBar(
                            selectedCount = chosen.size,
                            onPlayNext = {
                                chosen.forEach { onPlayNext(it) }
                                editing = false
                                selected = emptySet()
                            },
                            onCollect = { showCollect = true },
                            onDownload = { chosen.forEach { onDownload(it) } },
                            onDeleteDownload = { chosen.forEach { onDeleteDownload(it) } },
                            deleteLabel = "删除下载",
                        )
                        if (showCollect) {
                            CollectTracksDialog(chosen.map { it.id }) { showCollect = false }
                        }
                    }
                }
            } else {
                if (history.isEmpty()) {
                    EmptyHint("还没有听歌记录")
                } else {
                    LazyColumn(Modifier.fillMaxWidth().height(420.dp)) {
                        itemsIndexed(history) { index, track ->
                            QueueRow(
                                track = track,
                                isCurrent = track.id == currentTrackId,
                                onClick = { onPlayHistory(index) },
                            )
                        }
                    }
                }
            }
        }
    }
}

private data class LocalRowInfo(val cover: String?, val title: String?, val artist: String?)

@Composable
private fun rememberLocalRowInfo(track: Track): LocalRowInfo? {
    val uriStr = track.localUri ?: return null
    val ctx = LocalContext.current
    val info by produceState(
        initialValue = LocalRowInfo(track.al?.picUrl, null, null),
        uriStr,
        track.id,
    ) {
        val key = if (track.id > 0) track.id.toString() else uriStr.hashCode().toString()
        val cached = cn.mmusic.app.data.local.LocalCoverStore.cached(ctx, key)
        val tags = cn.mmusic.app.data.local.LocalTagCache.get(uriStr) ?: kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            runCatching {
                cn.mmusic.app.data.local.LocalTagCache.getOrLoad(ctx, android.net.Uri.parse(uriStr))
            }.getOrNull()
        }
        val cover = cached ?: tags?.coverBytes?.let {
            cn.mmusic.app.data.local.LocalCoverStore.save(ctx, key, it)
        }
        value = LocalRowInfo(cover ?: track.al?.picUrl, tags?.title, tags?.artist)
    }
    return info
}

@Composable
private fun EmptyHint(text: String) {
    Box(Modifier.fillMaxWidth().height(200.dp), contentAlignment = Alignment.Center) {
        Text(text, color = MaterialTheme.colorScheme.onBackground)
    }
}

/** 队列/历史里的一行 */
@Composable
private fun QueueRow(track: Track, isCurrent: Boolean, onClick: () -> Unit, onRemove: (() -> Unit)? = null) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(26.dp), contentAlignment = Alignment.Center) {
            if (isCurrent) PlayingBars() else Box(Modifier.width(14.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(
                text = track.name.ifBlank { "未知歌曲" },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = track.artistsText.ifBlank { "未知歌手" },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.6f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (onRemove != null) {
            IconButton(onClick = onRemove) {
                Icon(
                    Icons.Default.Close,
                    contentDescription = "移出队列",
                    tint = MaterialTheme.colorScheme.onBackground,
                )
            }
        }
    }
}
