package cn.mmusic.app.ui.home

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import cn.mmusic.app.data.api.AlbumRepository
import cn.mmusic.app.data.api.CookieStore
import cn.mmusic.app.data.api.HomeExtrasRepository
import cn.mmusic.app.data.api.NeteaseClient
import cn.mmusic.app.data.model.AlbumDetail
import cn.mmusic.app.data.model.Track
import cn.mmusic.app.data.model.imageSized
import cn.mmusic.app.player.Playback
import cn.mmusic.app.ui.components.AppCover
import cn.mmusic.app.ui.components.AppTopBar
import cn.mmusic.app.ui.components.LoadingBox
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** 数字专辑详情：信息/简介/曲目，按 music.163.com 专辑页结构展示。 */
@Composable
fun DigitalAlbumScreen(albumId: Long, title: String, onBack: () -> Unit) {
    val context = LocalContext.current
    val albumRepo = remember { AlbumRepository(NeteaseClient(CookieStore(context))) }
    val extrasRepo = remember { HomeExtrasRepository(NeteaseClient(CookieStore(context))) }
    var detail by remember { mutableStateOf<AlbumDetail?>(null) }
    var songs by remember { mutableStateOf<List<Track>>(emptyList()) }
    var price by remember { mutableStateOf(0L) }
    var sales by remember { mutableStateOf(0L) }
    var loading by remember { mutableStateOf(true) }

    LaunchedEffect(albumId) {
        val (d, s) = albumRepo.album(albumId)
        detail = d
        songs = s
        runCatching { extrasRepo.digitalAlbum(albumId) }.getOrNull()?.let {
            price = it.price
            sales = it.saleNum
        }
        loading = false
    }

    Column(Modifier.fillMaxSize()) {
        AppTopBar(title = "数字专辑", onBack = onBack)
        if (loading) {
            LoadingBox()
            return@Column
        }
        LazyColumn(
            contentPadding = PaddingValues(bottom = 24.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            item {
                Row(Modifier.fillMaxWidth().padding(16.dp)) {
                    AppCover(
                        url = detail?.picUrl?.imageSized(500),
                        contentDescription = detail?.name ?: title,
                        modifier = Modifier.size(140.dp).clip(RoundedCornerShape(12.dp)),
                    )
                    Spacer(Modifier.width(16.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            detail?.name ?: title.ifBlank { "数字专辑" },
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            detail?.artist?.name ?: "",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 6.dp),
                        )
                        val date = detail?.publishTime?.takeIf { it > 0 }?.let {
                            SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Date(it))
                        }
                        Text(
                            buildString {
                                append(detail?.size ?: songs.size).append(" 首")
                                if (!date.isNullOrBlank()) append(" · ").append(date)
                                detail?.company?.takeIf { it.isNotBlank() }?.let { append(" · ").append(it) }
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                        Text(
                            if (price > 0) "数字专辑 · ¥$price · 已售 $sales" else "数字专辑",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                    }
                }
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    androidx.compose.material3.Button(
                        onClick = { if (songs.isNotEmpty()) Playback.playQueue(songs, 0, explicitContinuous = true) },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(22.dp),
                    ) { Text("播放全部") }
                }
                if (!detail?.description.isNullOrBlank()) {
                    Text(
                        "专辑介绍",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 8.dp),
                    )
                    Text(
                        detail!!.description,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.8f),
                        modifier = Modifier.padding(horizontal = 16.dp),
                    )
                }
                Text(
                    "歌曲 ${songs.size} 首",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 6.dp),
                )
            }
            itemsIndexed(songs) { index, track ->
                Row(
                    Modifier.fillMaxWidth()
                        .clickable { Playback.playQueue(songs, index) }
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        (index + 1).toString(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.width(28.dp),
                    )
                    Column(Modifier.weight(1f)) {
                        Text(track.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            track.artistsText,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Text(
                        track.durationText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}
