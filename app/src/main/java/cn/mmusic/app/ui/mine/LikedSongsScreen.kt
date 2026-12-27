package cn.mmusic.app.ui.mine

import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import cn.mmusic.app.ui.components.RefreshContainer
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import cn.mmusic.app.ui.components.EmptyBox
import cn.mmusic.app.ui.components.AppTopBar
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import kotlinx.coroutines.launch
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import cn.mmusic.app.data.api.LikedStore
import cn.mmusic.app.data.model.Track
import cn.mmusic.app.data.model.isNetease
import cn.mmusic.app.data.model.imageSized
import cn.mmusic.app.player.Playback
import cn.mmusic.app.ui.components.PlayingBars

@Composable
fun LikedSongsScreen(onBack: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    var refreshing by remember { mutableStateOf(false) }
    var songs by remember { mutableStateOf<List<Track>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    val playerState by Playback.state.collectAsState()

    suspend fun load() {
        songs = LikedStore.songs()
        loading = false
    }

    LaunchedEffect(Unit) { load() }

    Column(Modifier.fillMaxSize()) {
        AppTopBar(title = "我喜欢的音乐 ${songs.size}", onBack = onBack) {
            if (songs.isNotEmpty()) {
                TextButton(onClick = { Playback.playQueue(songs, 0, explicitContinuous = true) }) {
                    Text(
                        "播放全部",
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                }
            }
        }
        when {
            loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(strokeWidth = 3.dp)
            }
            songs.isEmpty() -> EmptyBox("还没有喜欢的歌")
            else -> RefreshContainer(
                isRefreshing = refreshing,
                onRefresh = { scope.launch { refreshing = true; load(); refreshing = false } },
                modifier = Modifier.fillMaxSize(),
            ) {
            LazyColumn(contentPadding = PaddingValues(bottom = 24.dp), modifier = Modifier.fillMaxSize()) {
                itemsIndexed(songs) { index, track ->
                    cn.mmusic.app.ui.components.SongRow(
                        index = index,
                        title = track.name,
                        subtitle = track.artistsText,
                        coverUrl = track.al?.picUrl,
                        duration = track.durationText,
                        isCurrent = playerState.track?.takeIf { it.isNetease }?.id == track.id,
                        onClick = { Playback.playQueue(songs, index) },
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
            }
            }
        }
    }
}
