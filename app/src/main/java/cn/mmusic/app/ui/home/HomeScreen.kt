package cn.mmusic.app.ui.home

import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.QueueMusic
import androidx.compose.material.icons.filled.Radio
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import cn.mmusic.app.ui.components.RefreshContainer
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import cn.mmusic.app.ui.components.RefreshContainer
import androidx.compose.runtime.Composable
import cn.mmusic.app.ui.components.AppCover
import cn.mmusic.app.ui.components.LoadingBox
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import cn.mmusic.app.data.api.CookieStore
import cn.mmusic.app.data.api.DiscoverRepository
import cn.mmusic.app.data.api.FreeListenRepository
import cn.mmusic.app.data.api.HomeExtrasRepository
import cn.mmusic.app.data.api.ShelfItem
import cn.mmusic.app.data.api.NeteaseClient
import cn.mmusic.app.data.model.BannerItem
import cn.mmusic.app.data.model.CardItem
import cn.mmusic.app.data.model.withCover
import cn.mmusic.app.data.model.NewsongItem
import cn.mmusic.app.data.model.RightsData
import cn.mmusic.app.data.model.imageSized
import cn.mmusic.app.player.Playback
import cn.mmusic.app.ui.components.CoverCard
import cn.mmusic.app.ui.components.EntryCard
import cn.mmusic.app.ui.components.SectionTitle
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private data class QuickEntry(val label: String, val icon: ImageVector)

/** R-487：与顶部入口同一套 Material 图标，不再使用 emoji（避免同动作两套图标） */
private val QuickEntries = listOf(
    QuickEntry("排行榜", Icons.Default.EmojiEvents),
    QuickEntry("歌单", Icons.Default.QueueMusic),
    QuickEntry("歌星", Icons.Default.Mic),
    QuickEntry("曲风", Icons.Default.MusicNote),
    QuickEntry("精品", Icons.Default.AutoAwesome),
    QuickEntry("电台", Icons.Default.Radio),
    QuickEntry("私人FM", Icons.Default.Headphones),
    QuickEntry("本地", Icons.Default.Folder),
)

@Composable
fun HomeScreen(
    loggedIn: Boolean,
    onOpenPlaylist: (Long) -> Unit,
    onOpenSearch: () -> Unit,
    onOpenFreeListen: () -> Unit,
    onOpenArtists: () -> Unit,
    onOpenGenres: () -> Unit,
    onOpenHighQuality: () -> Unit,
    onOpenToplist: () -> Unit = {},
    onOpenPlaylistCategory: () -> Unit = {},
    onOpenDiscoverMore: () -> Unit = {},
    onOpenLocal: () -> Unit,
    onOpenDownloads: () -> Unit,
    onOpenRadio: () -> Unit,
    onOpenPrivateContent: () -> Unit = {},
    onOpenPrivateVideo: (Long, String, String?) -> Unit = { _, _, _ -> },
    onOpenPodcast: () -> Unit,
    onOpenPodcastCategory: (Long, String) -> Unit = { _, _ -> },
    onBannerClick: (cn.mmusic.app.data.model.BannerItem) -> Unit,
    onOpenNewSongs: () -> Unit,
    onOpenRecommend: () -> Unit = {},
    onOpenExtras: (String, String) -> Unit = { _, _ -> },
    onOpenMvAll: () -> Unit = {},
    onOpenWeb: (String, String) -> Unit = { _, _ -> },
    onOpenMv: (Long, String, String?, String?) -> Unit = { _, _, _, _ -> },
    // 首页「推荐MV」卡片：打开 MV 页（原来的 MV tab 内容）
    onOpenMvHub: () -> Unit = {},
    onOpenDigitalAlbum: (Long, String) -> Unit = { _, _ -> },
    onOpenVideoGroup: (Long, String) -> Unit = { _, _ -> },
) {
    val context = LocalContext.current
    val repo = remember { DiscoverRepository(NeteaseClient(CookieStore(context))) }
    val rightsRepo = remember { FreeListenRepository(NeteaseClient(CookieStore(context))) }
    val extrasRepo = remember {
        HomeExtrasRepository(NeteaseClient(CookieStore(context)), cacheDir = context.cacheDir)
    }
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()

    var banners by remember { mutableStateOf<List<BannerItem>>(emptyList()) }
    // 每日推荐（/recommend/songs/v1，匿名也有内容）
    var daily by remember { mutableStateOf<List<cn.mmusic.app.data.model.Track>>(emptyList()) }
    var playlists by remember { mutableStateOf<List<CardItem>>(emptyList()) }
    var newSongs by remember { mutableStateOf<List<NewsongItem>>(emptyList()) }
    // 独家放送（R-170）
    var privateContent by remember { mutableStateOf<List<cn.mmusic.app.data.model.PrivateContent>>(emptyList()) }
    val privateRepo = remember { cn.mmusic.app.data.api.PrivateContentRepository(NeteaseClient(CookieStore(context))) }
    var difm by remember { mutableStateOf<List<ShelfItem>>(emptyList()) }
    var podcasts by remember { mutableStateOf<List<ShelfItem>>(emptyList()) }
    var digitalAlbums by remember { mutableStateOf<List<ShelfItem>>(emptyList()) }
    var videoCats by remember { mutableStateOf<List<ShelfItem>>(emptyList()) }
    var programs by remember { mutableStateOf<List<ShelfItem>>(emptyList()) }
    var mvShort by remember { mutableStateOf<List<ShelfItem>>(emptyList()) }
    var radarPlaylists by remember { mutableStateOf<List<ShelfItem>>(emptyList()) }
    var trendPlaylists by remember { mutableStateOf<List<ShelfItem>>(emptyList()) }
    var rights by remember { mutableStateOf<RightsData?>(null) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var refreshing by remember { mutableStateOf(false) }

    suspend fun load() {
        loading = true
        error = null
        try {
            coroutineScope {
                val b = async { repo.banners() }
                val p = async { repo.personalized(12) }
                val n = async { repo.newSongs(9) }
                Triple(b.await(), p.await(), n.await())
            }.let { (b, p, n) ->
                banners = b
                playlists = p
                newSongs = n
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            error = e.message ?: "加载失败"
        }
        runCatching { repo.dailySongs() }.onSuccess { daily = it }
        runCatching { privateRepo.list(limit = 9, offset = 0) }.onSuccess { (list, _) -> privateContent = list }
        // 扩展栏目互不依赖，并发拉取，弱网下首屏更快
        coroutineScope {
            val d = async { runCatching { extrasRepo.difm() }.getOrDefault(emptyList()) }
            val pc = async { runCatching { extrasRepo.podcastCategories() }.getOrDefault(emptyList()) }
            val da = async { runCatching { extrasRepo.digitalAlbums("Z_H", 9) }.getOrDefault(emptyList()) }
            val vc = async { runCatching { extrasRepo.videoCategories() }.getOrDefault(emptyList()) }
            val pr = async { runCatching { extrasRepo.recommendPrograms(9) }.getOrDefault(emptyList()) }
            val mv = async { runCatching { extrasRepo.mvAll("", "", 9, 0).first }.getOrDefault(emptyList()) }
            val rt = async { runCatching { extrasRepo.radarAndTrendPlaylists() }.getOrDefault(emptyList<ShelfItem>() to emptyList()) }
            difm = d.await(); podcasts = pc.await(); digitalAlbums = da.await()
            videoCats = vc.await(); programs = pr.await(); mvShort = mv.await()
            // R-201：后台预取第一个视频分类的首屏，点进去不用再等搜索接口
            if (videoCats.isNotEmpty()) {
                cn.mmusic.app.data.AppScope.scope.launch {
                    runCatching { extrasRepo.prefetchFirstVideoCategory(videoCats) }
                }
            }
            rt.await().let { (r, t) -> radarPlaylists = r; trendPlaylists = t }
        }
        if (loggedIn) {
            rightsRepo.rights().onSuccess { rights = it }
        }
        loading = false
    }

    LaunchedEffect(Unit) { load() }

    fun playProgram(item: ShelfItem) {
        val sid = item.songId ?: return
        cn.mmusic.app.player.Playback.playQueue(
            listOf(
                cn.mmusic.app.data.model.Track(id = sid, name = item.title)
                    .withCover(item.cover),
            ),
            0,
        )
    }

    suspend fun startFm() {
        runCatching { repo.personalFm() }
            .onSuccess { tracks ->
                if (tracks.isNotEmpty()) Playback.playQueue(tracks, 0, explicitContinuous = true)
            }
    }

    Column(Modifier.fillMaxSize()) {
        HomeTopBar(
            onOpenSearch = onOpenSearch,
            onOpenToplist = onOpenToplist,
            onOpenPlaylistCategory = onOpenPlaylistCategory,
            onOpenArtists = onOpenArtists,
            onOpenGenres = onOpenGenres,
        )
        if (loading && playlists.isEmpty()) {
            LoadingBox(Modifier.weight(1f))
        } else if (error != null && playlists.isEmpty()) {
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("首页加载失败：$error", color = MaterialTheme.colorScheme.error)
                    TextButton(onClick = { scope.launch { load() } }) {
                        Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("重试")
                    }
                }
            }
        } else {
            RefreshContainer(
                isRefreshing = refreshing,
                onRefresh = {
                    refreshing = true
                    scope.launch { load(); refreshing = false }
                },
                modifier = Modifier.weight(1f),
            ) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 24.dp),
            ) {
        if (banners.isNotEmpty()) item { BannerPager(banners, onBannerClick) }
        if (daily.isNotEmpty()) item {
            DailyRecommendCard(daily) { cn.mmusic.app.player.Playback.playQueue(daily, 0, explicitContinuous = true) }
        }
        if (loggedIn) item { FreeListenCard(rights, onOpenFreeListen) }
        item {
            QuickEntryGrid(
                onOpenArtists = onOpenArtists,
                onOpenGenres = onOpenGenres,
                onOpenHighQuality = onOpenHighQuality,
                onOpenToplist = onOpenToplist,
                onOpenPlaylistCategory = onOpenPlaylistCategory,
                onOpenLocal = onOpenLocal,
                onOpenRadio = onOpenRadio,
                onStartFm = { scope.launch { startFm() } },
            )
        }
        HomeShelfNoMore("雷达歌单", radarPlaylists, onOpenPlaylist)
        HomeShelfNoMore("趋势歌单", trendPlaylists, onOpenPlaylist)

        if (privateContent.isNotEmpty()) {
            item { SectionTitle("独家放送", "更多", onOpenPrivateContent) }
            item {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(privateContent) { item ->
                        cn.mmusic.app.ui.components.VideoCard(
                            coverUrl = item.picUrl,
                            title = item.copywriter.ifBlank { item.name },
                            modifier = Modifier.width(240.dp),
                            onClick = {
                                cn.mmusic.app.ui.mv.MvSeed.set(
                                    privateContent.map { it ->
                                        cn.mmusic.app.data.model.MvItem(
                                            id = it.id,
                                            name = it.copywriter.ifBlank { it.name },
                                            cover = it.picUrl,
                                        )
                                    },
                                )
                                onOpenPrivateVideo(item.id, item.name, item.picUrl)
                            },
                        )
                    }
                }
            }
        }
        item { RecommendMvCard(onPlay = onOpenMvHub) }
        if (playlists.isNotEmpty()) {
            item { SectionTitle("甄选歌单", "更多", onOpenDiscoverMore) }
            item {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(playlists) { item ->
                        CoverCard(
                            coverUrl = item.picUrl,
                            title = item.name,
                            modifier = Modifier.width(132.dp),
                            playCount = item.playCount,
                            showPlayBadge = true,
                            onClick = { onOpenPlaylist(item.id) },
                        )
                    }
                }
            }
        }

        HomeShelfSection(
            "DIFM 电台", difm,
            onMore = { onOpenExtras("difm", "DIFM 电台") },
            onItem = { playProgram(it) },
        )
        HomeShelfSection(
            "播客", podcasts,
            onMore = { onOpenPodcastCategory(0, "播客") },
            onItem = { onOpenPodcastCategory(it.id, it.title) },
        )
        HomeShelfSection(
            "数字专辑 · 语种风格馆", digitalAlbums,
            onMore = { onOpenExtras("digital", "数字专辑") },
            onItem = { onOpenDigitalAlbum(it.id, it.title) },
        )
        HomeShelfSection(
            "视频分类", videoCats,
            onMore = { onOpenExtras("video", "视频分类") },
            onItem = { onOpenVideoGroup(it.id, it.title) },
        )
        HomeShelfSection(
            "相关推荐", programs,
            onMore = onOpenRecommend,
            onItem = { playProgram(it) },
        )
        HomeShelfSection(
            "全部 MV", mvShort,
            onMore = onOpenMvAll,
            onItem = { onOpenMv(it.id, it.title, it.cover, it.subtitle) },
        )

        item { FmBanner { scope.launch { startFm() } } }

        if (newSongs.isNotEmpty()) {
            item {
                Row(
                    Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 18.dp, bottom = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "新歌速递",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        "更多 >",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.clickable(onClick = onOpenNewSongs),
                    )
                }
            }
            item {
                Column(Modifier.padding(horizontal = 16.dp)) {
                    newSongs.chunked(3).forEach { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(bottom = 14.dp)) {
                            row.forEach { song ->
                                CoverCard(
                                    coverUrl = song.picUrl,
                                    title = song.name,
                                    subtitle = song.song?.artistsText,
                                    modifier = Modifier.weight(1f),
                                    onClick = {
                                        val track = song.song
                                        if (track != null) Playback.playQueue(listOf(track), 0)
                                    },
                                )
                            }
                            repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
            }
        }
                }
            }
        }
    }
}

/** 雷达/趋势歌单：单行横向滚动，不显示“更多”。 */
private fun LazyListScope.HomeShelfNoMore(
    title: String,
    items: List<ShelfItem>,
    onOpenPlaylist: (Long) -> Unit,
) {
    if (items.isEmpty()) return
    item { SectionTitle(title) }
    item {
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(items) { item ->
                CoverCard(
                    coverUrl = item.cover,
                    title = item.title,
                    modifier = Modifier.width(132.dp),
                    onClick = { onOpenPlaylist(item.id) },
                )
            }
        }
    }
}

/** 首页扩展栏目：单行横向滚动，最多 9 个；有图用图，没图用文字卡。 */
private fun LazyListScope.HomeShelfSection(
    title: String,
    items: List<ShelfItem>,
    onMore: () -> Unit,
    onItem: (ShelfItem) -> Unit,
) {
    if (items.isEmpty()) return
    item { SectionTitle(title, "更多", onMore) }
    item {
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(items.take(9)) { item ->
                ShelfCard(item) { onItem(item) }
            }
        }
    }
}

@Composable
private fun ShelfCard(item: ShelfItem, onClick: () -> Unit) {
    if (!item.cover.isNullOrBlank()) {
        CoverCard(
            coverUrl = item.cover,
            title = item.title,
            subtitle = item.subtitle.ifBlank { null },
            modifier = Modifier.width(132.dp),
            onClick = onClick,
        )
    } else {
        Box(
            Modifier.width(132.dp).height(64.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(MaterialTheme.colorScheme.onBackground.copy(alpha = 0.08f))
                .clickable(onClick = onClick)
                .padding(8.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                item.title,
                style = MaterialTheme.typography.bodySmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
        }
    }
}

@Composable
private fun HomeTopBar(
    onOpenSearch: () -> Unit,
    onOpenToplist: () -> Unit,
    onOpenPlaylistCategory: () -> Unit,
    onOpenArtists: () -> Unit,
    onOpenGenres: () -> Unit,
) {
    // R-486：与听书/我的模块一致的“标题 + 右侧图标”头部；不再显示问候语
    Row(
        Modifier.fillMaxWidth().padding(start = 18.dp, end = 2.dp, top = 10.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            "音乐",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.weight(1f),
        )
        IconButton(onClick = onOpenToplist, modifier = Modifier.size(40.dp)) {
            Icon(Icons.Default.EmojiEvents, contentDescription = "排行榜")
        }
        IconButton(onClick = onOpenPlaylistCategory, modifier = Modifier.size(40.dp)) {
            Icon(Icons.Default.QueueMusic, contentDescription = "歌单")
        }
        IconButton(onClick = onOpenArtists, modifier = Modifier.size(40.dp)) {
            Icon(Icons.Default.Mic, contentDescription = "歌星")
        }
        IconButton(onClick = onOpenGenres, modifier = Modifier.size(40.dp)) {
            Icon(Icons.Default.MusicNote, contentDescription = "曲风")
        }
        IconButton(onClick = onOpenSearch, modifier = Modifier.size(40.dp)) {
            Icon(Icons.Default.Search, contentDescription = "搜索")
        }
    }
}

@Composable
private fun BannerPager(banners: List<BannerItem>, onClick: (BannerItem) -> Unit) {
    val pagerState = rememberPagerState(pageCount = { banners.size })
    LaunchedEffect(banners.size) {
        if (banners.size <= 1) return@LaunchedEffect
        while (true) {
            delay(4000)
            val next = (pagerState.currentPage + 1) % banners.size
            pagerState.animateScrollToPage(next)
        }
    }
    Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        HorizontalPager(state = pagerState, modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f)) { page ->
            val item = banners[page]
            Box(
                Modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(12.dp))
                    .clickable { onClick(item) },
            ) {
                AppCover(
                    url = item.imageUrl?.imageSized(900),
                    contentDescription = item.typeTitle,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
                item.typeTitle?.let {
                    Text(
                        text = it,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(8.dp)
                            .background(Color(0x99000000), RoundedCornerShape(8.dp))
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
            }
        }
        Row(
            Modifier.align(Alignment.BottomStart).padding(10.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            repeat(banners.size) { index ->
                Box(
                    Modifier
                        .size(if (index == pagerState.currentPage) 6.dp else 4.dp)
                        .clip(CircleShape)
                        .background(if (index == pagerState.currentPage) Color.White else Color(0x66FFFFFF)),
                )
            }
        }
    }
}

@Composable
private fun FreeListenCard(rights: RightsData?, onOpen: () -> Unit) {
    val remainHours = ((rights?.rightsRemainingTime ?: 0L) / 3_600_000L)
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(Brush.horizontalGradient(listOf(MaterialTheme.colorScheme.onBackground.copy(alpha = 0.12f), MaterialTheme.colorScheme.onBackground.copy(alpha = 0.06f))))
            .clickable(onClick = onOpen)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(36.dp).clip(CircleShape).background(MaterialTheme.colorScheme.onBackground.copy(alpha = 0.12f)),
            contentAlignment = Alignment.Center,
        ) { Text("免", color = MaterialTheme.colorScheme.onBackground, fontWeight = FontWeight.Bold) }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = if (rights != null && rights.rightsRemainingTime > 0) "免费听 VIP · 剩余 ${remainHours} 小时" else "免费听 VIP 歌曲",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onBackground,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = rights?.vipInfoContent ?: "看广告领取免费听权益",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.7f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Icon(Icons.Default.PlayArrow, contentDescription = null, tint = MaterialTheme.colorScheme.onBackground)
    }
}

@Composable
private fun QuickEntryGrid(
    onOpenArtists: () -> Unit,
    onOpenGenres: () -> Unit,
    onOpenHighQuality: () -> Unit,
    onOpenToplist: () -> Unit,
    onOpenPlaylistCategory: () -> Unit,
    onOpenLocal: () -> Unit,
    onOpenRadio: () -> Unit,
    onStartFm: () -> Unit,
) {
    Column(Modifier.padding(horizontal = 16.dp)) {
        QuickEntries.chunked(4).forEach { row ->
            Row(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                row.forEach { entry ->
                    val label = entry.label
                    Column(
                        Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable {
                                when (label) {
                                    "歌星" -> onOpenArtists()
                                    "曲风" -> onOpenGenres()
                                    "精品" -> onOpenHighQuality()
                                    "电台" -> onOpenRadio()
                                    "排行榜" -> onOpenToplist()
                                    "歌单" -> onOpenPlaylistCategory()
                                    "本地" -> onOpenLocal()
                                    "私人FM" -> onStartFm()
                                }
                            }
                            .padding(vertical = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Icon(
                            entry.icon,
                            contentDescription = label,
                            modifier = Modifier.size(22.dp),
                            tint = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.75f),
                        )
                        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.75f))
                    }
                }
            }
        }
    }
}

@Composable
private fun RecommendMvCard(onPlay: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(
                Brush.horizontalGradient(
                    if (cn.mmusic.app.ui.theme.isDarkTheme()) {
                        listOf(Color(0xFF3A2430), Color(0xFF1B1520))
                    } else {
                        listOf(Color(0xFFF6E9EF), Color(0xFFEFE8F5))
                    },
                ),
            )
            .clickable(onClick = onPlay)
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(52.dp).clip(RoundedCornerShape(10.dp))
                .background(MaterialTheme.colorScheme.onBackground.copy(alpha = 0.12f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Default.Movie,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.size(26.dp),
            )
        }
        Box(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                "推荐MV",
                color = MaterialTheme.colorScheme.onBackground,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
            )
            Text(
                "精选 MV · 每天更新，点右侧播放就能看",
                color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.7f),
                style = MaterialTheme.typography.labelSmall,
            )
        }
        Icon(
            Icons.Default.PlayCircle,
            contentDescription = "播放MV",
            tint = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.size(34.dp).clickable(onClick = onPlay),
        )
    }
}

@Composable
private fun DailyRecommendCard(
    songs: List<cn.mmusic.app.data.model.Track>,
    onPlay: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(Brush.horizontalGradient(listOf(MaterialTheme.colorScheme.onBackground.copy(alpha = 0.12f), MaterialTheme.colorScheme.onBackground.copy(alpha = 0.06f))))
            .clickable(onClick = onPlay)
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(52.dp).clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.onBackground.copy(alpha = 0.12f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Default.PlayArrow, contentDescription = null, tint = MaterialTheme.colorScheme.onBackground, modifier = Modifier.size(30.dp))
        }
        Box(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                "每日推荐",
                color = MaterialTheme.colorScheme.onBackground,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
            )
            Text(
                "${songs.size} 首 · 根据你的口味更新",
                color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.7f),
                style = MaterialTheme.typography.labelSmall,
            )
        }
        Icon(Icons.Default.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onBackground)
    }
}

@Composable
private fun FmBanner(onStartFm: () -> Unit) {
    Box(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .height(92.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(
                Brush.horizontalGradient(
                    if (cn.mmusic.app.ui.theme.isDarkTheme()) listOf(Color(0xFF2B3A67), Color(0xFF151B2E))
                    else listOf(Color(0xFFE9EEF7), Color(0xFFDCE4F2)),
                ),
            )
            .clickable(onClick = onStartFm),
    ) {
        Row(
            Modifier.fillMaxSize().padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text("私人 FM", color = MaterialTheme.colorScheme.onBackground, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(
                    "根据你的口味无限播放",
                    color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.7f),
                    style = MaterialTheme.typography.labelSmall,
                )
            }
            Box(
                Modifier.size(48.dp).clip(CircleShape).background(MaterialTheme.colorScheme.onBackground.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Default.PlayArrow, null, tint = MaterialTheme.colorScheme.onBackground) }
        }
    }
}
