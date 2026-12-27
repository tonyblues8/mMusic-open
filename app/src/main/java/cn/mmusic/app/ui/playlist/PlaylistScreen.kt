package cn.mmusic.app.ui.playlist

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import cn.mmusic.app.data.api.CookieStore
import cn.mmusic.app.data.api.NeteaseClient
import cn.mmusic.app.data.api.PlaylistRepository
import cn.mmusic.app.data.model.PlaylistDetail
import cn.mmusic.app.data.model.Track
import cn.mmusic.app.data.model.isNetease
import cn.mmusic.app.data.model.formatPlayCount
import cn.mmusic.app.data.model.imageSized
import cn.mmusic.app.player.Downloads
import cn.mmusic.app.player.Playback
import cn.mmusic.app.ui.components.AppCover
import cn.mmusic.app.ui.components.AppTopBar
import cn.mmusic.app.ui.components.CollectTracksDialog
import cn.mmusic.app.ui.components.EditActionBar
import cn.mmusic.app.ui.components.SelectableSongRow
import cn.mmusic.app.ui.components.SongRow
import kotlinx.coroutines.launch

/** 歌单数据缓存：从播放页返回时不该重新拉一遍，体验上应该瞬时可见 */
private object PlaylistCache {
    private val data = mutableMapOf<Long, Pair<PlaylistDetail, List<Track>>>()
    fun get(id: Long): Pair<PlaylistDetail, List<Track>>? = data[id]
    fun put(id: Long, detail: PlaylistDetail, tracks: List<Track>) { data[id] = detail to tracks }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlaylistScreen(
    playlistId: Long,
    onBack: () -> Unit,
    onPlay: (List<Track>, Int, Boolean) -> Unit,
    onOpenComments: () -> Unit = {},
) {
    val context = LocalContext.current
    val repo = remember { PlaylistRepository(NeteaseClient(CookieStore(context))) }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val playerState by Playback.state.collectAsState()

    val cached = remember(playlistId) { PlaylistCache.get(playlistId) }
    var detail by remember { mutableStateOf(cached?.first) }
    var favorite by remember { mutableStateOf(cached?.first?.subscribed == true) }
    var favoriteBusy by remember { mutableStateOf(false) }
    var favoriteCooldownUntil by remember { mutableStateOf(0L) }
    var editing by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf<Set<Long>>(emptySet()) }
    var showCollect by remember { mutableStateOf(false) }
    var showDownloadAll by remember { mutableStateOf(false) }

    val paged = cn.mmusic.app.ui.components.rememberPagedList(
        pageSize = PlaylistRepository.PAGE_SIZE,
    ) { offset, limit ->
        if (offset == 0) {
            detail = try {
                repo.detail(playlistId)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                detail
            }
        }
        val page = repo.tracks(playlistId, offset, limit)
        page to (page.size >= limit)
    }

    LaunchedEffect(playlistId) {
        paged.initialLoad()
        detail?.let {
            favorite = it.subscribed
            PlaylistCache.put(playlistId, it, paged.items)
        }
    }

    val resumeKey = cn.mmusic.app.data.PlaylistResume.keyPlaylist(playlistId)
    fun resumeStartIndex(): Int {
        if (!cn.mmusic.app.data.config.AppConfig.defaults.continuousPlayback) return 0
        val e = cn.mmusic.app.data.resume.ResumeRepository.music(resumeKey) ?: return 0
        val idx = paged.items.indexOfFirst { it.id == e.trackId }
        return if (idx >= 0) idx else e.index.coerceIn(0, (paged.items.size - 1).coerceAtLeast(0))
    }
    LaunchedEffect(playerState.track?.source, playerState.track?.id, paged.items.size) {
        val t = playerState.track?.takeIf { it.isNetease } ?: return@LaunchedEffect
        val idx = paged.items.indexOfFirst { it.id == t.id }
        if (idx >= 0) cn.mmusic.app.data.resume.ResumeRepository.saveMusic(resumeKey, t.id, idx, 0L)
    }

    LaunchedEffect(paged.items.size) {
        detail?.let { PlaylistCache.put(playlistId, it, paged.items) }
    }

    LaunchedEffect(playlistId) {
        snapshotFlow { listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1 }
            .collect { last -> paged.maybeLoadMore(last) }
    }

    fun exitEdit() {
        editing = false
        selected = emptySet()
    }

    fun downloadAll() {
        paged.items.forEach { Downloads.enqueue(context, it, cn.mmusic.app.data.Settings.quality) }
    }

    fun share() {
        val url = "https://music.163.com/playlist?id=$playlistId"
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, detail?.name.orEmpty())
            putExtra(Intent.EXTRA_TEXT, "${detail?.name.orEmpty()} $url")
        }
        runCatching { context.startActivity(Intent.createChooser(send, "分享歌单")) }
    }

    Column(Modifier.fillMaxSize()) {
        AppTopBar(
            title = if (editing) "已选 ${selected.size} 项" else (detail?.name ?: "歌单"),
            onBack = { if (editing) exitEdit() else onBack() },
        ) {
            if (editing) {
                TextButton(onClick = {
                    selected = if (selected.size == paged.items.size) emptySet() else paged.items.map { it.id }.toSet()
                }) { Text("全选") }
                TextButton(onClick = { exitEdit() }) { Text("完成") }
            }
        }

        Box(Modifier.fillMaxSize()) {
            cn.mmusic.app.ui.components.PagedListContainer(
                state = paged,
                listState = listState,
                contentPadding = PaddingValues(bottom = if (editing) 72.dp else 24.dp),
                emptyText = "暂无歌曲",
            ) {
                if (!editing) {
                    item {
                        PlaylistHeader(
                            detail = detail,
                            loaded = paged.items.size,
                            favorite = favorite,
                            favoriteBusy = favoriteBusy,
                            onPlayAll = {
                                if (paged.items.isNotEmpty()) {
                                    onPlay(paged.items, resumeStartIndex(), true)
                                    Playback.resumeContextKey = resumeKey
                                }
                            },
                            onShare = { share() },
                            onComments = onOpenComments,
                            onToggleFavorite = {
                                if (favoriteBusy) return@PlaylistHeader
                                val loggedIn = cn.mmusic.app.data.api.CookieStore(context).isLoggedIn
                                if (!loggedIn) {
                                    android.widget.Toast.makeText(
                                        context,
                                        "请先登录后再收藏歌单",
                                        android.widget.Toast.LENGTH_SHORT,
                                    ).show()
                                    return@PlaylistHeader
                                }
                                val now = System.currentTimeMillis()
                                if (now < favoriteCooldownUntil) {
                                    val left = ((favoriteCooldownUntil - now) / 1000).coerceAtLeast(1)
                                    android.widget.Toast.makeText(
                                        context,
                                        "操作过于频繁，请 ${left} 秒后再试",
                                        android.widget.Toast.LENGTH_SHORT,
                                    ).show()
                                    return@PlaylistHeader
                                }
                                favoriteBusy = true
                                scope.launch {
                                    val target = !favorite
                                    var result = repo.subscribeResult(playlistId, target)
                                    // 只有网络类异常才重试；405 等业务错误重试只会继续撞限流
                                    if (result.isFailure &&
                                        result.exceptionOrNull() !is cn.mmusic.app.data.api.PlaylistRepository.SubscribeException
                                    ) {
                                        kotlinx.coroutines.delay(700)
                                        result = repo.subscribeResult(playlistId, target)
                                    }
                                    favoriteBusy = false
                                    if (result.isSuccess) {
                                        favorite = target
                                        android.widget.Toast.makeText(
                                            context,
                                            if (target) "已收藏歌单" else "已取消收藏",
                                            android.widget.Toast.LENGTH_SHORT,
                                        ).show()
                                    } else {
                                        val err = result.exceptionOrNull()
                                        if (err is cn.mmusic.app.data.api.PlaylistRepository.SubscribeException && err.code == 405) {
                                            favoriteCooldownUntil = System.currentTimeMillis() + 60_000L
                                            android.widget.Toast.makeText(
                                                context,
                                                "操作过于频繁，已暂停收藏 60 秒后再试",
                                                android.widget.Toast.LENGTH_LONG,
                                            ).show()
                                        } else {
                                            val reason = err?.message?.take(80)
                                            android.widget.Toast.makeText(
                                                context,
                                                if (reason.isNullOrBlank()) "收藏失败：网络异常" else "收藏失败：$reason",
                                                android.widget.Toast.LENGTH_LONG,
                                            ).show()
                                        }
                                    }
                                }
                            },
                            onDownloadAll = { showDownloadAll = true },
                            onEdit = { editing = true },
                        )
                    }
                }
                itemsIndexed(paged.items) { index, track ->
                    if (editing) {
                        SelectableSongRow(
                            track = track,
                            checked = track.id in selected,
                            onToggle = {
                                selected = if (track.id in selected) selected - track.id else selected + track.id
                            },
                        )
                    } else {
                        SongRow(
                            index = index,
                            title = track.name,
                            subtitle = track.artistsText,
                            coverUrl = track.al?.picUrl,
                            duration = track.durationText,
                            isCurrent = playerState.track?.takeIf { it.isNetease }?.id == track.id,
                            onClick = {
                                onPlay(paged.items, index, false)
                                Playback.resumeContextKey = resumeKey
                            },
                            onPlayNext = { Playback.insertNext(track) },
                            onDownload = { Downloads.enqueue(context, track, cn.mmusic.app.data.Settings.quality) },
                        )
                    }
                }
            }
            if (editing) {
                EditActionBar(
                    selectedCount = selected.size,
                    onPlayNext = {
                        paged.items.filter { it.id in selected }.forEach { Playback.insertNext(it) }
                        exitEdit()
                    },
                    onCollect = { showCollect = true },
                    onDownload = {
                        paged.items.filter { it.id in selected }
                            .forEach { Downloads.enqueue(context, it, cn.mmusic.app.data.Settings.quality) }
                    },
                    onDeleteDownload = {
                        paged.items.filter { it.id in selected }.forEach { Downloads.remove(context, it.id) }
                    },
                    deleteLabel = "删除下载",
                    modifier = Modifier.align(Alignment.BottomCenter),
                )
            }
        }
    }

    if (showCollect) {
        CollectTracksDialog(selected.toList()) { showCollect = false }
    }

    if (showDownloadAll) {
        AlertDialog(
            onDismissRequest = { showDownloadAll = false },
            title = { Text("下载全部") },
            text = { Text("将下载歌单中 ${paged.items.size} 首歌曲；目录里已有相同 id 的文件会自动跳过。") },
            confirmButton = {
                TextButton(onClick = { showDownloadAll = false; downloadAll() }) { Text("下载") }
            },
            dismissButton = { TextButton(onClick = { showDownloadAll = false }) { Text("取消") } },
        )
    }
}

@Composable
private fun PlaylistHeader(
    detail: PlaylistDetail?,
    loaded: Int,
    favorite: Boolean,
    favoriteBusy: Boolean,
    onPlayAll: () -> Unit,
    onShare: () -> Unit,
    onComments: () -> Unit,
    onToggleFavorite: () -> Unit,
    onDownloadAll: () -> Unit,
    onEdit: () -> Unit,
) {
    Column(
        Modifier.fillMaxWidth().background(
            Brush.verticalGradient(
                if (cn.mmusic.app.ui.theme.isDarkTheme()) {
                    listOf(Color(0xFF3A2A2A), Color(0xFF171717), Color(0xFF0E0E0E))
                } else {
                    listOf(Color(0xFFFFFFFF), Color(0xFFF0F0F0), Color(0xFFF3F3F3))
                },
            ),
        ),
    ) {
        Row(Modifier.fillMaxWidth().padding(16.dp)) {
            AppCover(
                url = detail?.coverImgUrl?.imageSized(400),
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(120.dp).clip(RoundedCornerShape(12.dp)),
            )
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    detail?.name ?: "歌单",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                detail?.creator?.nickname?.let {
                    Text(
                        "👤 $it",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.8f),
                        modifier = Modifier.padding(top = 6.dp),
                    )
                }
                Text(
                    buildString {
                        append(detail?.trackCount ?: loaded).append(" 首")
                        detail?.playCount?.takeIf { it > 0 }?.let {
                            append(" · ").append(formatPlayCount(it)).append(" 播放")
                        }
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.7f),
                    modifier = Modifier.padding(top = 2.dp),
                )
                detail?.description?.takeIf { it.isNotBlank() }?.let {
                    Text(
                        it.replace("\n", " "),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.6f),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                }
            }
        }

        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            HeaderPill("分享", Icons.Default.Share, Modifier.weight(1f)) { onShare() }
            HeaderPill("评论 ${detail?.commentCount ?: 0}", Icons.Outlined.ChatBubbleOutline, Modifier.weight(1f)) { onComments() }
            HeaderPill(
                when {
                    favoriteBusy -> "处理中…"
                    favorite -> "已收藏"
                    else -> "收藏"
                },
                if (favorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                Modifier.weight(1f),
            ) { onToggleFavorite() }
        }

        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                Modifier.weight(1f).clip(RoundedCornerShape(24.dp)).clickable { onPlayAll() }.padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier.size(46.dp).clip(CircleShape).background(MaterialTheme.colorScheme.secondary),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Default.PlayArrow, contentDescription = "播放全部", tint = Color.White, modifier = Modifier.size(28.dp))
                }
                Spacer(Modifier.width(12.dp))
                Column {
                    Text("播放全部", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text(
                        "${detail?.trackCount ?: loaded} 首",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            IconButton(onClick = onDownloadAll) {
                Icon(Icons.Default.Download, contentDescription = "下载全部")
            }
            IconButton(onClick = onEdit) {
                Icon(Icons.Default.Edit, contentDescription = "编辑歌单")
            }
        }
    }
}

@Composable
private fun HeaderPill(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, modifier: Modifier, onClick: () -> Unit) {
    Row(
        modifier.clip(RoundedCornerShape(20.dp))
            .background(MaterialTheme.colorScheme.onBackground.copy(alpha = 0.10f))
            .clickable(onClick = onClick)
            .padding(vertical = 9.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(6.dp))
        Text(label, style = MaterialTheme.typography.labelMedium)
    }
}
