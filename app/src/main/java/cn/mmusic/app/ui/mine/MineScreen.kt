package cn.mmusic.app.ui.mine

import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material3.Icon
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import cn.mmusic.app.ui.components.RefreshContainer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import cn.mmusic.app.ui.components.AppCover
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import cn.mmusic.app.data.api.CookieStore
import cn.mmusic.app.data.api.NeteaseClient
import cn.mmusic.app.data.api.Profile
import cn.mmusic.app.data.api.UserRepository
import cn.mmusic.app.data.api.CollectionItem
import cn.mmusic.app.data.api.CollectionRepository
import cn.mmusic.app.data.model.imageSized
import cn.mmusic.app.ui.maccms.MmButton
import cn.mmusic.app.ui.maccms.accountPalette
import cn.mmusic.app.player.Playback
import cn.mmusic.app.ui.components.CoverCard
import cn.mmusic.app.data.ximalaya.listen.ListenFavoritesStore
import cn.mmusic.app.data.movie.MovieFavoriteStore
import cn.mmusic.app.ui.movie.MoviePosterCard

@Composable
fun MineScreen(
    profile: Profile?,
    onLogin: () -> Unit = {},
    onXimalayaLogin: () -> Unit = {},
    onOpenPlaylist: (Long) -> Unit,
    onOpenLocal: () -> Unit,
    onOpenDownloads: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpenLiked: () -> Unit,
    onLogout: () -> Unit,
    onOpenPlaybackConfig: () -> Unit = {},
    onOpenCollection: (String, String) -> Unit = { _, _ -> },
    onOpenAlbum: (Long) -> Unit = {},
    onOpenArtist: (Long) -> Unit = {},
    onOpenMv: (Long, String, String?, String?) -> Unit = { _, _, _, _ -> },
    onOpenRadio: (Long) -> Unit = {},
    onOpenListenLibrary: () -> Unit = {},
    onOpenListenAlbum: (Long) -> Unit = {},
    onOpenMovieFavorites: () -> Unit = {},
    onOpenMovie: (cn.mmusic.app.data.movie.MovieItem) -> Unit = {},
) {
    val context = LocalContext.current
    val cookies = remember { CookieStore(context) }
    val listenFavorites by ListenFavoritesStore.albums.collectAsState()
    val movieFavorites by MovieFavoriteStore.favorites.collectAsState()
    LaunchedEffect(Unit) {
        ListenFavoritesStore.init(context)
        MovieFavoriteStore.init(context)
    }
    val repo = remember { UserRepository(NeteaseClient(cookies), cookies) }
    var playlists by remember { mutableStateOf<List<cn.mmusic.app.data.model.CardItem>>(emptyList()) }
    var liked by remember { mutableStateOf<List<cn.mmusic.app.data.model.Track>>(emptyList()) }
    var likedAlbums by remember { mutableStateOf<List<CollectionItem>>(emptyList()) }
    var likedArtists by remember { mutableStateOf<List<CollectionItem>>(emptyList()) }
    var likedMvs by remember { mutableStateOf<List<CollectionItem>>(emptyList()) }
    var likedRadios by remember { mutableStateOf<List<CollectionItem>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var signedIn by remember { mutableStateOf(false) }
    var signingIn by remember { mutableStateOf(false) }
    val userRepo = remember { UserRepository(NeteaseClient(CookieStore(context)), CookieStore(context)) }

    val scope = rememberCoroutineScope()
    var refreshing by remember { mutableStateOf(false) }

    suspend fun load() {
        loading = true
        val uid = profile?.userId ?: 0
        if (uid > 0) {
            runCatching {
                val body = NeteaseClient(cookies).get(
                    "/user/playlist",
                    mapOf("uid" to uid.toString(), "limit" to "30"),
                )
                cn.mmusic.app.data.api.UserPlaylistParser.parse(body).distinctBy { it.id }
            }.onSuccess { playlists = it }
        }
        liked = runCatching { cn.mmusic.app.data.api.LikedStore.songs() }.getOrDefault(emptyList())
        if (uid > 0) {
            val collectionRepo = CollectionRepository(NeteaseClient(cookies))
            coroutineScope {
                val a = async { runCatching { collectionRepo.albums(6, 0).first }.getOrDefault(emptyList()) }
                val ar = async { runCatching { collectionRepo.artists(6, 0).first }.getOrDefault(emptyList()) }
                val m = async { runCatching { collectionRepo.mvs(6, 0).first }.getOrDefault(emptyList()) }
                val r = async { runCatching { collectionRepo.radios(6, 0).first }.getOrDefault(emptyList()) }
                likedAlbums = a.await(); likedArtists = ar.await(); likedMvs = m.await(); likedRadios = r.await()
            }
        }
        loading = false
    }

    LaunchedEffect(profile?.userId) { load() }

    // 登录后自动签到；本地按 uid + 日期记录，已签则直接显示「已签到」
    LaunchedEffect(profile?.userId) {
        val uid = profile?.userId ?: 0
        if (uid <= 0) return@LaunchedEffect
        cn.mmusic.app.data.SignInStore.init(context)
        signedIn = cn.mmusic.app.data.SignInStore.isSigned(uid)
        if (!signedIn) {
            signingIn = true
            if (userRepo.dailySignIn()) {
                signedIn = true
                cn.mmusic.app.data.SignInStore.mark(uid)
            }
            signingIn = false
        }
    }

    RefreshContainer(
        isRefreshing = refreshing,
        onRefresh = { refreshing = true; scope.launch { load(); refreshing = false } },
        modifier = Modifier.fillMaxSize(),
    ) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
        // R-276/R-282：mMusic 主账号 Hero；网易账号收为右上角图标
        item {
            cn.mmusic.app.ui.maccms.MaccmsAccountCard(
                profile = profile,
                onOpenHistory = onOpenHistory,
                onOpenLocal = onOpenLocal,
                onOpenDownloads = onOpenDownloads,
                onOpenLiked = onOpenLiked,
            )
        }
        item {
            Box(
                Modifier
                    .fillMaxWidth()
                    .background(accountPalette().panel)
                    .padding(20.dp),
            ) {
                Column {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        NeteaseAccountIcon(
                            profile = profile,
                            signedIn = signedIn,
                            signingIn = signingIn,
                            onLogin = onLogin,
                            onSignIn = {
                                if (!signedIn && !signingIn && profile != null) {
                                    signingIn = true
                                    scope.launch {
                                        if (userRepo.dailySignIn()) {
                                            signedIn = true
                                            cn.mmusic.app.data.SignInStore.mark(profile.userId)
                                        }
                                        signingIn = false
                                    }
                                }
                            },
                            onLogout = onLogout,
                        )
                        Spacer(Modifier.width(10.dp))
                        XimalayaAccountIcon(onLogin = onXimalayaLogin)
                    }
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                    ) {
                        MmButton("设置", onClick = onOpenPlaybackConfig)
                    }
                    Spacer(Modifier.height(10.dp))
                }
            }
        }
        item {
            Row(
                Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 18.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("我喜欢的音乐", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                Text(
                    "更多 >",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.clickable(onClick = onOpenLiked),
                )
            }
        }
        if (loading) {
            item { Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(strokeWidth = 3.dp) } }
        } else if (liked.isNotEmpty()) {
            items(liked.take(6).chunked(3)) { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
                    row.forEach { track ->
                        CoverCard(
                            coverUrl = track.al?.picUrl,
                            title = track.name,
                            subtitle = track.artistsText,
                            modifier = Modifier.weight(1f),
                            onClick = { Playback.playQueue(liked, liked.indexOf(track)) },
                        )
                    }
                    repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        } else {
            item {
                Text(
                    "还没有喜欢的歌（点播放页的红心）",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
        }

        item {
            Row(
                Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 18.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("我收藏的歌单", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                Text(
                    "更多 >",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.clickable { onOpenCollection("playlist", "我收藏的歌单") },
                )
            }
        }
        if (loading) {
            item { Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(strokeWidth = 3.dp) } }
        } else {
            items(playlists.take(6).chunked(3)) { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
                    row.forEach { item ->
                        CoverCard(
                            coverUrl = item.picUrl,
                            title = item.name,
                            modifier = Modifier.weight(1f),
                            onClick = { onOpenPlaylist(item.id) },
                        )
                    }
                    repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
        // 我喜欢的专辑 / 歌手 / MV / 电台（各 6 宫格 + 更多）
        item {
            SectionHeader("我喜欢的专辑") { onOpenCollection("album", "我喜欢的专辑") }
        }
        item { MiniCollectionGrid(likedAlbums) { onOpenAlbum(it.id) } }

        item {
            SectionHeader("我喜欢的歌手") { onOpenCollection("artist", "我喜欢的歌手") }
        }
        item { MiniCollectionGrid(likedArtists) { onOpenArtist(it.id) } }

        item {
            SectionHeader("我喜欢的 MV") { onOpenCollection("mv", "我喜欢的 MV") }
        }
        item { MiniCollectionGrid(likedMvs) { item -> onOpenMv(item.id, item.title, item.cover, item.artist) } }

        item {
            SectionHeader("我收藏的电台") { onOpenCollection("radio", "我收藏的电台") }
        }
        item { MiniCollectionGrid(likedRadios) { onOpenRadio(it.id) } }

        // R-485：听书收藏、影视收藏（本地数据）也按同样的 6 宫格 + “更多”呈现
        val listenItems = listenFavorites.map {
            CollectionItem(
                id = it.id,
                title = it.title,
                cover = it.cover,
                subtitle = it.anchorName,
                artist = it.anchorName,
            )
        }
        item { SectionHeader("我喜欢的评书") { onOpenListenLibrary() } }
        item { MiniCollectionGrid(listenItems) { onOpenListenAlbum(it.id) } }

        item { SectionHeader("我喜欢的影视") { onOpenMovieFavorites() } }
        item {
            // R-493：影视封面必须走影视模块的 MovieCover（带 Douban Referer/UA）；
            // 通用 AppCover 在 Douban 封面会 418，只能回退成 App logo。
            MiniMovieGrid(movieFavorites.take(6)) { item -> onOpenMovie(item) }
        }

    }
    }
}

@Composable
private fun SectionHeader(title: String, onMore: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 18.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
        Text(
            "更多 >",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.clickable(onClick = onMore),
        )
    }
}

/** 我喜欢的影视 6 宫格：复用影视共享封面/标签卡（R-493）。 */
@Composable
private fun MiniMovieGrid(items: List<cn.mmusic.app.data.movie.MovieItem>, onClick: (cn.mmusic.app.data.movie.MovieItem) -> Unit) {
    if (items.isEmpty()) {
        Text(
            "还没有内容",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        )
        return
    }
    Column(Modifier.padding(horizontal = 16.dp)) {
        items.chunked(3).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(vertical = 6.dp)) {
                row.forEach { item ->
                    MoviePosterCard(
                        item = item,
                        modifier = Modifier.weight(1f),
                        imageHeight = 140.dp,
                        onClick = { onClick(item) },
                    )
                }
                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

/** 我的页里的 6 宫格：3 列 × 2 行 */
@Composable
private fun MiniCollectionGrid(items: List<CollectionItem>, onClick: (CollectionItem) -> Unit) {
    if (items.isEmpty()) {
        Text(
            "还没有内容",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        )
        return
    }
    Column(Modifier.padding(horizontal = 16.dp)) {
        items.take(6).chunked(3).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(vertical = 6.dp)) {
                row.forEach { item ->
                    CoverCard(
                        coverUrl = item.cover,
                        title = item.title,
                        subtitle = item.subtitle.ifBlank { item.artist },
                        modifier = Modifier.weight(1f),
                        onClick = { onClick(item) },
                    )
                }
                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun MineEntry(label: String, modifier: Modifier = Modifier, onClick: () -> Unit = {}) {
    Box(
        modifier
            .clip(RoundedCornerShape(10.dp))
            .background(MaterialTheme.colorScheme.onBackground.copy(alpha = 0.12f))
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = MaterialTheme.colorScheme.onBackground, style = MaterialTheme.typography.labelMedium)
    }
}
