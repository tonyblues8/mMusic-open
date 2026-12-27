package cn.mmusic.app.ui.listen

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import cn.mmusic.app.data.Settings
import cn.mmusic.app.data.model.Track
import cn.mmusic.app.data.model.formatPlayCount
import cn.mmusic.app.data.ximalaya.listen.ListenAlbum
import cn.mmusic.app.data.ximalaya.listen.ListenAlbumDetail
import cn.mmusic.app.data.ximalaya.listen.ListenApi
import cn.mmusic.app.data.ximalaya.listen.ListenFavoritesStore
import cn.mmusic.app.data.ximalaya.listen.ListenHistoryStore
import cn.mmusic.app.data.ximalaya.listen.ListenTrack
import cn.mmusic.app.data.ximalaya.listen.toListenAlbum
import cn.mmusic.app.data.ximalaya.listen.toPlayableTrack
import cn.mmusic.app.ui.components.AppTopBar
import cn.mmusic.app.ui.components.DetailHeader
import cn.mmusic.app.ui.components.ErrorBox
import cn.mmusic.app.ui.components.LoadingBox
import cn.mmusic.app.ui.components.PagedListContainer
import cn.mmusic.app.ui.components.PagedListState
import cn.mmusic.app.ui.components.SongRow
import cn.mmusic.app.player.Downloads
import cn.mmusic.app.player.Playback

@Composable
fun ListenAlbumScreen(
    albumId: Long,
    onBack: () -> Unit,
    onOpenPlayer: () -> Unit,
    onOpenAlbum: (Long) -> Unit = {},
    onOpenAnchor: (Long, String) -> Unit = { _, _ -> },
) {
    val api = remember { ListenApi() }
    var detail by remember { mutableStateOf<ListenAlbumDetail?>(null) }
    var detailLoading by remember { mutableStateOf(true) }
    var detailError by remember { mutableStateOf<String?>(null) }
    var sort by remember { mutableIntStateOf(0) }
    var trackTotal by remember { mutableIntStateOf(0) }
    var reloadKey by remember { mutableIntStateOf(0) }
    val context = LocalContext.current
    val favorites by ListenFavoritesStore.albums.collectAsState()
    val isFavorite = detail?.let { d -> favorites.any { it.id == d.id } } == true
    var related by remember { mutableStateOf<List<ListenAlbum>>(emptyList()) }
    var showDownloadAll by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        ListenFavoritesStore.init(context)
        ListenHistoryStore.init(context)
    }
    LaunchedEffect(albumId, reloadKey) {
        detailLoading = true
        detailError = null
        runCatching { api.albumDetail(albumId) }
            .onSuccess { detail = it }
            .onFailure {
                detail = null
                detailError = it.message ?: "加载失败"
            }
        detailLoading = false
    }
    LaunchedEffect(detail?.id, detail?.title) {
        val d = detail ?: return@LaunchedEffect
        related = runCatching { api.relatedAlbums(d.id, d.title) }.getOrDefault(emptyList())
    }

    val tracks = remember(albumId, sort) {
        PagedListState<ListenTrack>(pageSize = 30) { offset, limit ->
            val page = offset / limit + 1
            val result = api.albumTracks(albumId, page, limit, sort)
            trackTotal = result.total
            result.tracks to result.hasMore
        }
    }
    LaunchedEffect(tracks) { tracks.initialLoad() }

    val playChapter: (ListenTrack) -> Unit = { selected ->
        val d = detail
        val loaded = tracks.items
        if (d != null && loaded.isNotEmpty()) {
            val queue = loaded.map { it.toPlayableTrack(albumId, d.title, d.anchorName, d.cover) }
            val start = loaded.indexOfFirst { it.id == selected.id }.coerceAtLeast(0)
            var nextPage = (loaded.size + tracks.pageSize - 1) / tracks.pageSize + 1
            var moreAvailable = tracks.hasMore
            val loadMore: (suspend () -> List<Track>)? = if (tracks.hasMore) {
                {
                    if (!moreAvailable) {
                        emptyList()
                    } else {
                        val page = api.albumTracks(albumId, nextPage, tracks.pageSize, sort)
                        nextPage += 1
                        moreAvailable = page.hasMore && page.tracks.isNotEmpty()
                        page.tracks.map { it.toPlayableTrack(albumId, d.title, d.anchorName, d.cover) }
                    }
                }
            } else {
                null
            }
            val resumeMs = ListenHistoryStore.resumePosition(selected.id, selected.durationSeconds * 1000L)
            Playback.playListenQueue(queue, start, loadMore, startPositionMs = resumeMs)
            onOpenPlayer()
        }
    }

    if (showDownloadAll) {
        val loadedCount = tracks.items.size
        AlertDialog(
            onDismissRequest = { showDownloadAll = false },
            title = { Text("下载全部") },
            text = {
                Text(
                    "将下载当前专辑已加载的 $loadedCount 集；目录里已有相同 id 的文件会自动跳过。",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showDownloadAll = false
                    val d = detail
                    if (d != null) {
                        tracks.items.forEach { track ->
                            Downloads.enqueue(
                                context,
                                track.toPlayableTrack(albumId, d.title, d.anchorName, d.cover),
                                Settings.quality,
                            )
                        }
                        android.widget.Toast.makeText(
                            context,
                            "已加入下载",
                            android.widget.Toast.LENGTH_SHORT,
                        ).show()
                    }
                }) { Text("下载") }
            },
            dismissButton = { TextButton(onClick = { showDownloadAll = false }) { Text("取消") } },
        )
    }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        AppTopBar(title = "专辑", onBack = onBack) {
            if (tracks.items.isNotEmpty()) {
                IconButton(onClick = { showDownloadAll = true }) {
                    Icon(Icons.Default.Download, contentDescription = "下载全部")
                }
            }
        }
        when {
            detailLoading && detail == null -> LoadingBox(Modifier.weight(1f))
            detailError != null && detail == null -> ErrorBox(
                text = "专辑加载失败：$detailError",
                modifier = Modifier.weight(1f),
                onRetry = { reloadKey++ },
            )
            detail == null -> LoadingBox(Modifier.weight(1f))
            else -> PagedListContainer(
                state = tracks,
                resetKey = sort,
                modifier = Modifier.weight(1f),
                header = {
                    item {
                        val d = detail!!
                        val count = if (trackTotal > 0) trackTotal else d.trackCount
                        val meta = buildList {
                            if (d.categoryName.isNotBlank()) add(d.categoryName)
                            if (d.playCount > 0) add("${formatPlayCount(d.playCount)} 次播放")
                            if (count > 0) add("共 $count 集")
                            add(if (d.isFinished) "已完结" else "连载中")
                            add(if (d.isPaid) "付费" else "免费")
                            if (d.updateDate.isNotBlank()) add("更新：${d.updateDate}")
                        }.joinToString(" · ")
                        val hasFooter = related.isNotEmpty() || d.tags.isNotBlank()
                        DetailHeader(
                            coverUrl = d.cover,
                            title = d.title,
                            subtitle = d.anchorName.takeIf { it.isNotBlank() }?.let { "主播：$it" },
                            meta = meta,
                            description = d.intro.takeIf { it.isNotBlank() },
                            descriptionMaxLines = 4,
                            primaryText = "播放全部",
                            onPrimary = { tracks.items.firstOrNull()?.let(playChapter) },
                            secondaryText = if (isFavorite) "已收藏" else "收藏",
                            onSecondary = { ListenFavoritesStore.toggle(context, d.toListenAlbum()) },
                            onSubtitleClick = if (d.anchorId > 0 && d.anchorName.isNotBlank()) {
                                { onOpenAnchor(d.anchorId, d.anchorName) }
                            } else null,
                            footerContent = if (hasFooter) {
                                {
                                    if (related.isNotEmpty()) {
                                        ListenRelatedAlbums(albums = related, onOpenAlbum = onOpenAlbum)
                                    }
                                    if (d.tags.isNotBlank()) {
                                        Spacer(Modifier.height(if (related.isNotEmpty()) 10.dp else 0.dp))
                                        Text(
                                            "标签：${d.tags}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            } else null,
                        )
                    }
                    item { ListenChapterSort(sort = sort, onSort = { sort = it }) }
                },
            ) {
                items(tracks.items.uniqueTracks(), key = { it.id }) { track ->
                    SongRow(
                        index = (track.index - 1).coerceAtLeast(0),
                        title = track.title,
                        subtitle = listenTrackSubtitle(track).ifBlank { null },
                        coverUrl = null,
                        showCover = false,
                        duration = listenDurationText(track.durationSeconds),
                        onClick = { playChapter(track) },
                        onDownload = {
                            detail?.let { d ->
                                Downloads.enqueue(
                                    context,
                                    track.toPlayableTrack(albumId, d.title, d.anchorName, d.cover),
                                    Settings.quality,
                                )
                                android.widget.Toast.makeText(context, "已加入下载", android.widget.Toast.LENGTH_SHORT).show()
                            }
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun ListenRelatedAlbums(albums: List<ListenAlbum>, onOpenAlbum: (Long) -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        Text(
            "相关专辑",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
        )
        Spacer(Modifier.height(8.dp))
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            albums.forEach { album ->
                Box(Modifier.width(116.dp)) {
                    ListenAlbumCard(album = album, onClick = { onOpenAlbum(album.id) })
                }
            }
        }
    }
}

@Composable
private fun ListenChapterSort(sort: Int, onSort: (Int) -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("章节", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = sort == 0,
                onClick = { onSort(0) },
                label = { Text("正序", style = MaterialTheme.typography.labelMedium) },
            )
            FilterChip(
                selected = sort == 1,
                onClick = { onSort(1) },
                label = { Text("倒序", style = MaterialTheme.typography.labelMedium) },
            )
        }
    }
}
