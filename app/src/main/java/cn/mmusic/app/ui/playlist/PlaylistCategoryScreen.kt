package cn.mmusic.app.ui.playlist

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import cn.mmusic.app.data.api.CategoryRepository
import cn.mmusic.app.data.api.CookieStore
import cn.mmusic.app.data.api.NeteaseClient
import cn.mmusic.app.data.model.CardItem
import cn.mmusic.app.data.model.CatItem
import cn.mmusic.app.ui.components.AppTopBar
import cn.mmusic.app.ui.components.CoverCard
import cn.mmusic.app.ui.components.PagedGridContainer
import cn.mmusic.app.ui.components.PagedListState
import cn.mmusic.app.ui.components.HideOnScrollFilterBar
import cn.mmusic.app.ui.components.rememberFilterBarScrollState
import androidx.compose.ui.input.nestedscroll.nestedScroll

/** 歌单分类页：分组 chip + 子分类 chip + 歌单网格，统一 PagedGridContainer。 */
@Composable
fun PlaylistCategoryScreen(
    onBack: () -> Unit,
    onOpenPlaylist: (Long) -> Unit,
) {
    val context = LocalContext.current
    val filterBar = rememberFilterBarScrollState()
    val repo = remember { CategoryRepository(NeteaseClient(CookieStore(context))) }
    var subs by remember { mutableStateOf<List<CatItem>>(emptyList()) }
    var groupNames by remember { mutableStateOf<List<String>>(emptyList()) }
    var group by remember { mutableIntStateOf(0) }
    var cat by remember { mutableStateOf("全部") }

    suspend fun loadCats() {
        val (s, cats) = repo.catList()
        subs = s
        groupNames = cats.entries.sortedBy { it.key.toIntOrNull() ?: 99 }.map { it.value }
        if (cat.isBlank()) cat = s.firstOrNull { it.category == 0 }?.name ?: s.firstOrNull()?.name ?: "全部"
    }

    // R-216：fetch 在调用时读取 cat，PagedListState 只建一次；
    // 若把 cat 作为 remember key 会重建 state，而 LaunchedEffect(cat) 可能落在旧 state 上 → 一直转圈。
    val paged = remember {
        PagedListState<CardItem>(30) { offset, limit ->
            repo.byCategory(cat.ifBlank { "全部" }, limit, offset)
        }
    }

    LaunchedEffect(Unit) { runCatching { loadCats() } }
    LaunchedEffect(cat) { paged.initialLoad() }

    val groupSubs = subs.filter { it.category == group }

    Column(Modifier.fillMaxSize()) {
        AppTopBar(title = "歌单", onBack = onBack)
        HideOnScrollFilterBar(filterBar) {
            Column(Modifier.fillMaxWidth()) {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(groupNames) { name ->
                        val idx = groupNames.indexOf(name)
                        FilterChip(
                            selected = group == idx,
                            onClick = {
                                group = idx
                                groupSubs.firstOrNull()?.let { cat = it.name }
                            },
                            label = { Text(name) },
                        )
                    }
                }
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(groupSubs) { item ->
                        FilterChip(
                            selected = cat == item.name,
                            onClick = { cat = item.name },
                            label = { Text(item.name) },
                        )
                    }
                }
            }
        }
        PagedGridContainer(
            state = paged,
            columns = 2,
            modifier = Modifier.nestedScroll(filterBar.nestedScrollConnection),
            resetKey = cat,
            contentPadding = PaddingValues(16.dp),
            emptyText = "这个分类下暂时没有歌单",
            onRefreshExtra = { runCatching { loadCats() } },
        ) {
            items(paged.items) { item ->
                CoverCard(
                    coverUrl = item.picUrl,
                    title = item.name,
                    playCount = item.playCount,
                    showPlayBadge = true,
                    modifier = androidx.compose.ui.Modifier.fillMaxWidth(),
                    onClick = { onOpenPlaylist(item.id) },
                )
            }
        }
    }
}
