package cn.mmusic.app.ui.movie

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.mmusic.app.ui.components.HideOnScrollFilterBar
import cn.mmusic.app.ui.components.rememberFilterBarScrollState
import cn.mmusic.app.ui.theme.posterColumns
import cn.mmusic.app.data.movie.MovieCategoryState
import cn.mmusic.app.data.movie.MovieCategoryStateStore
import cn.mmusic.app.data.movie.MovieFilterOptions
import cn.mmusic.app.data.movie.MovieItem
import cn.mmusic.app.data.movie.MovieRepository
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.filterNotNull

@Composable
fun MovieCategoryScreen(
    initialParentId: Int,
    onBack: () -> Unit,
    onOpenPlayer: (MovieItem) -> Unit,
) {
    val repo = remember { MovieRepository() }
    val context = androidx.compose.ui.platform.LocalContext.current
    val saved = remember { MovieCategoryStateStore.load(context) }
    val restore = initialParentId <= 0 || saved?.parentId == initialParentId
    val initialParent = if (initialParentId > 0) initialParentId else (saved?.parentId ?: 1)
    var parentId by remember { mutableStateOf(initialParent) }
    var childId by remember { mutableStateOf(if (restore) saved?.childId ?: 0 else 0) }
    var filterClass by remember { mutableStateOf(if (restore) saved?.className.orEmpty() else "") }
    var filterArea by remember { mutableStateOf(if (restore) saved?.area.orEmpty() else "") }
    var filterYear by remember { mutableStateOf(if (restore) saved?.year.orEmpty() else "") }
    var filterLang by remember { mutableStateOf(if (restore) saved?.lang.orEmpty() else "") }
    var by by remember { mutableStateOf(if (restore) saved?.by ?: "time" else "time") }
    var options by remember { mutableStateOf(MovieFilterOptions()) }
    var items by remember { mutableStateOf<List<MovieItem>>(emptyList()) }
    var page by remember { mutableStateOf(1) }
    var pageCount by remember { mutableStateOf(1) }
    var total by remember { mutableStateOf(0) }
    var loading by remember { mutableStateOf(false) }
    var end by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val gridState = rememberLazyGridState()
    val filterBar = rememberFilterBarScrollState()
    var filtersOpen by remember { mutableStateOf(false) }
    val hasActiveFilters = filterClass.isNotBlank() || filterArea.isNotBlank() ||
        filterYear.isNotBlank() || filterLang.isNotBlank() || by != "time"

    fun resetFilters() {
        filterClass = ""; filterArea = ""; filterYear = ""; filterLang = ""
    }

    suspend fun load(reset: Boolean) {
        if (loading) return
        if (!reset && end) return
        loading = true
        if (reset) {
            page = 1; end = false; items = emptyList(); error = null
        }
        val tid = if (childId > 0) childId else parentId
        val result = repo.filter(
            tid = tid,
            className = filterClass,
            area = filterArea,
            year = filterYear,
            lang = filterLang,
            by = by,
            order = "desc",
            page = page,
            limit = 30,
        )
        if (result == null) {
            error = "加载失败"
        } else {
            items = if (reset) result.items else items + result.items
            total = result.total
            pageCount = result.pageCount.coerceAtLeast(1)
            end = result.page >= pageCount || result.items.isEmpty()
            page = if (end) result.page else result.page + 1
            if (result.options.classes.isNotEmpty() || result.options.areas.isNotEmpty()) {
                options = result.options.copy(
                    classes = result.options.classes.distinct(),
                    areas = cleanAreas(result.options.areas),
                    years = cleanYears(result.options.years),
                    langs = cleanLangs(result.options.langs),
                )
            } else if (reset && result.items.isNotEmpty()) {
                // 服务端 type_extend 为空时，用当前列表兜底出可选值
                options = MovieFilterOptions(
                    classes = result.items.map { it.clazz }.filter { it.isNotBlank() }.distinct().take(30),
                    areas = cleanAreas(result.items.map { it.area }.filter { it.isNotBlank() }),
                    years = cleanYears(result.items.map { it.year }),
                    langs = emptyList(),
                )
            }
        }
        loading = false
    }

    LaunchedEffect(parentId, childId, filterClass, filterArea, filterYear, filterLang, by) {
        load(true)
    }

    LaunchedEffect(parentId, childId, filterClass, filterArea, filterYear, filterLang, by) {
        MovieCategoryStateStore.save(
            context,
            MovieCategoryState(
                parentId = parentId,
                childId = childId,
                className = filterClass,
                area = filterArea,
                year = filterYear,
                lang = filterLang,
                by = by,
            ),
        )
    }

    LaunchedEffect(gridState, items.size) {
        snapshotFlow { gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1 }
            .distinctUntilChanged()
            .filter { it >= items.size - 4 && items.isNotEmpty() }
            .collect { load(false) }
    }

    // R-498：筛选弹层出现后，用户再次滚动影片网格就自动收起。
    LaunchedEffect(filtersOpen, gridState) {
        if (!filtersOpen) return@LaunchedEffect
        snapshotFlow {
            if (gridState.isScrollInProgress) {
                gridState.firstVisibleItemIndex to gridState.firstVisibleItemScrollOffset
            } else {
                null
            }
        }.filterNotNull().collect { filtersOpen = false }
    }

    BackHandler(enabled = filtersOpen) { filtersOpen = false }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Row(
            Modifier.fillMaxWidth().padding(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回") }
            Text("影视分类", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            androidx.compose.foundation.layout.Spacer(Modifier.weight(1f))
            Text("$total 部", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(end = 12.dp))
        }

        HideOnScrollFilterBar(filterBar) {
            Column(Modifier.fillMaxWidth()) {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(MovieCategories.roots.size) { i ->
                        val root = MovieCategories.roots[i]
                        val selected = root.id == parentId
                        Text(
                            root.name,
                            color = if (selected) androidx.compose.ui.graphics.Color.White else MaterialTheme.colorScheme.onSurface,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier
                                .background(if (selected) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(16.dp))
                                .clickable { parentId = root.id; childId = 0; resetFilters(); filtersOpen = false }
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                        )
                    }
                }

                val children = MovieCategories.childrenOf(parentId)
                if (children.isNotEmpty()) {
                    Row(
                        Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        LazyRow(
                            modifier = Modifier.weight(1f),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            item { Chip("全部", childId == 0) { childId = 0; resetFilters(); filtersOpen = false } }
                            items(children.size) { i ->
                                val c = children[i]
                                Chip(c.name, childId == c.id) { childId = c.id; resetFilters(); filtersOpen = false }
                            }
                        }
                        IconButton(onClick = { filtersOpen = !filtersOpen }) {
                            Icon(
                                Icons.Filled.FilterList,
                                contentDescription = if (filtersOpen) "关闭筛选" else "筛选",
                                tint = if (filtersOpen || hasActiveFilters) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }

        Box(Modifier.fillMaxSize()) {
            if (loading && items.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            } else if (error != null && items.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("加载失败：$error", color = MaterialTheme.colorScheme.error)
                }
            } else {
                LazyVerticalGrid(
                    state = gridState,
                    columns = GridCells.Fixed(posterColumns()),
                    contentPadding = PaddingValues(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxSize().nestedScroll(filterBar.nestedScrollConnection),
                ) {
                    items(items, key = { it.id }) { m ->
                        MoviePosterCard(m, Modifier.fillMaxWidth(), 160.dp) { onOpenPlayer(m) }
                    }
                    if (loading && items.isNotEmpty()) {
                        item(span = { GridItemSpan(3) }) {
                            Box(Modifier.fillMaxWidth().height(52.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                        }
                    } else if (end && items.isEmpty()) {
                        item(span = { GridItemSpan(3) }) {
                            Box(Modifier.fillMaxWidth().height(120.dp), contentAlignment = Alignment.Center) {
                                Text("暂无影片", color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }

            if (filtersOpen) {
                Surface(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = 4.dp, end = 8.dp)
                        .fillMaxWidth(0.92f),
                    shape = RoundedCornerShape(16.dp),
                    tonalElevation = 8.dp,
                    shadowElevation = 8.dp,
                ) {
                    Column(Modifier.padding(vertical = 8.dp)) {
                        if (options.classes.isNotEmpty()) {
                            FilterGroup("类型", options.classes, filterClass) { v -> filterClass = v; filtersOpen = false }
                        }
                        if (options.areas.isNotEmpty()) {
                            FilterGroup("地区", listOf("") + options.areas, filterArea) { v -> filterArea = v; filtersOpen = false }
                        }
                        if (options.years.isNotEmpty()) {
                            FilterGroup("年份", listOf("") + options.years, filterYear) { v -> filterYear = v; filtersOpen = false }
                        }
                        if (options.langs.isNotEmpty()) {
                            FilterGroup("语言", listOf("") + options.langs, filterLang) { v -> filterLang = v; filtersOpen = false }
                        }
                        Row(
                            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 2.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            SortChip("时间", by == "time") { by = "time"; filtersOpen = false }
                            SortChip("人气", by == "hits") { by = "hits"; filtersOpen = false }
                            SortChip("评分", by == "score") { by = "score"; filtersOpen = false }
                        }
                    }
                }
            }
        }
    }

}

@Composable
private fun Chip(label: String, selected: Boolean, onClick: () -> Unit) {
    Text(
        label.ifBlank { "全部" },
        color = if (selected) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant,
        fontSize = 12.sp,
        modifier = Modifier
            .background(if (selected) MaterialTheme.colorScheme.secondary.copy(alpha = 0.12f) else MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
    )
}

@Composable
private fun FilterGroup(label: String, values: List<String>, selected: String, onSelect: (String) -> Unit) {
    if (values.size <= 1 && selected.isBlank()) return
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // R-502：第一列标签固定，只有右侧选项横向滚动，避免滑走“类型/地区/年份/语言”。
        Text(
            label,
            modifier = Modifier.width(40.dp),
            fontSize = 11.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(
            modifier = Modifier.weight(1f).horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            values.forEach { v -> Chip(v, v == selected) { onSelect(v) } }
        }
    }
}

@Composable
private fun SortChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Text(
        label,
        color = if (selected) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant,
        fontSize = 11.sp,
        modifier = Modifier
            .background(if (selected) MaterialTheme.colorScheme.secondary.copy(alpha = 0.12f) else MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 4.dp),
    )
}


internal fun cleanYears(values: List<String>): List<String> {
    // R-503：筛选年份上限固定到 2040；同时补足今年之后到 2040 的可选年份，
    // 否则服务端 type_extend 没返回的未来年份在界面根本看不到。
    val max = 2040
    val thisYear = java.util.Calendar.getInstance().get(java.util.Calendar.YEAR)
    val parsed = values.filter { it.matches(Regex("^(19|20)\\d{2}$")) }
        .mapNotNull { it.toIntOrNull() }
        .filter { it in 1900..max }
    val future = (thisYear + 1..max).toList()
    return (parsed + future).distinct().sortedDescending().map { it.toString() }
}

private fun cleanAreas(values: List<String>): List<String> {
    val alias = mapOf(
        "中国大陆" to "大陆", "内地" to "大陆",
        "中国香港" to "香港", "中国台湾" to "台湾",
    )
    return values.map { alias[it] ?: it }.filter { it.isNotBlank() }.distinct()
}

private fun cleanLangs(values: List<String>): List<String> {
    val alias = mapOf("汉语普通话" to "国语", "普通话" to "国语")
    return values.map { alias[it] ?: it }.filter { it.isNotBlank() }.distinct()
}
