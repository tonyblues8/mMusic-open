package cn.mmusic.app.ui.genre

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import cn.mmusic.app.data.api.CookieStore
import cn.mmusic.app.data.api.MvRepository
import cn.mmusic.app.data.api.NeteaseClient
import cn.mmusic.app.data.model.MvItem
import cn.mmusic.app.data.model.imageSized
import cn.mmusic.app.ui.components.AppTopBar
import cn.mmusic.app.ui.components.PagedListContainer
import cn.mmusic.app.ui.components.PagedListState
import cn.mmusic.app.ui.components.SongRow
import cn.mmusic.app.ui.components.HideOnScrollFilterBar
import cn.mmusic.app.ui.components.rememberFilterBarScrollState
import androidx.compose.ui.input.nestedscroll.nestedScroll

private val AREAS = listOf("全部" to "", "内地" to "内地", "港台" to "港台", "欧美" to "欧美", "日本" to "日本", "韩国" to "韩国")

/** MV 排行（R-220）：/top/mv，地区筛选 + 分页。 */
@Composable
fun MvToplistScreen(
    onBack: () -> Unit,
    onOpenMv: (Long, String, String?, String?, List<MvItem>, Int) -> Unit = { _, _, _, _, _, _ -> },
) {
    val context = LocalContext.current
    val filterBar = rememberFilterBarScrollState()
    val repo = remember { MvRepository(NeteaseClient(CookieStore(context))) }
    val listState = rememberLazyListState()
    var area by remember { mutableIntStateOf(0) }

    val paged = remember {
        PagedListState<MvItem>(30) { offset, limit ->
            val list = repo.top(area = AREAS[area].second.ifBlank { null }, limit = limit, offset = offset)
            list to (list.size >= limit)
        }
    }
    LaunchedEffect(area) { paged.initialLoad() }

    Column(Modifier.fillMaxSize()) {
        AppTopBar(title = "MV 排行", onBack = onBack)
        HideOnScrollFilterBar(filterBar) {
            LazyRow(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(AREAS.size) { i ->
                    FilterChip(
                        selected = area == i,
                        onClick = { area = i },
                        label = { Text(AREAS[i].first) },
                    )
                }
            }
        }
        PagedListContainer(
            state = paged,
            listState = listState,
            modifier = Modifier.nestedScroll(filterBar.nestedScrollConnection),
            contentPadding = PaddingValues(16.dp),
            emptyText = "暂无 MV 排行",
        ) {
            items(paged.items.size) { index ->
                val mv = paged.items[index]
                SongRow(
                    index = index,
                    title = mv.name,
                    subtitle = mv.artistName ?: "",
                    coverUrl = mv.cover?.imageSized(200),
                    duration = "",
                    isCurrent = false,
                    onClick = {
                        // 整个排行榜列表一起带过去，支持上下滑切换
                        onOpenMv(mv.id, mv.name, mv.cover, mv.artistName, paged.items, index)
                    },
                )
            }
        }
    }
}
