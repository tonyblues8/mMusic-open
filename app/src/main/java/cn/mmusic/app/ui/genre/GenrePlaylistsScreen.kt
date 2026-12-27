package cn.mmusic.app.ui.genre

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import cn.mmusic.app.data.api.CategoryRepository
import cn.mmusic.app.data.api.CookieStore
import cn.mmusic.app.data.api.NeteaseClient
import cn.mmusic.app.data.model.CardItem
import cn.mmusic.app.ui.components.AppTopBar
import cn.mmusic.app.ui.components.CoverCard
import cn.mmusic.app.ui.components.PagedListContainer
import cn.mmusic.app.ui.components.PagedListState

@Composable
fun GenrePlaylistsScreen(cat: String, title: String, onBack: () -> Unit, onOpenPlaylist: (Long) -> Unit) {
    val context = LocalContext.current
    val repo = remember { CategoryRepository(NeteaseClient(CookieStore(context))) }
    val listState = rememberLazyListState()
    val fetch: suspend (Int, Int) -> Pair<List<CardItem>, Boolean> = remember(cat, repo) {
        { offset, limit -> repo.byCategory(cat, limit, offset) }
    }
    val paged = remember(fetch) { PagedListState(30, fetch) }

    LaunchedEffect(cat) { paged.initialLoad() }

    Column(Modifier.fillMaxSize()) {
        AppTopBar(title = title.ifBlank { cat }, onBack = onBack)
        PagedListContainer(
            state = paged,
            listState = listState,
            indexScale = 2,
            contentPadding = PaddingValues(16.dp),
            emptyText = "暂无歌单",
        ) {
            items(paged.items.chunked(2)) { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    row.forEach { item ->
                        CoverCard(
                            coverUrl = item.picUrl,
                            title = item.name,
                            playCount = item.playCount,
                            showPlayBadge = true,
                            modifier = Modifier.weight(1f),
                            onClick = { onOpenPlaylist(item.id) },
                        )
                    }
                    if (row.size == 1) Box(Modifier.weight(1f))
                }
            }
        }
    }
}
