package cn.mmusic.app.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import cn.mmusic.app.data.model.imageSized
import cn.mmusic.app.data.model.isDirect
import cn.mmusic.app.data.model.isRadio
import cn.mmusic.app.data.model.isXimalaya
import cn.mmusic.app.data.radio.RadioFavoritesStore
import cn.mmusic.app.data.ximalaya.listen.ListenFavoritesStore
import cn.mmusic.app.data.ximalaya.listen.toListenFavoriteAlbum
import cn.mmusic.app.player.Playback
import cn.mmusic.app.ui.theme.LocalElderMode
import cn.mmusic.app.ui.components.SkinIcon
import kotlinx.coroutines.launch

/** 底部常驻小播放条：任何列表页都能看到当前歌并直接操作 */
@Composable
fun MiniPlayer(onOpen: () -> Unit) {
    val state by Playback.state.collectAsState()
    val position by Playback.positionMs.collectAsState()
    val track = state.track ?: return
    val isListen = track.isXimalaya
    val isRadio = track.isRadio
    val isDirect = track.isDirect
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val elder = LocalElderMode.current
    val context = LocalContext.current
    val likedIds by cn.mmusic.app.data.api.LikedStore.ids.collectAsState()
    val listenFavorites by ListenFavoritesStore.albums.collectAsState()
    val radioFavorites by RadioFavoritesStore.stations.collectAsState()
    val listenAlbum = track.takeIf { isListen }?.toListenFavoriteAlbum()
    val listenLiked = listenAlbum != null && listenFavorites.any { it.id == listenAlbum.id }
    val radioStation = track.radioStation
    val radioLiked = isRadio && radioStation != null &&
        radioFavorites.any { it.stationUuid == radioStation.stationUuid }
    LaunchedEffect(isListen, isRadio) {
        if (isListen) ListenFavoritesStore.init(context)
        if (isRadio) RadioFavoritesStore.init(context)
    }

    Column(
        Modifier
            .fillMaxWidth()
            .background(
                MaterialTheme.colorScheme.surface,
            )
            .clickable(onClick = onOpen),
    ) {
        val duration = state.durationMs.coerceAtLeast(1)
        if (!isRadio) {
            LinearProgressIndicator(
                progress = { (position.toFloat() / duration).coerceIn(0f, 1f) },
                color = MaterialTheme.colorScheme.onBackground,
                trackColor = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.15f),
                modifier = Modifier.fillMaxWidth().height(2.dp),
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = if (elder) 10.dp else 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            cn.mmusic.app.ui.components.AppCover(
                url = track.al?.picUrl?.imageSized(120),
                modifier = Modifier.size(if (elder) 48.dp else 40.dp).clip(RoundedCornerShape(8.dp)),
            )
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = track.name,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = track.artistsText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.65f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            // R-479：听书复用音乐 MiniPlayer，并同样提供收藏(专辑)/下载，不再按来源隐藏。
            Row(
                horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(0.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // 红心/收藏状态订阅全局 StateFlow，点击后立即重组（R-189/R-479）
                val liked = when {
                    isListen -> listenLiked
                    isRadio -> radioLiked
                    else -> track.id in likedIds
                }
                // R-228：底部条图标自适应——下载仅在可下载的在线歌曲出现；图标盒 40dp，文字区 weight 自动让位
                val canDownload = !isRadio && !isDirect && track.id > 0 && !state.isVideo
                if (!isDirect) IconButton(
                    onClick = {
                        if (isRadio) {
                            val station = radioStation
                            if (station != null) {
                                val added = RadioFavoritesStore.toggle(context, station)
                                android.widget.Toast.makeText(
                                    context,
                                    if (added) "已收藏电台" else "已取消收藏电台",
                                    android.widget.Toast.LENGTH_SHORT,
                                ).show()
                            }
                        } else if (isListen) {
                            val album = listenAlbum
                            if (album == null) {
                                android.widget.Toast.makeText(context, "这张专辑暂时无法收藏", android.widget.Toast.LENGTH_SHORT).show()
                            } else {
                                val added = ListenFavoritesStore.toggle(context, album)
                                android.widget.Toast.makeText(
                                    context,
                                    if (added) "已收藏专辑" else "已取消收藏",
                                    android.widget.Toast.LENGTH_SHORT,
                                ).show()
                            }
                        } else if (!cn.mmusic.app.data.api.CookieStore(context).isLoggedIn) {
                            android.widget.Toast.makeText(
                                context,
                                "请先登录后再收藏歌曲",
                                android.widget.Toast.LENGTH_SHORT,
                            ).show()
                        } else {
                            scope.launch {
                                cn.mmusic.app.data.api.LikedStore.toggle(track.id).onFailure {
                                    android.widget.Toast.makeText(
                                        context,
                                        "操作失败：${it.message ?: "网络异常"}",
                                        android.widget.Toast.LENGTH_SHORT,
                                    ).show()
                                }
                            }
                        }
                    },
                    modifier = Modifier.size(if (elder) 48.dp else 40.dp),
                ) {
                    SkinIcon(
                        slot = "mini-favorite",
                        fallback = if (liked) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                        contentDescription = when {
                            isRadio && liked -> "取消收藏电台"
                            isRadio -> "收藏电台"
                            isListen && liked -> "取消收藏专辑"
                            isListen -> "收藏专辑"
                            liked -> "取消喜欢"
                            else -> "喜欢"
                        },
                        modifier = Modifier.size(if (elder) 26.dp else 22.dp),
                        tint = if (liked) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onBackground,
                    )
                }
                if (canDownload) {
                    IconButton(
                        onClick = {
                            cn.mmusic.app.player.Downloads.enqueue(context, track, cn.mmusic.app.data.Settings.quality)
                            android.widget.Toast.makeText(context, "已加入下载", android.widget.Toast.LENGTH_SHORT).show()
                        },
                        modifier = Modifier.size(if (elder) 48.dp else 40.dp),
                    ) {
                        SkinIcon(
                            slot = "mini-download",
                            fallback = Icons.Default.Download,
                            contentDescription = "下载",
                            modifier = Modifier.size(if (elder) 26.dp else 22.dp),
                            tint = MaterialTheme.colorScheme.onBackground,
                        )
                    }
                }
                IconButton(
                    onClick = { Playback.togglePlayPause() },
                    modifier = Modifier.size(if (elder) 48.dp else 40.dp),
                ) {
                    SkinIcon(
                        slot = if (state.isPlaying) "mini-pause" else "mini-play",
                        fallback = if (state.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                        contentDescription = if (state.isPlaying) "暂停" else "播放",
                        tint = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier.size(if (elder) 26.dp else 22.dp),
                    )
                }
                if (!isRadio) {
                    IconButton(
                        onClick = { Playback.next() },
                        modifier = Modifier.size(if (elder) 48.dp else 40.dp),
                    ) {
                        SkinIcon(
                            slot = "player-next",
                            fallback = Icons.Default.SkipNext,
                            contentDescription = if (isListen) "下一章" else "下一首",
                            tint = MaterialTheme.colorScheme.onBackground,
                            modifier = Modifier.size(if (elder) 26.dp else 22.dp),
                        )
                    }
                }
            }
        }
    }
}
