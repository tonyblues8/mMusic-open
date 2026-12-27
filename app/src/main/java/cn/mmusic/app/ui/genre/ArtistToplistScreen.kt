package cn.mmusic.app.ui.genre

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import cn.mmusic.app.data.api.CookieStore
import cn.mmusic.app.data.api.NeteaseClient
import cn.mmusic.app.data.api.RankedArtist
import cn.mmusic.app.data.api.RecommendRepository
import cn.mmusic.app.data.model.imageSized
import cn.mmusic.app.ui.components.AppCover
import cn.mmusic.app.ui.components.AppTopBar
import cn.mmusic.app.ui.components.PagedListContainer
import cn.mmusic.app.ui.components.PagedListState
import cn.mmusic.app.ui.components.HideOnScrollFilterBar
import cn.mmusic.app.ui.components.rememberFilterBarScrollState
import androidx.compose.ui.input.nestedscroll.nestedScroll

private val TYPES = listOf("华语" to 1, "欧美" to 2, "韩国" to 3, "日本" to 4)

/** 歌手榜（R-220）：/toplist/artist?type=，接口不分页，一次取完（上拉显示「没有更多了」）。 */
@Composable
fun ArtistToplistScreen(onBack: () -> Unit, onOpenArtist: (Long) -> Unit) {
    val context = LocalContext.current
    val filterBar = rememberFilterBarScrollState()
    val repo = remember { RecommendRepository(NeteaseClient(CookieStore(context))) }
    val listState = rememberLazyListState()
    var type by remember { mutableIntStateOf(0) }

    val paged = remember {
        PagedListState<RankedArtist>(100) { offset, _ ->
            if (offset > 0) emptyList<RankedArtist>() to false
            else repo.toplistArtists(TYPES[type].second) to false
        }
    }
    LaunchedEffect(type) { paged.initialLoad() }

    Column(Modifier.fillMaxSize()) {
        AppTopBar(title = "歌手榜", onBack = onBack)
        HideOnScrollFilterBar(filterBar) {
            LazyRow(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(TYPES.size) { i ->
                    FilterChip(
                        selected = type == i,
                        onClick = { type = i },
                        label = { Text(TYPES[i].first) },
                    )
                }
            }
        }
        PagedListContainer(
            state = paged,
            listState = listState,
            modifier = Modifier.nestedScroll(filterBar.nestedScrollConnection),
            contentPadding = PaddingValues(16.dp),
            emptyText = "暂无歌手榜",
        ) {
            items(paged.items.size) { index ->
                val artist = paged.items[index]
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { onOpenArtist(artist.id) }
                        .padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        (index + 1).toString(),
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.size(28.dp),
                    )
                    AppCover(
                        url = artist.picUrl?.imageSized(120),
                        contentDescription = artist.name,
                        modifier = Modifier.size(48.dp).clip(RoundedCornerShape(24.dp)),
                    )
                    Column(Modifier.weight(1f)) {
                        Text(artist.name, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            "${artist.musicSize} 首 · ${artist.albumSize} 张专辑",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}
