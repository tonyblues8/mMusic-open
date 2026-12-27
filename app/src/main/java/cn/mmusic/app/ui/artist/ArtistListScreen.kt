package cn.mmusic.app.ui.artist

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import cn.mmusic.app.ui.components.AppTopBar
import cn.mmusic.app.ui.components.LoadingBox
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import kotlinx.coroutines.launch
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import cn.mmusic.app.data.api.ArtistRepository
import cn.mmusic.app.data.api.CookieStore
import cn.mmusic.app.data.api.NeteaseClient
import cn.mmusic.app.data.model.ArtistSummary
import cn.mmusic.app.ui.components.CoverCard
import cn.mmusic.app.ui.components.HideOnScrollFilterBar
import cn.mmusic.app.ui.components.rememberFilterBarScrollState
import androidx.compose.ui.input.nestedscroll.nestedScroll

private val AREAS = listOf("全部" to -1, "华语" to 7, "欧美" to 96, "日本" to 8, "韩国" to 16, "其他" to 0)
private val INITIALS = listOf("") + ('A'..'Z').map { it.toString() }

@Composable
fun ArtistListScreen(onBack: () -> Unit, onOpenArtist: (Long) -> Unit) {
    val context = LocalContext.current
    val filterBar = rememberFilterBarScrollState()
    val repo = remember { ArtistRepository(NeteaseClient(CookieStore(context))) }
    val listState = rememberLazyListState()

    var area by remember { mutableIntStateOf(-1) }
    var initial by remember { mutableStateOf("") }
    val fetch: suspend (Int, Int) -> Pair<List<ArtistSummary>, Boolean> = remember(area, initial, repo) {
        { offset, limit ->
            repo.artists(area = area, initial = initial, limit = limit, offset = offset)
        }
    }
    val paged = remember(fetch) { cn.mmusic.app.ui.components.PagedListState(30, fetch) }

    LaunchedEffect(area, initial) { paged.initialLoad() }

    Column(Modifier.fillMaxSize()) {
        AppTopBar(title = "全部歌星", onBack = onBack)

        HideOnScrollFilterBar(filterBar) {
            Column(Modifier.fillMaxWidth()) {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(AREAS) { (label, value) ->
                        FilterChip(
                            selected = area == value,
                            onClick = { area = value },
                            label = { Text(label) },
                        )
                    }
                }
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    items(INITIALS) { letter ->
                        FilterChip(
                            selected = initial == letter,
                            onClick = { initial = letter },
                            label = { Text(if (letter.isEmpty()) "热门" else letter) },
                        )
                    }
                }
            }
        }

        cn.mmusic.app.ui.components.PagedListContainer(
            state = paged,
            listState = listState,
            modifier = Modifier.nestedScroll(filterBar.nestedScrollConnection),
            indexScale = 3,
            contentPadding = PaddingValues(16.dp),
            emptyText = "暂无歌星",
        ) {
            items(paged.items.chunked(3)) { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp), modifier = Modifier.padding(bottom = 16.dp)) {
                    row.forEach { artist ->
                        CoverCard(
                            coverUrl = artist.picUrl,
                            title = artist.name,
                            circle = true,
                            modifier = Modifier.weight(1f),
                            onClick = { onOpenArtist(artist.id) },
                        )
                    }
                    repeat(3 - row.size) { Box(Modifier.weight(1f)) }
                }
            }
        }
    }
}
