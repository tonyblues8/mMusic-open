package cn.mmusic.app.ui.album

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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import cn.mmusic.app.ui.components.RefreshContainer
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.runtime.Composable
import cn.mmusic.app.ui.components.AppCover
import cn.mmusic.app.ui.components.AppTopBar
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import cn.mmusic.app.data.api.AlbumRepository
import cn.mmusic.app.data.api.CookieStore
import cn.mmusic.app.data.api.NeteaseClient
import cn.mmusic.app.data.model.AlbumDetail
import cn.mmusic.app.data.model.Track
import cn.mmusic.app.data.model.isNetease
import cn.mmusic.app.data.model.imageSized
import cn.mmusic.app.player.Playback
import cn.mmusic.app.ui.components.SongRow
import coil.compose.AsyncImage
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** 专辑页（R-171）：封面 + 信息 + 歌曲列表；从播放页进入时自动播放整张专辑 */
@Composable
fun AlbumScreen(
    albumId: Long,
    autoPlay: Boolean = false,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val repo = remember { AlbumRepository(NeteaseClient(CookieStore(context))) }
    var detail by remember { mutableStateOf<AlbumDetail?>(null) }
    var songs by remember { mutableStateOf<List<Track>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var autoPlayed by remember { mutableStateOf(false) }
    var refreshing by remember { mutableStateOf(false) }
    var subscribed by remember { mutableStateOf(false) }
    var subscribeBusy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val nowPlaying by Playback.state.collectAsState()

    suspend fun load() {
        val (d, s) = repo.album(albumId)
        detail = d
        songs = s
        subscribed = repo.isSubscribed(albumId)
    }

    LaunchedEffect(albumId) {
        loading = true
        load()
        loading = false
    }

    // 列表续播（R-185）
    val resumeKey = cn.mmusic.app.data.PlaylistResume.keyAlbum(albumId)
    fun resumeStartIndex(): Int {
        if (!cn.mmusic.app.data.config.AppConfig.defaults.continuousPlayback) return 0
        val e = cn.mmusic.app.data.resume.ResumeRepository.music(resumeKey) ?: return 0
        val idx = songs.indexOfFirst { it.id == e.trackId }
        return if (idx >= 0) idx else e.index.coerceIn(0, (songs.size - 1).coerceAtLeast(0))
    }
    LaunchedEffect(nowPlaying.track?.source, nowPlaying.track?.id, songs.size) {
        val t = nowPlaying.track?.takeIf { it.isNetease } ?: return@LaunchedEffect
        val idx = songs.indexOfFirst { it.id == t.id }
        if (idx >= 0) cn.mmusic.app.data.resume.ResumeRepository.saveMusic(resumeKey, t.id, idx, 0L)
    }

    // 从播放页点专辑进入时，直接开播这张专辑（有续播记录就从上次那一首开始）
    LaunchedEffect(songs, autoPlay) {
        if (autoPlay && !autoPlayed && songs.isNotEmpty()) {
            autoPlayed = true
            Playback.playQueue(songs, resumeStartIndex(), resumeKey = resumeKey, explicitContinuous = true)
        }
    }

    Column(Modifier.fillMaxSize()) {
        AppTopBar(title = "专辑", onBack = onBack)
        if (loading) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(strokeWidth = 3.dp)
            }
            return@Column
        }
        RefreshContainer(
            isRefreshing = refreshing,
            onRefresh = { scope.launch { refreshing = true; load(); refreshing = false } },
            modifier = Modifier.fillMaxSize(),
        ) {
        LazyColumn(
            contentPadding = PaddingValues(bottom = 24.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            item {
                cn.mmusic.app.ui.components.DetailHeader(
                    coverUrl = detail?.picUrl,
                    title = detail?.name ?: "未知专辑",
                    subtitle = detail?.artist?.name ?: "未知歌手",
                    meta = buildString {
                        detail?.let { append("${it.size} 首") }
                        val date = detail?.publishTime?.takeIf { it > 0 }?.let {
                            SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Date(it))
                        }
                        if (!date.isNullOrBlank()) append(" · ").append(date)
                    },
                    onPrimary = { if (songs.isNotEmpty()) Playback.playQueue(songs, resumeStartIndex(), resumeKey = resumeKey, explicitContinuous = true) },
                    secondaryText = when {
                        subscribeBusy -> "处理中…"
                        subscribed -> "已收藏"
                        else -> "收藏"
                    },
                    onSecondary = {
                        if (!subscribeBusy) {
                            if (!cn.mmusic.app.data.api.CookieStore(context).isLoggedIn) {
                                android.widget.Toast.makeText(
                                    context,
                                    "请先登录后再收藏专辑",
                                    android.widget.Toast.LENGTH_SHORT,
                                ).show()
                            } else {
                                subscribeBusy = true
                                scope.launch {
                                    val target = !subscribed
                                    val ok = repo.subscribe(albumId, target)
                                    subscribeBusy = false
                                    if (ok) {
                                        subscribed = target
                                        android.widget.Toast.makeText(
                                            context,
                                            if (target) "已收藏专辑" else "已取消收藏",
                                            android.widget.Toast.LENGTH_SHORT,
                                        ).show()
                                    } else {
                                        android.widget.Toast.makeText(
                                            context,
                                            "收藏失败：可能网络异常，或该专辑不支持收藏",
                                            android.widget.Toast.LENGTH_SHORT,
                                        ).show()
                                    }
                                }
                            }
                        }
                    },
                )
            }
            itemsIndexed(songs) { index, track ->
                SongRow(
                    index = index,
                    title = track.name,
                    subtitle = track.artistsText,
                    coverUrl = track.al?.picUrl,
                    duration = track.durationText,
                    isCurrent = nowPlaying.track?.takeIf { it.isNetease }?.id == track.id,
                    onClick = { Playback.playQueue(songs, index, resumeKey = resumeKey) },
                    onPlayNext = { Playback.insertNext(track) },
                    onDownload = {
                        cn.mmusic.app.player.Downloads.enqueue(context, track, cn.mmusic.app.data.Settings.quality)
                    },
                )
            }
        }
        }
    }
}
