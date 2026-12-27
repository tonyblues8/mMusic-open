package cn.mmusic.app.ui.listen

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import cn.mmusic.app.data.ximalaya.listen.ListenAlbum
import cn.mmusic.app.data.ximalaya.listen.ListenApi
import cn.mmusic.app.ui.components.AppTopBar
import cn.mmusic.app.ui.components.PagedGridContainer
import cn.mmusic.app.ui.components.PagedListState
import cn.mmusic.app.ui.theme.posterColumns

/** 主播全部专辑（R-466）：参考 Audio.php::getAnchorAlbumsList / revision/user/pub，分页。 */
@Composable
fun ListenAnchorAlbumsScreen(
    anchorId: Long,
    anchorName: String,
    onBack: () -> Unit,
    onOpenAlbum: (Long) -> Unit,
) {
    val api = remember { ListenApi() }
    val paged = remember(anchorId) {
        PagedListState<ListenAlbum>(pageSize = 20) { offset, limit ->
            val page = offset / limit + 1
            val result = api.anchorAlbums(anchorId, page, limit)
            result.albums to result.hasMore
        }
    }
    LaunchedEffect(paged) { paged.initialLoad() }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        AppTopBar(title = anchorName.ifBlank { "主播专辑" }, onBack = onBack)
        PagedGridContainer(
            state = paged,
            columns = posterColumns(),
            contentPadding = PaddingValues(12.dp, 10.dp, 12.dp, 24.dp),
            emptyText = "这个主播还没有专辑",
            modifier = Modifier.weight(1f),
        ) {
            items(paged.items.uniqueAlbums(), key = { it.id }) { album ->
                ListenAlbumCard(album = album, onClick = { onOpenAlbum(album.id) })
            }
        }
    }
}
