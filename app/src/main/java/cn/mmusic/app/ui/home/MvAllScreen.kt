package cn.mmusic.app.ui.home

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import cn.mmusic.app.data.api.CookieStore
import cn.mmusic.app.data.api.HomeExtrasRepository
import cn.mmusic.app.data.api.NeteaseClient
import cn.mmusic.app.data.api.ShelfItem
import cn.mmusic.app.data.model.MvItem
import cn.mmusic.app.ui.components.AppTopBar
import cn.mmusic.app.ui.components.HideOnScrollFilterBar
import cn.mmusic.app.ui.components.CoverCard
import cn.mmusic.app.ui.components.PagedGridContainer
import cn.mmusic.app.ui.components.PagedListState
import cn.mmusic.app.ui.components.rememberFilterBarScrollState

/** 全部 MV，带地区/类型筛选，统一 PagedGridContainer。 */
@Composable
fun MvAllScreen(
    onBack: () -> Unit,
    onOpenMv: (Long, String, String?, String?) -> Unit,
    onOpenMvQueue: ((List<MvItem>, Int) -> Unit)? = null,
) {
    val context = LocalContext.current
    val filterBar = rememberFilterBarScrollState()
    val repo = remember { HomeExtrasRepository(NeteaseClient(CookieStore(context))) }
    var area by remember { mutableStateOf("") }
    var type by remember { mutableStateOf("") }

    val fetch: suspend (Int, Int) -> Pair<List<ShelfItem>, Boolean> = remember(area, type, repo) {
        { offset, limit -> repo.mvAll(area, type, limit, offset) }
    }
    val paged = remember(fetch) { PagedListState(30, fetch) }

    LaunchedEffect(area, type) { paged.initialLoad() }

    Column(Modifier.fillMaxSize()) {
        AppTopBar(title = "全部 MV", onBack = onBack)
        HideOnScrollFilterBar(filterBar) {
            Column(Modifier.fillMaxWidth()) {
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    listOf("" to "全部", "内地" to "内地", "港台" to "港台", "欧美" to "欧美", "日本" to "日本", "韩国" to "韩国").forEach { (k, v) ->
                        FilterChip(selected = area == k, onClick = { area = k }, label = { Text(v) })
                    }
                }
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    listOf("" to "全部", "官方版" to "官方版", "原生" to "原生", "现场版" to "现场版", "网易出品" to "网易出品").forEach { (k, v) ->
                        FilterChip(selected = type == k, onClick = { type = k }, label = { Text(v) })
                    }
                }
            }
        }
        PagedGridContainer(
            state = paged,
            columns = 3,
            modifier = Modifier.nestedScroll(filterBar.nestedScrollConnection),
            resetKey = area to type,
            contentPadding = PaddingValues(16.dp),
            emptyText = "暂无 MV",
        ) {
            items(paged.items) { item ->
                CoverCard(
                    coverUrl = item.cover,
                    title = item.title,
                    subtitle = item.subtitle.ifBlank { null },
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        if (onOpenMvQueue != null) {
                            val list = paged.items.map {
                                MvItem(id = it.id, name = it.title, cover = it.cover, artistName = it.subtitle)
                            }
                            onOpenMvQueue(list, paged.items.indexOf(item))
                        } else {
                            onOpenMv(item.id, item.title, item.cover, item.subtitle)
                        }
                    },
                )
            }
        }
    }
}
