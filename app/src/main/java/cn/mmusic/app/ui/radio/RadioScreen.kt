package cn.mmusic.app.ui.radio

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import cn.mmusic.app.ui.components.RefreshContainer
import androidx.compose.runtime.Composable
import cn.mmusic.app.ui.components.AppCover
import cn.mmusic.app.ui.components.LoadingBox
import cn.mmusic.app.ui.components.AppTopBar
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import cn.mmusic.app.data.api.CookieStore
import cn.mmusic.app.data.api.DjBanner
import cn.mmusic.app.data.api.DjCategory
import cn.mmusic.app.data.api.DjCategoryGroup
import cn.mmusic.app.data.api.DjProgramItem
import cn.mmusic.app.data.api.NeteaseClient
import cn.mmusic.app.data.api.RadioItem
import cn.mmusic.app.data.api.RadioRepository
import cn.mmusic.app.player.Playback
import cn.mmusic.app.ui.components.CoverCard
import cn.mmusic.app.ui.components.SectionTitle
import coil.compose.AsyncImage
import kotlinx.coroutines.launch

/**
 * 电台首页（R-145）：banner / 个性推荐 / 分类入口 / 推荐分类 / 热门电台 / 付费精品 / 节目榜。
 */
@Composable
fun RadioScreen(
    onBack: () -> Unit,
    onOpenRadioDetail: (Long) -> Unit,
    onOpenCategory: (Int, String) -> Unit,
    onOpenRanking: () -> Unit = {},
    onOpenUser: (Long, String) -> Unit = { _, _ -> },
    onOpenWeb: (String, String) -> Unit = { _, _ -> },
) {
    val context = LocalContext.current
    val repo = remember { RadioRepository(NeteaseClient(CookieStore(context))) }
    val scope = rememberCoroutineScope()

    var loading by remember { mutableStateOf(true) }
    var refreshing by remember { mutableStateOf(false) }
    var banners by remember { mutableStateOf<List<DjBanner>>(emptyList()) }
    var personalize by remember { mutableStateOf<List<RadioItem>>(emptyList()) }
    var categories by remember { mutableStateOf<List<DjCategory>>(emptyList()) }
    var groups by remember { mutableStateOf<List<DjCategoryGroup>>(emptyList()) }
    var hot by remember { mutableStateOf<List<RadioItem>>(emptyList()) }
    var payGift by remember { mutableStateOf<List<RadioItem>>(emptyList()) }
    var toplist by remember { mutableStateOf<List<cn.mmusic.app.data.api.DjProgramTopEntry>>(emptyList()) }
    var mySubs by remember { mutableStateOf<List<RadioItem>>(emptyList()) }
    var subsLoaded by remember { mutableStateOf(false) }
    val loggedIn = remember { CookieStore(context).cookie.isNotBlank() }
    var today by remember { mutableStateOf<List<RadioItem>>(emptyList()) }

    suspend fun load() {
        runCatching { repo.banners() }.onSuccess { list ->
            banners = list
            // 电台 banner 经常只有 1 张，补几张首页 v3 banner，让轮播真正转起来
            if (banners.size < 2) {
                val extra = runCatching {
                    cn.mmusic.app.data.api.DiscoverRepository(NeteaseClient(CookieStore(context))).banners()
                }.getOrDefault(emptyList())
                if (extra.isNotEmpty()) {
                    banners = banners + extra.map { b ->
                        DjBanner(
                            pic = b.imageUrl,
                            url = b.url,
                            typeTitle = b.typeTitle,
                            targetId = b.targetId,
                            targetType = b.targetType,
                        )
                    }
                }
            }
        }
        runCatching { repo.personalize(6) }.onSuccess { personalize = it }
        runCatching { repo.categories() }.onSuccess { categories = it }
        runCatching { repo.categoryRecommend() }.onSuccess { groups = it }
        runCatching { repo.hot(12) }.onSuccess { hot = it }
        runCatching { repo.payGift(9) }.onSuccess { payGift = it }
        runCatching { repo.programToplist(20) }.onSuccess { toplist = it }
        runCatching { repo.subList() }.onSuccess { mySubs = it; subsLoaded = true }
        runCatching { repo.todayPreferred() }.onSuccess { today = it }
        loading = false
    }

    LaunchedEffect(Unit) { load() }

    Column(Modifier.fillMaxSize()) {
        AppTopBar(title = "电台", onBack = onBack)
        if (loading) {
            LoadingBox()
            return
        }
        RefreshContainer(
            isRefreshing = refreshing,
            onRefresh = { refreshing = true; scope.launch { load(); refreshing = false } },
            modifier = Modifier.fillMaxSize(),
        ) {
            LazyColumn(contentPadding = PaddingValues(bottom = 24.dp), modifier = Modifier.fillMaxSize()) {
                // 分类按钮置顶、一行横向滚动（R-169）
                if (categories.isNotEmpty()) {
                    item { CategoryChips(categories, onOpenCategory) }
                }
                if (mySubs.isNotEmpty()) {
                    item { SectionTitle("我的订阅") }
                    item {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            items(mySubs) { radio ->
                                CoverCard(
                                    coverUrl = radio.picUrl,
                                    title = radio.name,
                                    subtitle = "${radio.programCount} 个节目",
                                    modifier = Modifier.size(140.dp, 190.dp),
                                    onClick = { onOpenRadioDetail(radio.id) },
                                )
                            }
                        }
                    }
                }
                if (loggedIn && subsLoaded && mySubs.isEmpty()) {
                    item { SectionTitle("我的订阅") }
                    item {
                        Text(
                            "还没有订阅任何电台：进任意电台详情页点「订阅」",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 16.dp),
                        )
                    }
                }
                if (today.isNotEmpty()) {
                    item { SectionTitle("今日优选") }
                    item {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            items(today) { radio ->
                                CoverCard(
                                    coverUrl = radio.picUrl,
                                    title = radio.name,
                                    subtitle = "${radio.programCount} 个节目",
                                    modifier = Modifier.size(140.dp, 190.dp),
                                    onClick = { onOpenRadioDetail(radio.id) },
                                )
                            }
                        }
                    }
                }
                if (banners.isNotEmpty()) {
                    item {
                        RadioBannerPager(banners) { b ->
                            when {
                                b.targetType == 1009 && b.targetId > 0 -> onOpenRadioDetail(b.targetId)
                                !b.url.isNullOrBlank() -> onOpenWeb(b.url.orEmpty(), b.typeTitle ?: "网页")
                                b.targetId > 0 -> onOpenRadioDetail(b.targetId)
                            }
                        }
                    }
                }
                if (personalize.isNotEmpty()) {
                    item { SectionTitle("个性推荐") }
                    item {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            items(personalize) { radio ->
                                CoverCard(
                                    coverUrl = radio.picUrl,
                                    title = radio.name,
                                    subtitle = radio.desc ?: "${radio.programCount} 个节目",
                                    modifier = Modifier.size(140.dp, 190.dp),
                                    onClick = { onOpenRadioDetail(radio.id) },
                                )
                            }
                        }
                    }
                }
                // 推荐分类：最多展示 3 组，每组一行
                groups.take(3).forEach { group ->
                    item { SectionTitle(group.categoryName) }
                    item {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            items(group.radios) { radio ->
                                CoverCard(
                                    coverUrl = radio.picUrl,
                                    title = radio.name,
                                    subtitle = radio.rcmdtext ?: "${radio.programCount} 个节目",
                                    modifier = Modifier.size(140.dp, 190.dp),
                                    onClick = { onOpenRadioDetail(radio.id) },
                                )
                            }
                        }
                    }
                }
                if (payGift.isNotEmpty()) {
                    item { SectionTitle("付费精品") }
                    item {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            items(payGift) { radio ->
                                CoverCard(
                                    coverUrl = radio.picUrl,
                                    title = radio.name,
                                    subtitle = "${radio.programCount} 个节目",
                                    modifier = Modifier.size(140.dp, 190.dp),
                                    onClick = { onOpenRadioDetail(radio.id) },
                                )
                            }
                        }
                    }
                }
                if (hot.isNotEmpty()) {
                    item { SectionTitle("热门电台") }
                    item {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            items(hot) { radio ->
                                CoverCard(
                                    coverUrl = radio.picUrl,
                                    title = radio.name,
                                    subtitle = radio.rcmdtext ?: "${radio.programCount} 个节目",
                                    modifier = Modifier.size(140.dp, 190.dp),
                                    onClick = { onOpenRadioDetail(radio.id) },
                                )
                            }
                        }
                    }
                }
                if (toplist.isNotEmpty()) {
                    item { SectionTitle("节目榜", action = "全部榜单", onAction = onOpenRanking) }
                    itemsIndexed(toplist) { index, entry ->
                        ProgramRow(index + 1, entry.program) {
                            entry.program.mainSong?.let { song ->
                                Playback.playQueue(listOf(song), 0, explicitContinuous = true)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RadioBannerPager(banners: List<DjBanner>, onClick: (DjBanner) -> Unit) {
    val pagerState = rememberPagerState(pageCount = { banners.size })
    // 自动轮播（4 秒一张）
    LaunchedEffect(banners.size) {
        if (banners.size <= 1) return@LaunchedEffect
        while (true) {
            kotlinx.coroutines.delay(4000)
            val next = (pagerState.currentPage + 1) % banners.size
            runCatching { pagerState.animateScrollToPage(next) }
        }
    }
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        HorizontalPager(state = pagerState, pageSpacing = 12.dp) { page ->
            val banner = banners[page]
            Box(
                Modifier.fillMaxWidth().height(150.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .clickable { onClick(banner) },
            ) {
                AppCover(
                    url = banner.pic,
                    contentDescription = banner.typeTitle,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
                banner.typeTitle?.let {
                    Text(
                        it,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(10.dp)
                            .background(androidx.compose.ui.graphics.Color(0x99000000), RoundedCornerShape(6.dp))
                            .padding(horizontal = 8.dp, vertical = 3.dp),
                    )
                }
            }
        }
        if (banners.size > 1) {
            Row(
                Modifier.fillMaxWidth().padding(top = 6.dp),
                horizontalArrangement = Arrangement.Center,
            ) {
                repeat(banners.size) { i ->
                    Box(
                        Modifier
                            .padding(horizontal = 2.dp)
                            .size(if (i == pagerState.currentPage) 6.dp else 4.dp)
                            .clip(RoundedCornerShape(50))
                            .background(
                                if (i == pagerState.currentPage) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.outlineVariant,
                            ),
                    )
                }
            }
        }
    }
}

@Composable
internal fun CategoryChips(
    categories: List<DjCategory>,
    onClick: (Int, String) -> Unit,
    selectedId: Int? = null,
) {
    // 分类按钮一行显示、横向滚动（R-169）；选中项用主题色，子分类页也复用它
    LazyRow(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(categories) { c ->
            val selected = c.id == selectedId
            androidx.compose.material3.AssistChip(
                onClick = { onClick(c.id, c.name) },
                label = { Text(c.name, style = MaterialTheme.typography.labelMedium) },
                colors = if (selected) {
                    androidx.compose.material3.AssistChipDefaults.assistChipColors(
                        containerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.18f),
                        labelColor = MaterialTheme.colorScheme.primary,
                    )
                } else {
                    androidx.compose.material3.AssistChipDefaults.assistChipColors()
                },
            )
        }
    }
}


@Composable
internal fun ProgramRow(index: Int, program: DjProgramItem, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            "$index",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(end = 10.dp),
        )
        Column(Modifier.weight(1f)) {
            Text(
                program.name,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                program.radio?.name ?: program.mainSong?.name.orEmpty(),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (program.listenerCount > 0) {
            Text(
                "${program.listenerCount}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Box(Modifier.size(6.dp))
        Icon(Icons.Default.PlayArrow, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
    }
}
