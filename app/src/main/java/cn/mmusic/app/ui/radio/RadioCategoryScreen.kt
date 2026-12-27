package cn.mmusic.app.ui.radio

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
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
import cn.mmusic.app.data.api.CookieStore
import cn.mmusic.app.data.api.NeteaseClient
import cn.mmusic.app.data.api.RadioItem
import cn.mmusic.app.data.api.RadioRepository
import cn.mmusic.app.ui.components.AppTopBar
import cn.mmusic.app.ui.components.CoverCard
import cn.mmusic.app.ui.components.PagedListContainer
import cn.mmusic.app.ui.components.PagedListState

/** 分类热门电台（R-145），分页/刷新统一走 PagedListContainer。 */
@Composable
fun RadioCategoryScreen(cateId: Int, title: String, onBack: () -> Unit, onOpenRadio: (Long) -> Unit) {
    val context = LocalContext.current
    val repo = remember { RadioRepository(NeteaseClient(CookieStore(context))) }
    var categories by remember { mutableStateOf<List<cn.mmusic.app.data.api.DjCategory>>(emptyList()) }
    var currentId by remember(cateId) { mutableIntStateOf(cateId) }
    var currentTitle by remember(title) { mutableStateOf(title) }

    LaunchedEffect(Unit) {
        runCatching { repo.categories() }.onSuccess { categories = it }
    }

    // fetch lambda 要稳定，否则每次重组 remember(fetch) 都会重建分页状态
    val fetch: suspend (Int, Int) -> Pair<List<RadioItem>, Boolean> = remember(currentId, repo) {
        { offset, limit ->
            val list = repo.categoryHot(currentId, limit, offset)
            list to (list.size >= limit)
        }
    }
    val paged = remember(fetch) { PagedListState(30, fetch) }

    LaunchedEffect(currentId) { paged.initialLoad() }

    Column(Modifier.fillMaxSize()) {
        AppTopBar(title = currentTitle, onBack = onBack)
        // R-274：子分类页头部也放全部子分类按钮，横向滚动；点选直接在当前页切换
        if (categories.isNotEmpty()) {
            CategoryChips(
                categories = categories,
                selectedId = currentId,
                onClick = { id, name ->
                    if (id != currentId) {
                        currentId = id
                        currentTitle = name
                    }
                },
            )
        }
        PagedListContainer(state = paged, indexScale = 3, emptyText = "暂无电台") {
            items(paged.items.chunked(3)) { row ->
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                ) {
                    row.forEach { radio ->
                        CoverCard(
                            coverUrl = radio.picUrl,
                            title = radio.name,
                            subtitle = "${radio.programCount} 个节目",
                            modifier = Modifier.weight(1f),
                            onClick = { onOpenRadio(radio.id) },
                        )
                    }
                    repeat(3 - row.size) { Box(Modifier.weight(1f)) }
                }
            }
        }
    }
}
