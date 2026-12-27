package cn.mmusic.app.ui.listen

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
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

/** 听书首页「新人必听 → 更多」：复用分类专辑接口（不传 categoryId）分页。 */
@Composable
fun ListenNewAlbumsScreen(
    onBack: () -> Unit,
    onOpenAlbum: (Long) -> Unit,
) {
    val api = remember { ListenApi() }
    val paged = remember {
        PagedListState<ListenAlbum>(pageSize = 30) { offset, limit ->
            val page = offset / limit + 1
            val result = api.newAlbums(page, limit, sort = 1)
            result.albums to result.hasMore
        }
    }
    LaunchedEffect(paged) { paged.initialLoad() }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        AppTopBar(title = "新人必听", onBack = onBack)
        Box(Modifier.weight(1f).padding(top = 4.dp)) {
            PagedGridContainer(
                state = paged,
                columns = posterColumns(),
                modifier = Modifier.fillMaxWidth(),
                emptyText = "暂无新人推荐",
                contentPadding = PaddingValues(12.dp, 6.dp, 12.dp, 24.dp),
            ) {
                items(paged.items.uniqueAlbums(), key = { it.id }) { album ->
                    ListenAlbumCard(album = album, onClick = { onOpenAlbum(album.id) })
                }
            }
        }
    }
}
