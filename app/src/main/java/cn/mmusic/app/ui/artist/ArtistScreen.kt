package cn.mmusic.app.ui.artist

import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.draw.blur
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import cn.mmusic.app.ui.components.AppCover
import cn.mmusic.app.ui.components.LoadingBox
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import cn.mmusic.app.ui.components.RefreshContainer
import kotlinx.coroutines.launch
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import cn.mmusic.app.data.api.ArtistRepository
import cn.mmusic.app.data.api.CookieStore
import cn.mmusic.app.data.api.NeteaseClient
import cn.mmusic.app.data.model.Track
import cn.mmusic.app.data.model.isNetease
import cn.mmusic.app.data.model.imageSized
import cn.mmusic.app.player.Playback

@Composable
fun ArtistScreen(
    artistId: Long,
    onBack: () -> Unit,
    onPlay: (List<Track>, Int, Boolean) -> Unit,
    onOpenMv: (Int) -> Unit = {},
    onOpenAlbum: (Long) -> Unit = {},
) {
    val context = LocalContext.current
    val repo = remember { ArtistRepository(NeteaseClient(CookieStore(context))) }
    var name by remember { mutableStateOf("") }
    var pic by remember { mutableStateOf<String?>(null) }
    var desc by remember { mutableStateOf<String?>(null) }
    var followed by remember { mutableStateOf(false) }
    var followBusy by remember { mutableStateOf(false) }
    var songs by remember { mutableStateOf<List<Track>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    // 歌手热门歌曲续播（R-187）
    val resumeKey = "artist:$artistId"
    // 三个 tab：0 热门歌曲 / 1 歌手MV / 2 歌手专辑（R-171）
    var tab by remember { mutableIntStateOf(0) }
    val albumRepo = remember { cn.mmusic.app.data.api.AlbumRepository(NeteaseClient(CookieStore(context))) }
    var subLoading by remember { mutableStateOf(false) }
    var descSections by remember { mutableStateOf<List<cn.mmusic.app.data.model.ArtistDescSection>>(emptyList()) }
    var refreshing by remember { mutableStateOf(false) }
    val mvFetch: suspend (Int, Int) -> Pair<List<cn.mmusic.app.data.model.ArtistMvItem>, Boolean> = remember(artistId, albumRepo) {
        { offset, limit -> albumRepo.artistMvs(artistId, limit, offset) }
    }
    val mvPaged = remember(mvFetch) { cn.mmusic.app.ui.components.PagedListState(30, mvFetch) }
    val albumFetch: suspend (Int, Int) -> Pair<List<cn.mmusic.app.data.model.ArtistAlbumItem>, Boolean> = remember(artistId, albumRepo) {
        { offset, limit -> albumRepo.artistAlbums(artistId, limit, offset) }
    }
    val albumPaged = remember(albumFetch) { cn.mmusic.app.ui.components.PagedListState(30, albumFetch) }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()

    suspend fun loadMain() {
        runCatching {
            val detail = repo.detail(artistId)
            name = detail?.name ?: ""
            pic = detail?.cover ?: detail?.avatar
            desc = detail?.briefDesc
            songs = repo.topSongs(artistId)
            followed = repo.isFollowed(artistId)
        }
    }

    suspend fun loadTab(force: Boolean = false) {
        if (tab == 0) return
        subLoading = true
        runCatching {
            if (tab == 1 && (force || mvPaged.items.isEmpty())) mvPaged.initialLoad()
            if (tab == 2 && (force || albumPaged.items.isEmpty())) albumPaged.initialLoad()
            if (tab == 3 && (force || descSections.isEmpty())) descSections = repo.desc(artistId)
        }
        subLoading = false
    }

    LaunchedEffect(artistId) {
        loading = true
        loadMain()
        loading = false
    }

    LaunchedEffect(tab) {
        loadTab(false)
    }

    val activeState: cn.mmusic.app.ui.components.PagedListState<*>? = when (tab) {
        1 -> mvPaged
        2 -> albumPaged
        else -> null
    }
    if (tab == 1) {
        cn.mmusic.app.ui.components.PagedLoadMoreEffect(
            listState = listState,
            enabled = true,
            hasMore = mvPaged.hasMore,
            loadingMore = mvPaged.loadingMore,
        ) { scope.launch { mvPaged.loadMore() } }
    }
    if (tab == 2) {
        cn.mmusic.app.ui.components.PagedLoadMoreEffect(
            listState = listState,
            enabled = true,
            hasMore = albumPaged.hasMore,
            loadingMore = albumPaged.loadingMore,
        ) { scope.launch { albumPaged.loadMore() } }
    }

    Box(Modifier.fillMaxSize()) {
        if (loading) {
            LoadingBox()
            return@Box
        }

        RefreshContainer(
            isRefreshing = refreshing,
            onRefresh = {
                scope.launch {
                    refreshing = true
                    loadMain()
                    loadTab(true)
                    refreshing = false
                }
            },
            modifier = Modifier.fillMaxSize(),
        ) {
        LazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
            item {
                // 头部：模糊歌手写真 + 头像 + 名字，参考网易云歌手页
                Box(Modifier.fillMaxWidth().height(300.dp)) {
                    AppCover(
                        url = pic?.imageSized(600),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize().graphicsLayer { alpha = 0.85f },
                    )
                    Box(
                        Modifier.fillMaxSize().background(
                            Brush.verticalGradient(
                                listOf(Color.Transparent, Color(0x66000000), Color(0xFF121212)),
                            ),
                        ),
                    )
                    Row(
                        Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(16.dp),
                        verticalAlignment = Alignment.Bottom,
                    ) {
                        AppCover(
                            url = pic?.imageSized(300),
                            contentDescription = name,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.size(96.dp).clip(CircleShape),
                        )
                        Spacer(Modifier.width(14.dp))
                        Column {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    name,
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onBackground,
                                    modifier = Modifier.weight(1f, fill = false),
                                )
                                Spacer(Modifier.width(8.dp))
                                Button(
                                    enabled = !followBusy,
                                    onClick = {
                                        if (!followBusy) {
                                            if (!cn.mmusic.app.data.api.CookieStore(context).isLoggedIn) {
                                                android.widget.Toast.makeText(
                                                    context,
                                                    "请先登录后再关注歌手",
                                                    android.widget.Toast.LENGTH_SHORT,
                                                ).show()
                                            } else {
                                                followBusy = true
                                                scope.launch {
                                                    val target = !followed
                                                    val ok = repo.follow(artistId, target)
                                                    followBusy = false
                                                    if (ok) {
                                                        followed = target
                                                        android.widget.Toast.makeText(
                                                            context,
                                                            if (target) "已关注歌手" else "已取消关注",
                                                            android.widget.Toast.LENGTH_SHORT,
                                                        ).show()
                                                    } else {
                                                        android.widget.Toast.makeText(
                                                            context,
                                                            "关注失败：可能网络异常，请稍后重试",
                                                            android.widget.Toast.LENGTH_SHORT,
                                                        ).show()
                                                    }
                                                }
                                            }
                                        }
                                    },
                                    shape = RoundedCornerShape(16.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = if (followed) {
                                            MaterialTheme.colorScheme.onBackground.copy(alpha = 0.16f)
                                        } else {
                                            MaterialTheme.colorScheme.secondary
                                        },
                                        contentColor = MaterialTheme.colorScheme.onBackground,
                                    ),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                                ) {
                                    Text(
                                        when {
                                            followBusy -> "处理中…"
                                            followed -> "已关注"
                                            else -> "关注"
                                        },
                                        style = MaterialTheme.typography.labelMedium,
                                    )
                                }
                            }
                            Text(
                                "热门 50 首 · ${songs.size} 首 · ${totalDurationText(songs)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.8f),
                            )
                            desc?.takeIf { it.isNotBlank() }?.let {
                                Text(
                                    it,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.6f),
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(top = 4.dp),
                                )
                            }
                        }
                    }
                }
            }
            item {
                Row(
                    Modifier.fillMaxWidth().clickable {
                        if (songs.isEmpty()) return@clickable
                        val start = if (cn.mmusic.app.data.config.AppConfig.defaults.continuousPlayback) {
                            val e = cn.mmusic.app.data.resume.ResumeRepository.music(resumeKey)
                            val byId = e?.let { entry -> songs.indexOfFirst { it.id == entry.trackId } } ?: -1
                            if (byId >= 0) byId else (e?.index?.coerceIn(0, songs.lastIndex) ?: 0)
                        } else 0
                        onPlay(songs, start, true)
                        Playback.resumeContextKey = resumeKey
                    }.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        Modifier.size(46.dp).clip(CircleShape).background(MaterialTheme.colorScheme.onBackground.copy(alpha = 0.12f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Default.PlayArrow, contentDescription = "播放全部", tint = MaterialTheme.colorScheme.onBackground, modifier = Modifier.size(26.dp))
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("播放热门歌曲", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        Text(
                            "${songs.size} 首 · ${totalDurationText(songs)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            // 热门歌曲 / 歌手MV / 歌手专辑（R-171）
            item {
                androidx.compose.material3.TabRow(
                    selectedTabIndex = tab,
                    containerColor = androidx.compose.ui.graphics.Color.Transparent,
                ) {
                    listOf("热门歌曲", "歌手MV", "歌手专辑", "详情").forEachIndexed { i, label ->
                        androidx.compose.material3.Tab(
                            selected = tab == i,
                            onClick = { tab = i },
                            text = { Text(label, style = MaterialTheme.typography.labelLarge) },
                            selectedContentColor = MaterialTheme.colorScheme.onBackground,
                            unselectedContentColor = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.6f),
                        )
                    }
                }
            }
            if (tab == 0) itemsIndexed(songs) { index, track ->
                cn.mmusic.app.ui.components.SongRow(
                    index = index,
                    title = track.name,
                    subtitle = track.al?.name,
                    coverUrl = track.al?.picUrl,
                    duration = track.durationText,
                    isCurrent = Playback.state.collectAsState().value.track?.takeIf { it.isNetease }?.id == track.id,
                    onClick = {
                        onPlay(songs, index, false)
                        Playback.resumeContextKey = resumeKey
                    },
                    onPlayNext = { Playback.insertNext(track) },
                    onDownload = {
                        cn.mmusic.app.player.Downloads.enqueue(
                            context,
                            track,
                            cn.mmusic.app.data.Settings.quality,
                        )
                    },
                )
            }
            if (tab == 1) {
                if (subLoading) {
                    item {
                        Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(strokeWidth = 3.dp)
                        }
                    }
                } else if (mvPaged.loading && mvPaged.items.isEmpty()) {
                    item { LoadingBox() }
                } else if (mvPaged.items.isEmpty()) {
                    item { EmptyHint("这位歌手还没有 MV") }
                } else {
                    itemsIndexed(mvPaged.items.chunked(2)) { rowIdx, row ->
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            row.forEachIndexed { i, mv ->
                                cn.mmusic.app.ui.components.VideoCard(
                                    coverUrl = mv.imgurl16v9.ifBlank { mv.imgurl },
                                    title = mv.name,
                                    playCount = mv.playCount,
                                    modifier = Modifier.weight(1f),
                                    onClick = { onOpenMv(rowIdx * 2 + i) },
                                )
                            }
                            if (row.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
            if (tab == 2) {
                if (subLoading) {
                    item {
                        Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(strokeWidth = 3.dp)
                        }
                    }
                } else if (albumPaged.loading && albumPaged.items.isEmpty()) {
                    item { LoadingBox() }
                } else if (albumPaged.items.isEmpty()) {
                    item { EmptyHint("这位歌手还没有专辑") }
                } else {
                    items(albumPaged.items.chunked(3)) { row ->
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            row.forEach { album ->
                                Column(
                                    Modifier
                                        .weight(1f)
                                        .clickable { onOpenAlbum(album.id) },
                                ) {
                                    cn.mmusic.app.ui.components.AppCover(
                                        url = album.picUrl.imageSized(400),
                                        contentDescription = album.name,
                                        modifier = Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(10.dp)),
                                    )
                                    Text(
                                        album.name,
                                        style = MaterialTheme.typography.bodySmall,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.padding(top = 6.dp),
                                    )
                                }
                            }
                            repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
            }
            if (tab == 3) {
                if (subLoading) {
                    item { LoadingBox() }
                } else if (descSections.isEmpty()) {
                    item { EmptyHint("这位歌手还没有详细介绍") }
                } else {
                    items(descSections) { section ->
                        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                            if (section.ti.isNotBlank()) {
                                Text(
                                    section.ti,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(bottom = 4.dp),
                                )
                            }
                            Text(
                                section.txt,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.8f),
                            )
                        }
                    }
                }
            }
            if (tab == 1 || tab == 2) {
                item {
                    cn.mmusic.app.ui.components.PagedFooter(
                        itemCount = activeState?.items?.size ?: 0,
                        hasMore = activeState?.hasMore == true,
                        loadingMore = activeState?.loadingMore == true,
                        onLoadMore = { scope.launch { activeState?.loadMore() } },
                    )
                }
            }

        }
        Row(
            Modifier.fillMaxWidth().padding(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回", tint = MaterialTheme.colorScheme.onBackground)
            }
        }
        }

    }
}

@Composable
private fun EmptyHint(text: String) {
    Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
        Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

private fun totalDurationText(songs: List<cn.mmusic.app.data.model.Track>): String {
    val totalMs = songs.sumOf { it.dt }
    val minutes = totalMs / 60000
    return if (minutes >= 60) "${minutes / 60} 小时 ${minutes % 60} 分钟" else "$minutes 分钟"
}
