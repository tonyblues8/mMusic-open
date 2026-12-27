package cn.mmusic.app.ui.history

import cn.mmusic.app.data.model.isNetease
import android.net.Uri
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
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import cn.mmusic.app.ui.components.EmptyBox
import cn.mmusic.app.ui.components.AppTopBar
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import cn.mmusic.app.data.PlayHistory
import cn.mmusic.app.data.model.imageSized
import cn.mmusic.app.player.Playback

/** 最近播放：来自本地历史 */
@Composable
fun HistoryScreen(onBack: () -> Unit, onOpenPlayer: () -> Unit = {}) {
    var tracks by remember { mutableStateOf(PlayHistory.load()) }
    val playerState by Playback.state.collectAsState()

    Column(Modifier.fillMaxSize()) {
        AppTopBar(title = "最近播放", onBack = onBack) {
            if (tracks.isNotEmpty()) {
                TextButton(onClick = {
                    PlayHistory.clear()
                    tracks = emptyList()
                }) { Text("清空") }
            }
        }

        if (tracks.isEmpty()) {
            EmptyBox("还没有播放记录")
            return@Column
        }

        LazyColumn(contentPadding = PaddingValues(bottom = 24.dp), modifier = Modifier.fillMaxSize()) {
            itemsIndexed(tracks) { index, track ->
                cn.mmusic.app.ui.components.SongRow(
                    index = index,
                    title = track.name,
                    subtitle = track.artistsText,
                    coverUrl = track.al?.picUrl,
                    duration = track.durationText,
                    isCurrent = if (track.localUri != null) {
                        playerState.track?.localUri == track.localUri
                    } else {
                        playerState.track?.takeIf { it.isNetease }?.id == track.id
                    },
                    onClick = {
                        if (track.localUri != null) {
                            val uri = runCatching { Uri.parse(track.localUri) }.getOrNull()
                            if (uri != null) {
                                Playback.playLocalQueue(
                                    listOf(
                                        Playback.LocalItem(
                                            uri = uri,
                                            title = track.name,
                                            artist = track.artistsText,
                                            songId = track.id.coerceAtLeast(0),
                                            isVideo = track.localVideo,
                                            coverUrl = track.al?.picUrl,
                                            source = track.source,
                                            videoId = track.localVideoId,
                                            durationMs = track.dt,
                                        ),
                                    ),
                                    0,
                                )
                                if (track.localVideo) onOpenPlayer()
                            }
                        } else {
                            Playback.playQueue(tracks, index)
                        }
                    },
                    onPlayNext = if (track.localUri == null) ({ Playback.insertNext(track) }) else null,
                )
            }
        }
    }
}
