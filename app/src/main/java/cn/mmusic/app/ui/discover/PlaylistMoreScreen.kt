package cn.mmusic.app.ui.discover

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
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
import cn.mmusic.app.ui.components.AppTopBar
import cn.mmusic.app.ui.components.CoverCard
import cn.mmusic.app.ui.components.PagedListContainer
import cn.mmusic.app.ui.components.PagedListState

/** 首页「甄选歌单 → 更多」：全部推荐歌单，统一 PagedListContainer。 */
@Composable
fun PlaylistMoreScreen(
    onBack: () -> Unit,
    onOpenPlaylist: (Long) -> Unit,
) {
    val context = LocalContext.current
    val repo = remember { CategoryRepository(NeteaseClient(CookieStore(context))) }
    val listState = rememberLazyListState()
    val fetch: suspend (Int, Int) -> Pair<List<cn.mmusic.app.data.model.CardItem>, Boolean> =
        remember(repo) {
            { offset, limit -> repo.byCategory("全部", limit, offset) }
        }
    val paged = remember(fetch) { PagedListState(30, fetch) }

    LaunchedEffect(Unit) { paged.initialLoad() }

    Column(Modifier.fillMaxSize()) {
        AppTopBar(title = "甄选歌单", onBack = onBack)
        PagedListContainer(
            state = paged,
            listState = listState,
            indexScale = 2,
            contentPadding = PaddingValues(16.dp),
            emptyText = "暂无歌单",
        ) {
            items(paged.items.chunked(2)) { row ->
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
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
