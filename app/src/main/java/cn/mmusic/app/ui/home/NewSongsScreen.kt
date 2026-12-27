package cn.mmusic.app.ui.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import cn.mmusic.app.data.Settings
import cn.mmusic.app.data.api.CookieStore
import cn.mmusic.app.data.api.NeteaseClient
import cn.mmusic.app.data.api.RecommendRepository
import cn.mmusic.app.data.model.Track
import cn.mmusic.app.data.model.isNetease
import cn.mmusic.app.player.Downloads
import cn.mmusic.app.player.Playback
import cn.mmusic.app.ui.components.AppTopBar
import cn.mmusic.app.ui.components.HideOnScrollFilterBar
import cn.mmusic.app.ui.components.PagedListContainer
import cn.mmusic.app.ui.components.PagedListState
import cn.mmusic.app.ui.components.rememberFilterBarScrollState
import cn.mmusic.app.ui.components.SongRow

private val REGIONS = listOf("全部" to 0, "华语" to 7, "欧美" to 96, "日本" to 8, "韩国" to 16)

/**
 * 新歌速递完整列表（R-218）：头部地区 tab（/top/song?type=），切地区重拉。
 */
@Composable
fun NewSongsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val filterBar = rememberFilterBarScrollState()
    val repo = remember { RecommendRepository(NeteaseClient(CookieStore(context))) }
    val listState = rememberLazyListState()
    val playerState by Playback.state.collectAsState()

    var region by remember { mutableIntStateOf(0) }
    val paged = remember {
        PagedListState<Track>(100) { offset, _ ->
            if (offset > 0) emptyList<Track>() to false
            else repo.topSongs(REGIONS[region].second, limit = 100) to false
        }
    }

    LaunchedEffect(region) { paged.initialLoad() }

    Column(Modifier.fillMaxSize()) {
        AppTopBar(title = "新歌速递 ${paged.items.size}", onBack = onBack)
        HideOnScrollFilterBar(filterBar) {
            LazyRow(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(REGIONS.size) { i ->
                    FilterChip(
                        selected = region == i,
                        onClick = { region = i },
                        label = { Text(REGIONS[i].first) },
                    )
                }
            }
        }
        PagedListContainer(
            state = paged,
            listState = listState,
            modifier = Modifier.nestedScroll(filterBar.nestedScrollConnection),
            contentPadding = PaddingValues(bottom = 24.dp),
            emptyText = "暂无新歌",
        ) {
            items(paged.items.size) { index ->
                val track = paged.items[index]
                SongRow(
                    index = index,
                    title = track.name,
                    subtitle = track.artistsText,
                    coverUrl = track.al?.picUrl,
                    duration = track.durationText,
                    isCurrent = playerState.track?.takeIf { it.isNetease }?.id == track.id,
                    onClick = { Playback.playQueue(paged.items, index) },
                    onPlayNext = { Playback.insertNext(track) },
                    onDownload = { Downloads.enqueue(context, track, Settings.quality) },
                )
            }
        }
    }
}
