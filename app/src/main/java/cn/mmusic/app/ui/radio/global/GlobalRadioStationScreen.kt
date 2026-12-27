package cn.mmusic.app.ui.radio.global

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import cn.mmusic.app.data.model.isRadio
import cn.mmusic.app.data.radio.RadioBrowserClient
import cn.mmusic.app.data.radio.RadioFavoritesStore
import cn.mmusic.app.data.radio.RadioStation
import cn.mmusic.app.player.Playback
import cn.mmusic.app.ui.components.AppTopBar
import cn.mmusic.app.ui.components.DetailHeader
import kotlinx.coroutines.launch

/** 电台详情（R-514）：详情头/封面/操作按钮复用公共 DetailHeader，播放走共享 Playback。 */
@Composable
fun GlobalRadioStationScreen(
    station: RadioStation,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val playback by Playback.state.collectAsState()
    val favorites by RadioFavoritesStore.stations.collectAsState()
    val isCurrent = playback.track?.isRadio == true &&
        playback.track?.radioStation?.stationUuid == station.stationUuid
    val playing = isCurrent && playback.isPlaying
    val favorite = favorites.any { it.stationUuid == station.stationUuid }

    LaunchedEffect(station.stationUuid) { RadioFavoritesStore.init(context) }

    Column(Modifier.fillMaxSize()) {
        AppTopBar(title = "电台详情", onBack = onBack)
        DetailHeader(
            coverUrl = station.favicon.takeIf { it.isNotBlank() },
            title = station.name.ifBlank { "未知电台" },
            subtitle = station.displayCountry,
            meta = station.displayMeta,
            description = station.tagList.take(8).joinToString(" · "),
            primaryText = when {
                playing -> "暂停"
                isCurrent -> "继续播放"
                else -> "播放"
            },
            onPrimary = {
                if (station.streamUrl.isBlank()) {
                    android.widget.Toast.makeText(context, "这个电台暂时没有可用地址", android.widget.Toast.LENGTH_SHORT).show()
                } else if (isCurrent) {
                    Playback.togglePlayPause()
                } else {
                    Playback.playRadioStation(station)
                    scope.launch { RadioBrowserClient.recordClick(station.stationUuid) }
                }
            },
            secondaryText = if (favorite) "已收藏" else "收藏",
            onSecondary = {
                val added = RadioFavoritesStore.toggle(context, station)
                android.widget.Toast.makeText(
                    context,
                    if (added) "已收藏电台" else "已取消收藏电台",
                    android.widget.Toast.LENGTH_SHORT,
                ).show()
            },
            footerContent = {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    OutlinedButton(
                        onClick = { shareRadioStation(context, station) },
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(Icons.Default.Share, contentDescription = null)
                        Text(" 分享")
                    }
                    if (station.homepage.isNotBlank()) {
                        OutlinedButton(
                            onClick = {
                                val opened = runCatching {
                                    context.startActivity(
                                        android.content.Intent(
                                            android.content.Intent.ACTION_VIEW,
                                            android.net.Uri.parse(station.homepage),
                                        ),
                                    )
                                }.isSuccess
                                if (!opened) {
                                    android.widget.Toast.makeText(context, "无法打开官网", android.widget.Toast.LENGTH_SHORT).show()
                                }
                            },
                            modifier = Modifier.weight(1f),
                        ) { Text("访问官网") }
                    }
                }
            },
        )
        Text(
            if (playing) "正在播放 · 同一公共播放器/通知栏可继续控制"
            else if (isCurrent) "已暂停 · 点击播放继续"
            else "点击播放后，锁屏/通知栏/底部小播放条会显示这个电台",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.65f),
            modifier = Modifier.padding(horizontal = 16.dp),
        )
    }
}
