package cn.mmusic.app.ui.listen

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import cn.mmusic.app.data.ximalaya.listen.ListenAlbum
import cn.mmusic.app.data.ximalaya.listen.ListenApi
import cn.mmusic.app.ui.components.AppTopBar
import cn.mmusic.app.ui.components.PagedGridContainer
import cn.mmusic.app.ui.components.PagedListState
import cn.mmusic.app.ui.theme.posterColumns
import cn.mmusic.app.ui.components.HideOnScrollFilterBar
import cn.mmusic.app.ui.components.rememberFilterBarScrollState
import androidx.compose.ui.input.nestedscroll.nestedScroll

private val CHANNEL_SORTS = listOf(1 to "综合排序", 3 to "播放最多", 2 to "最新")

@Composable
fun ListenChannelAlbumsScreen(
    metadataValueId: Int,
    channelName: String,
    onBack: () -> Unit,
    onOpenAlbum: (Long) -> Unit,
) {
    val api = remember { ListenApi() }
    val filterBar = rememberFilterBarScrollState()
    var sort by remember { mutableIntStateOf(1) }
    val paged = remember(metadataValueId, sort) {
        PagedListState<ListenAlbum>(pageSize = 30) { offset, limit ->
            val page = offset / limit + 1
            val result = api.channelAlbums(metadataValueId, page, limit, sort)
            result.albums to result.hasMore
        }
    }
    LaunchedEffect(paged) { paged?.initialLoad() }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        AppTopBar(title = "频道 · $channelName", onBack = onBack)
        HideOnScrollFilterBar(filterBar) {
            LazyRow(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(CHANNEL_SORTS) { (value, label) ->
                    FilterChip(
                        selected = sort == value,
                        onClick = { sort = value },
                        label = { Text(label, style = MaterialTheme.typography.labelMedium) },
                    )
                }
            }
        }
        Box(Modifier.weight(1f)) {
            PagedGridContainer(
                state = paged,
                columns = posterColumns(),
                modifier = Modifier.nestedScroll(filterBar.nestedScrollConnection),
                resetKey = sort,
                emptyText = "这个频道暂无专辑",
                contentPadding = PaddingValues(12.dp, 6.dp, 12.dp, 24.dp),
            ) {
                items(paged.items.uniqueAlbums(), key = { it.id }) { album ->
                    ListenAlbumCard(album = album, onClick = { onOpenAlbum(album.id) })
                }
            }
        }
    }
}
