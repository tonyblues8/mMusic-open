package cn.mmusic.app.ui.listen

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.items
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
import androidx.compose.ui.unit.dp
import cn.mmusic.app.data.ximalaya.listen.ListenAlbum
import cn.mmusic.app.data.ximalaya.listen.ListenApi
import cn.mmusic.app.data.ximalaya.listen.ListenCategory
import cn.mmusic.app.data.ximalaya.listen.ListenCategoryMetaGroup
import cn.mmusic.app.data.ximalaya.listen.ListenCategoryMetaValue
import cn.mmusic.app.ui.components.AppTopBar
import cn.mmusic.app.ui.components.EmptyBox
import cn.mmusic.app.ui.components.ErrorBox
import cn.mmusic.app.ui.components.LoadingBox
import cn.mmusic.app.ui.components.PagedGridContainer
import cn.mmusic.app.ui.components.PagedListState
import cn.mmusic.app.ui.theme.posterColumns
import cn.mmusic.app.ui.components.HideOnScrollFilterBar
import cn.mmusic.app.ui.components.rememberFilterBarScrollState
import androidx.compose.ui.input.nestedscroll.nestedScroll

private val CATEGORY_SORTS = listOf(1 to "最火", 2 to "最新", 3 to "播放最多")

/** R-470：分类从听书起始页的顶部图标进入，保留原有分类 tab、排序与专辑分页。 */
@Composable
fun ListenCategoryScreen(
    onBack: () -> Unit,
    onOpenAlbum: (Long) -> Unit,
    initialCategoryId: Int = 0,
    initialCategoryCode: String = "",
) {
    val api = remember { ListenApi() }
    val filterBar = rememberFilterBarScrollState()
    var categories by remember { mutableStateOf<List<ListenCategory>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var selectedIndex by remember { mutableIntStateOf(0) }
    var initialTargetApplied by remember { mutableStateOf(false) }
    var sort by remember { mutableIntStateOf(1) }
    var reloadKey by remember { mutableIntStateOf(0) }
    var categoryMeta by remember { mutableStateOf<List<ListenCategoryMetaGroup>>(emptyList()) }
    var paidFilter by remember { mutableStateOf<Int?>(null) }
    var vipFilter by remember { mutableStateOf<Int?>(null) }

    LaunchedEffect(reloadKey) {
        loading = true
        error = null
        runCatching { api.categories() }
            .onSuccess { list ->
                categories = list
                if (!initialTargetApplied) {
                    val code = initialCategoryCode.trim('/').substringBefore('/')
                    val target = when {
                        initialCategoryId > 0 -> list.indexOfFirst { it.id == initialCategoryId }
                        code.isNotBlank() -> list.indexOfFirst {
                            it.code.equals(code, ignoreCase = true) || it.name == initialCategoryCode.trim()
                        }
                        else -> 0
                    }
                    selectedIndex = if (target >= 0) target else 0
                    initialTargetApplied = true
                }
                if (selectedIndex !in list.indices) selectedIndex = 0
            }
            .onFailure {
                categories = emptyList()
                error = it.message ?: "加载失败"
            }
        loading = false
    }

    val selectedCategory = categories.getOrNull(selectedIndex)
    val selectedCategoryId = selectedCategory?.id
    val isIndexCategory = !selectedCategory?.indexModuleKey.isNullOrBlank()

    LaunchedEffect(selectedCategoryId, selectedCategory?.code) {
        categoryMeta = emptyList()
        paidFilter = null
        vipFilter = null
        val category = selectedCategory
        if (category == null || category.indexModuleKey.isNotBlank() || category.code.isBlank()) {
            return@LaunchedEffect
        }
        categoryMeta = runCatching { api.categoryMeta(category.code) }.getOrDefault(emptyList())
    }

    val paidGroup = categoryMeta.firstOrNull { it.id == 132 || it.name == "是否付费" }
    val vipGroup = categoryMeta.firstOrNull { it.id == 249 || it.name == "会员畅听" }
    val selectedMetas = buildList {
        paidFilter?.let { value -> paidGroup?.let { group -> add("${group.id}_$value") } }
        vipFilter?.let { value -> vipGroup?.let { group -> add("${group.id}_$value") } }
    }.joinToString("-")
    val paged = remember(selectedCategoryId, selectedCategory?.indexModuleKey, sort, selectedMetas) {
        selectedCategory?.let { category ->
            when {
                category.indexModuleKey.isNotBlank() -> {
                    // 旧分类（头条/情感/人文/IT科技等）没有 category albums；取首页榜单模块的 45 张。
                    PagedListState<ListenAlbum>(pageSize = 30) { offset, _ ->
                        if (offset > 0) {
                            emptyList<ListenAlbum>() to false
                        } else {
                            val sections = api.homeRankSections(category.indexModuleKey)
                            sections.flatMap { it.albums }.distinctBy { it.id } to false
                        }
                    }
                }
                selectedMetas.isNotBlank() -> {
                    PagedListState<ListenAlbum>(pageSize = 20) { offset, limit ->
                        val page = offset / limit + 1
                        val result = api.categoryPageAlbums(category.code, page, limit, sort, selectedMetas)
                        result.albums to result.hasMore
                    }
                }
                else -> {
                    PagedListState<ListenAlbum>(pageSize = 20) { offset, limit ->
                        val page = offset / limit + 1
                        val result = api.categoryAlbums(category.id, page, limit, sort)
                        result.albums to result.hasMore
                    }
                }
            }
        }
    }
    LaunchedEffect(paged) { paged?.initialLoad() }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        AppTopBar(title = "分类", onBack = onBack)
        when {
            loading -> LoadingBox(Modifier.weight(1f))
            error != null -> ErrorBox(
                text = "听书分类加载失败：$error",
                modifier = Modifier.weight(1f),
                onRetry = { reloadKey++ },
            )
            categories.isEmpty() -> EmptyBox("暂无分类", Modifier.weight(1f))
            paged == null -> LoadingBox(Modifier.weight(1f))
            else -> {
                HideOnScrollFilterBar(filterBar) {
                    Column(Modifier.fillMaxWidth()) {
                        ScrollableTabRow(
                            selectedTabIndex = selectedIndex.coerceIn(0, categories.lastIndex),
                            edgePadding = 8.dp,
                        ) {
                            categories.forEachIndexed { index, category ->
                                Tab(
                                    selected = selectedIndex == index,
                                    onClick = {
                                        if (selectedIndex != index) {
                                            selectedIndex = index
                                            categoryMeta = emptyList()
                                            paidFilter = null
                                            vipFilter = null
                                        }
                                    },
                                    text = { Text(category.name) },
                                )
                            }
                        }
                        if (!isIndexCategory) {
                            androidx.compose.foundation.lazy.LazyRow(
                                modifier = Modifier.fillMaxWidth(),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                items(CATEGORY_SORTS) { (value, label) ->
                                    FilterChip(
                                        selected = sort == value,
                                        onClick = { sort = value },
                                        label = { Text(label, style = MaterialTheme.typography.labelMedium) },
                                    )
                                }
                            }
                        }
                        paidGroup?.let { group ->
                            CategoryFilterRow(
                                label = "收费",
                                group = group,
                                selected = paidFilter,
                                onSelect = { paidFilter = it },
                            )
                        }
                        vipGroup?.let { group ->
                            CategoryFilterRow(
                                label = "VIP",
                                group = group,
                                selected = vipFilter,
                                onSelect = { vipFilter = it },
                            )
                        }
                    }
                }
                Box(Modifier.weight(1f)) {
                    PagedGridContainer(
                        state = paged,
                        columns = posterColumns(),
                        modifier = Modifier.nestedScroll(filterBar.nestedScrollConnection),
                        resetKey = Triple(selectedIndex, sort, selectedMetas),
                        emptyText = "这个分类暂时没有专辑",
                        contentPadding = PaddingValues(12.dp, 6.dp, 12.dp, 24.dp),
                    ) {
                        items(paged.items.uniqueAlbums(), key = { it.id }) { album ->
                            ListenAlbumCard(album = album, onClick = { onOpenAlbum(album.id) })
                        }
                    }
                }
            }
        }
    }
}


@Composable
private fun CategoryFilterRow(
    label: String,
    group: ListenCategoryMetaGroup,
    selected: Int?,
    onSelect: (Int?) -> Unit,
) {
    androidx.compose.foundation.lazy.LazyRow(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        item {
            Text(label, style = MaterialTheme.typography.labelMedium)
        }
        item {
            FilterChip(
                selected = selected == null,
                onClick = { onSelect(null) },
                label = { Text("全部", style = MaterialTheme.typography.labelMedium) },
            )
        }
        items(group.values, key = { it.id }) { value ->
            val display = if (value.displayName == "付费") "收费" else value.displayName
            FilterChip(
                selected = selected == value.id,
                onClick = { onSelect(value.id) },
                label = { Text(display, style = MaterialTheme.typography.labelMedium) },
            )
        }
    }
}
