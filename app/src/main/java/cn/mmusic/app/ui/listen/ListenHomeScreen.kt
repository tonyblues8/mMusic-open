package cn.mmusic.app.ui.listen

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Podcasts
import androidx.compose.material.icons.filled.Radio
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import cn.mmusic.app.data.ximalaya.listen.ListenAlbum
import cn.mmusic.app.data.ximalaya.listen.ListenApi
import cn.mmusic.app.data.ximalaya.listen.ListenFavoritesStore
import cn.mmusic.app.data.ximalaya.listen.ListenHistoryStore
import cn.mmusic.app.data.ximalaya.listen.ListenHomeBanner
import cn.mmusic.app.data.ximalaya.listen.ListenHomeCard
import cn.mmusic.app.data.ximalaya.listen.ListenHomeSection
import cn.mmusic.app.ui.components.AppCover
import cn.mmusic.app.ui.components.EmptyBox
import cn.mmusic.app.ui.components.ErrorBox
import cn.mmusic.app.ui.components.LoadingBox
import cn.mmusic.app.ui.components.RefreshContainer
import cn.mmusic.app.ui.components.SectionTitle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private data class ListenHomeData(
    val banners: List<ListenHomeBanner> = emptyList(),
    val cards: List<ListenHomeCard> = emptyList(),
    val newAlbums: List<ListenAlbum> = emptyList(),
    val rankSections: List<ListenHomeSection> = emptyList(),
)

/** R-470：听书起始主界面。数据来自 m.ximalaya.com 首页实际调用的 feed 接口；
 *  分类/频道移到顶部图标，不再占用页面内的 Tab 行。 */
@Composable
fun ListenHomeScreen(
    onOpenAlbum: (Long) -> Unit,
    onOpenCategory: () -> Unit,
    onOpenCategoryAt: (Int, String) -> Unit,
    onOpenNewAlbums: () -> Unit,
    onOpenChannels: () -> Unit,
    onOpenSearch: () -> Unit,
    onOpenRank: () -> Unit,
    onOpenLibrary: () -> Unit,
    onOpenPlayer: () -> Unit,
    onOpenGlobalRadio: () -> Unit,
) {
    val api = remember { ListenApi() }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val history by ListenHistoryStore.entries.collectAsState()
    var home by remember { mutableStateOf<ListenHomeData?>(null) }
    var loading by remember { mutableStateOf(true) }
    var refreshing by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var reloadKey by remember { mutableIntStateOf(0) }

    LaunchedEffect(Unit) {
        ListenHistoryStore.init(context)
        ListenFavoritesStore.init(context)
    }

    LaunchedEffect(reloadKey) {
        val existingHome = home
        loading = true
        error = null
        try {
            val loaded = coroutineScope {
                val bannersDeferred = async { apiResult { api.homeBanners() } }
                val cardsDeferred = async { apiResult { api.homeRecommendCards() } }
                val newDeferred = async { apiResult { api.newAlbums(1, 6, 1) } }
                val rankDeferred = async { apiResult { api.homeRankSections() } }
                val banners = bannersDeferred.await()
                val cards = cardsDeferred.await()
                val newAlbums = newDeferred.await()
                val ranks = rankDeferred.await()
                val allFailed = listOf(banners, cards, newAlbums, ranks).all { it.isFailure }
                if (allFailed) {
                    error = listOf(banners, cards, newAlbums, ranks)
                        .firstNotNullOfOrNull { it.exceptionOrNull()?.message }
                        ?: "听书首页加载失败"
                }
                ListenHomeData(
                    banners = banners.getOrDefault(emptyList()),
                    cards = cards.getOrDefault(emptyList()),
                    newAlbums = newAlbums.getOrDefault(cn.mmusic.app.data.ximalaya.listen.ListenAlbumPage(emptyList(), false)).albums,
                    rankSections = ranks.getOrDefault(emptyList()),
                )
            }
            val empty = loaded.banners.isEmpty() && loaded.cards.isEmpty() &&
                loaded.newAlbums.isEmpty() && loaded.rankSections.isEmpty()
            if (empty) {
                if (error == null) error = "暂无听书推荐内容"
                if (existingHome == null) home = null
            } else {
                home = loaded
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            error = e.message ?: "听书首页加载失败"
            if (existingHome == null) home = null
        }
        loading = false
        refreshing = false
    }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        ListenHomeTopBar(
            onOpenCategory = onOpenCategory,
            onOpenChannels = onOpenChannels,
            onOpenSearch = onOpenSearch,
            onOpenRank = onOpenRank,
            onOpenLibrary = onOpenLibrary,
            onOpenGlobalRadio = onOpenGlobalRadio,
        )

        RefreshContainer(
            isRefreshing = refreshing,
            onRefresh = {
                if (!loading) {
                    refreshing = true
                    reloadKey++
                }
            },
            modifier = Modifier.weight(1f).fillMaxWidth(),
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
            history.firstOrNull()?.takeIf { it.albumId > 0 }?.let { latest ->
                item(key = "continue-${latest.trackId}") {
                    ListenContinueCard(
                        entry = latest,
                        onClick = {
                            scope.launch {
                                val ok = try {
                                    startListenHistory(api, latest)
                                } catch (e: Exception) {
                                    false
                                }
                                if (ok) {
                                    onOpenPlayer()
                                } else {
                                    android.widget.Toast.makeText(
                                        context,
                                        "这个章节暂时无法继续，请到专辑重选",
                                        android.widget.Toast.LENGTH_SHORT,
                                    ).show()
                                    onOpenAlbum(latest.albumId)
                                }
                            }
                        },
                    )
                }
            }

            val loaded = home
            when {
                loaded == null && loading -> item(key = "loading") {
                    Box(Modifier.fillMaxWidth().height(280.dp)) { LoadingBox(Modifier.fillMaxSize()) }
                }
                loaded == null && error != null -> item(key = "error") {
                    Box(Modifier.fillMaxWidth().height(280.dp)) {
                        ErrorBox(text = "听书首页加载失败：$error", modifier = Modifier.fillMaxSize(), onRetry = { reloadKey++ })
                    }
                }
                loaded == null -> item(key = "empty") {
                    Box(Modifier.fillMaxWidth().height(280.dp)) { EmptyBox("暂无听书内容", Modifier.fillMaxSize()) }
                }
                else -> {
                    if (loaded.banners.isNotEmpty()) {
                        item(key = "banners") {
                            ListenBannerPager(banners = loaded.banners, onOpenAlbum = onOpenAlbum)
                        }
                    }
                    loaded.cards.forEachIndexed { index, card ->
                        item(key = "card-$index") {
                            ListenHomeSectionRow(
                                title = card.title,
                                albums = card.albums,
                                onOpenAlbum = onOpenAlbum,
                                onMore = {
                                    if (card.categoryId > 0 || card.categoryCode.isNotBlank()) {
                                        onOpenCategoryAt(card.categoryId, card.categoryCode)
                                    } else {
                                        onOpenCategory()
                                    }
                                },
                            )
                        }
                    }
                    if (loaded.newAlbums.isNotEmpty()) {
                        item(key = "new-albums") {
                            ListenHomeSectionRow(
                                title = "新人必听",
                                albums = loaded.newAlbums,
                                onOpenAlbum = onOpenAlbum,
                                onMore = onOpenNewAlbums,
                            )
                        }
                    }
                    loaded.rankSections.forEachIndexed { index, section ->
                        item(key = "rank-$index") {
                            ListenHomeSectionRow(
                                title = section.title,
                                albums = section.albums,
                                onOpenAlbum = onOpenAlbum,
                                onMore = {
                                    if (section.categoryCode.isNotBlank()) {
                                        onOpenCategoryAt(0, section.categoryCode)
                                    } else {
                                        onOpenCategory()
                                    }
                                },
                            )
                        }
                    }
                }
            }
            }
        }
    }
}

private suspend fun <T> apiResult(block: suspend () -> T): Result<T> = try {
    Result.success(block())
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    Result.failure(e)
}

@Composable
private fun ListenHomeTopBar(
    onOpenCategory: () -> Unit,
    onOpenChannels: () -> Unit,
    onOpenSearch: () -> Unit,
    onOpenRank: () -> Unit,
    onOpenLibrary: () -> Unit,
    onOpenGlobalRadio: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().padding(start = 18.dp, end = 2.dp, top = 10.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            "听书",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.weight(1f),
        )
        // 全球电台入口（R-515）：放在听书页顶部，点击进入独立的 Radio Browser 电台。
        IconButton(onClick = onOpenGlobalRadio, modifier = Modifier.size(40.dp)) {
            Icon(Icons.Default.Radio, contentDescription = "电台")
        }
        IconButton(onClick = onOpenCategory, modifier = Modifier.size(40.dp)) {
            Icon(Icons.Default.Category, contentDescription = "分类")
        }
        IconButton(onClick = onOpenChannels, modifier = Modifier.size(40.dp)) {
            Icon(Icons.Default.Podcasts, contentDescription = "频道")
        }
        IconButton(onClick = onOpenSearch, modifier = Modifier.size(40.dp)) {
            Icon(Icons.Default.Search, contentDescription = "搜索听书")
        }
        IconButton(onClick = onOpenRank, modifier = Modifier.size(40.dp)) {
            Icon(Icons.Default.EmojiEvents, contentDescription = "排行榜")
        }
        IconButton(onClick = onOpenLibrary, modifier = Modifier.size(40.dp)) {
            Icon(Icons.Default.FavoriteBorder, contentDescription = "收藏")
        }
    }
}

@Composable
private fun ListenBannerPager(
    banners: List<ListenHomeBanner>,
    onOpenAlbum: (Long) -> Unit,
) {
    val pagerState = rememberPagerState(pageCount = { banners.size })
    val uriHandler = LocalUriHandler.current
    LaunchedEffect(banners.size) {
        if (banners.size <= 1) return@LaunchedEffect
        while (true) {
            delay(4500)
            pagerState.animateScrollToPage((pagerState.currentPage + 1) % banners.size)
        }
    }
    Column(Modifier.fillMaxWidth().padding(top = 6.dp)) {
        HorizontalPager(
            state = pagerState,
            pageSpacing = 10.dp,
            modifier = Modifier.fillMaxWidth().height(150.dp).padding(horizontal = 12.dp),
        ) { page ->
            val banner = banners[page]
            Box(
                Modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(14.dp))
                    .clickable {
                        if (banner.albumId > 0) {
                            onOpenAlbum(banner.albumId)
                        } else if (banner.externalUrl.isNotBlank()) {
                            runCatching { uriHandler.openUri(banner.externalUrl) }
                        }
                    },
            ) {
                AppCover(
                    url = banner.image,
                    contentDescription = banner.title,
                    modifier = Modifier.fillMaxSize(),
                )
                if (banner.title.isNotBlank()) {
                    Text(
                        banner.title,
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .fillMaxWidth()
                            .background(Color(0x99000000))
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                    )
                }
            }
        }
        if (banners.size > 1) {
            Row(
                Modifier.fillMaxWidth().padding(top = 5.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                banners.indices.forEach { index ->
                    Box(
                        Modifier
                            .padding(horizontal = 2.dp)
                            .size(if (index == pagerState.currentPage) 7.dp else 5.dp)
                            .clip(CircleShape)
                            .background(
                                if (index == pagerState.currentPage) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f),
                            ),
                    )
                }
            }
        }
    }
}

@Composable
private fun ListenHomeSectionRow(
    title: String,
    albums: List<ListenAlbum>,
    onOpenAlbum: (Long) -> Unit,
    onMore: () -> Unit,
) {
    // 防止接口偶发重复专辑/同标题区块导致 Lazy key 冲突；每行最多显示 8 张，避免长首页一次性压太多图片。
    val visibleAlbums = albums.uniqueAlbums().take(8)
    if (visibleAlbums.isEmpty()) return
    Column(Modifier.fillMaxWidth()) {
        SectionTitle(
            title = title.ifBlank { "推荐" },
            action = "更多",
            onAction = onMore,
        )
        LazyRow(
            contentPadding = PaddingValues(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(visibleAlbums, key = { it.id }) { album ->
                Box(Modifier.width(118.dp)) {
                    ListenAlbumCard(album = album, onClick = { onOpenAlbum(album.id) })
                }
            }
        }
    }
}
