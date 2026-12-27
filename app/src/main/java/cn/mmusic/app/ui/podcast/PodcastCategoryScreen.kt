package cn.mmusic.app.ui.podcast

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import cn.mmusic.app.data.api.CookieStore
import cn.mmusic.app.data.api.NeteaseClient
import cn.mmusic.app.data.api.PodcastCategoryNode
import cn.mmusic.app.data.api.RadioItem
import cn.mmusic.app.data.api.RadioRepository
import cn.mmusic.app.ui.components.AppCover
import cn.mmusic.app.ui.components.AppTopBar
import cn.mmusic.app.ui.components.PagedListContainer
import cn.mmusic.app.ui.components.PagedListState
import cn.mmusic.app.ui.components.HideOnScrollFilterBar
import cn.mmusic.app.ui.components.rememberFilterBarScrollState
import androidx.compose.ui.input.nestedscroll.nestedScroll

/** 播客分类页：一级分类 Tab + 子分类 chips + 排序 + 播客列表，统一 PagedListContainer。 */
@Composable
fun PodcastCategoryScreen(
    initialParentId: Long,
    onBack: () -> Unit,
    onOpenPodcastDetail: (Long) -> Unit,
) {
    val context = LocalContext.current
    val filterBar = rememberFilterBarScrollState()
    val repo = remember { RadioRepository(NeteaseClient(CookieStore(context))) }
    var parents by remember { mutableStateOf<List<PodcastCategoryNode>>(emptyList()) }
    var selectedParent by remember { mutableIntStateOf(0) }
    var selectedSub by remember { mutableStateOf<Long?>(null) }
    var sort by remember { mutableStateOf("综合排序") }
    val listState = rememberLazyListState()

    LaunchedEffect(Unit) {
        parents = repo.podcastCategoryTree()
        selectedParent = parents.indexOfFirst { it.id == initialParentId }.takeIf { it >= 0 } ?: 0
    }

    val catId: Long = selectedSub ?: parents.getOrNull(selectedParent)?.id ?: 0L

    val fetch: suspend (Int, Int) -> Pair<List<RadioItem>, Boolean> = remember(catId, repo) {
        { offset, limit ->
            if (catId == 20141111L && offset == 0) {
                val merged = mutableListOf<RadioItem>()
                for (cid in listOf(1, 2, 3, 5, 6, 8, 11, 14, 3001)) {
                    merged += repo.categoryHot(cid, 50, 0)
                }
                merged.distinctBy { it.id }.sortedByDescending { it.subCount } to false
            } else {
                val page = repo.categoryHot(catId.toInt(), limit, offset)
                page to (page.size >= limit)
            }
        }
    }
    val paged = remember(fetch) { PagedListState(50, fetch) }

    LaunchedEffect(catId) { paged.initialLoad() }

    val sorted = remember(paged.items, sort) {
        when (sort) {
            "高分必听" -> paged.items.sortedByDescending { it.subCount }
            "最近更新", "最新上架" -> paged.items.sortedByDescending { it.lastProgramCreateTime }
            else -> paged.items
        }
    }

    Column(Modifier.fillMaxSize()) {
        AppTopBar(title = parents.getOrNull(selectedParent)?.name ?: "播客", onBack = onBack)
        HideOnScrollFilterBar(filterBar) {
            Column(Modifier.fillMaxWidth()) {
                if (parents.isNotEmpty()) {
                    ScrollableTabRow(selectedTabIndex = selectedParent, edgePadding = 12.dp) {
                        parents.forEachIndexed { index, cat ->
                            Tab(
                                selected = index == selectedParent,
                                onClick = {
                                    selectedParent = index
                                    selectedSub = null
                                },
                                text = {
                                    Text(
                                        cat.name,
                                        fontWeight = if (index == selectedParent) FontWeight.SemiBold else FontWeight.Normal,
                                    )
                                },
                            )
                        }
                    }
                    val subs = parents[selectedParent].subs.filter { it.second != "全部" }
                    if (subs.isNotEmpty()) {
                        Row(
                            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            FilterChip(selected = selectedSub == null, onClick = { selectedSub = null }, label = { Text("全部") })
                            subs.forEach { (id, name) ->
                                FilterChip(selected = selectedSub == id, onClick = { selectedSub = id }, label = { Text(name) })
                            }
                        }
                    }
                }
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(18.dp),
                ) {
                    listOf("综合排序", "高分必听", "最近更新", "最新上架").forEach { label ->
                        Text(
                            label,
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = if (sort == label) FontWeight.SemiBold else FontWeight.Normal,
                            color = if (sort == label) MaterialTheme.colorScheme.onBackground else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.clickable { sort = label }.padding(vertical = 6.dp),
                        )
                    }
                }
            }
        }
        PagedListContainer(
            state = paged,
            listState = listState,
            modifier = Modifier.nestedScroll(filterBar.nestedScrollConnection),
            resetKey = catId,
            contentPadding = PaddingValues(bottom = 24.dp),
            emptyText = "暂无播客",
        ) {
            items(sorted) { radio ->
                Row(
                    Modifier.fillMaxWidth().clickable { onOpenPodcastDetail(radio.id) }
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                ) {
                    AppCover(
                        url = radio.picUrl,
                        contentDescription = radio.name,
                        modifier = Modifier.size(96.dp).clip(RoundedCornerShape(8.dp)),
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                radio.name,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            if (radio.subCount > 0) {
                                Text(
                                    "${radio.subCount} 订阅",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        radio.desc?.takeIf { it.isNotBlank() }?.let {
                            Text(
                                it.replace("\n", " "),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(top = 4.dp),
                            )
                        }
                        radio.lastProgramName?.takeIf { it.isNotBlank() }?.let {
                            Text(
                                "▶ $it",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.7f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(top = 4.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}
