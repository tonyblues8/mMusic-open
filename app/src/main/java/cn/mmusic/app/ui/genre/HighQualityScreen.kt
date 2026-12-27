package cn.mmusic.app.ui.genre

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.setValue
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
import cn.mmusic.app.ui.components.PagedGridContainer
import cn.mmusic.app.ui.components.PagedListState

/** 精品歌单：游标 before 分页，统一 PagedGridContainer。 */
@Composable
fun HighQualityScreen(onBack: () -> Unit, onOpenPlaylist: (Long) -> Unit) {
    val context = LocalContext.current
    val repo = remember { CategoryRepository(NeteaseClient(CookieStore(context))) }
    var cursor by remember { mutableLongStateOf(0L) }
    val fetch: suspend (Int, Int) -> Pair<List<CardItem>, Boolean> = remember(repo) {
        { offset, limit ->
            val before = if (offset == 0) 0L else cursor
            val (list, next) = repo.highQuality(limit, before)
            cursor = next
            list to (next > 0 && list.isNotEmpty())
        }
    }
    val paged = remember(fetch) { PagedListState(30, fetch) }

    LaunchedEffect(Unit) { paged.initialLoad() }

    Column(Modifier.fillMaxSize()) {
        AppTopBar(title = "精品歌单", onBack = onBack)
        PagedGridContainer(
            state = paged,
            columns = 2,
            contentPadding = PaddingValues(16.dp),
            emptyText = "暂无精品歌单",
        ) {
            items(paged.items) { item ->
                CoverCard(
                    coverUrl = item.picUrl,
                    title = item.name,
                    playCount = item.playCount,
                    showPlayBadge = true,
                    subtitle = item.copywriter,
                    modifier = androidx.compose.ui.Modifier.fillMaxWidth(),
                    onClick = { onOpenPlaylist(item.id) },
                )
            }
        }
    }
}
