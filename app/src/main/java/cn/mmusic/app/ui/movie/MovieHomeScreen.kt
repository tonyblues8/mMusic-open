package cn.mmusic.app.ui.movie

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.mmusic.app.data.movie.MovieCategory
import cn.mmusic.app.data.movie.MovieHomeSpec
import cn.mmusic.app.data.movie.MovieItem
import cn.mmusic.app.data.movie.MovieRepository
import cn.mmusic.app.ui.movie.MovieCover
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay

private data class HomeSection(
    val category: MovieCategory,
    val items: List<MovieItem>,
    val monthly: List<MovieItem>,
)

private data class MovieHomeData(
    val slides: List<MovieItem>,
    val hot: List<MovieItem>,
    val hotLinks: List<MovieItem>,
    val yugao: List<MovieItem>,
    val sections: List<HomeSection>,
    val newest: List<MovieItem>,
)

@Composable
fun MovieHomeScreen(
    onOpenPlayer: (MovieItem, Int, Long) -> Unit,
    onOpenSearch: () -> Unit,
    onOpenHistory: () -> Unit = {},
    onOpenCategory: (Int) -> Unit = {},
    onOpenFavorites: () -> Unit = {},
    onOpenActors: () -> Unit = {},
) {
    val context = LocalContext.current
    var history by remember { mutableStateOf<cn.mmusic.app.data.movie.MovieHistory?>(null) }
    val repo = remember { MovieRepository() }
    var home by remember { mutableStateOf<MovieHomeData?>(null) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        history = cn.mmusic.app.data.resume.ResumeRepository.movie(context)
        loading = true
        runCatching {
            // 对齐 mxone 手机端模板 (html/index/list1.html + banner/hot/yugao/new)：
            // 轮播 = level 9 最新 8；最新热播 = level 1,5,9 最新 16（手机 CSS 露出前 12）；
            // 副标题 = level 5 最新 6；电影预告 = 电影(1) 最新 16；分类主 16 + 月榜 hits_month 10；
            // 最新影片 = 全站最新 16。
            home = coroutineScope {
                val slides = async {
                    repo.filter(by = "time", limit = MovieHomeSpec.SLIDE_LIMIT, level = MovieHomeSpec.SLIDE_LEVEL)
                        ?.items.orEmpty().take(MovieHomeSpec.SLIDE_LIMIT)
                }
                val hot = async {
                    repo.filter(by = "time", limit = MovieHomeSpec.HOT_FETCH_LIMIT, level = MovieHomeSpec.HOT_LEVELS)
                        ?.items.orEmpty().take(MovieHomeSpec.HOT_SHOW_LIMIT)
                }
                val hotLinks = async {
                    repo.filter(by = "time", limit = MovieHomeSpec.HOT_LINKS_LIMIT, level = MovieHomeSpec.HOT_LINKS_LEVEL)
                        ?.items.orEmpty().take(MovieHomeSpec.HOT_LINKS_LIMIT)
                }
                val yugao = async {
                    repo.filter(tid = MovieHomeSpec.YUGAO_TID, by = "time", limit = MovieHomeSpec.YUGAO_SHOW_LIMIT)
                        ?.items.orEmpty().take(MovieHomeSpec.YUGAO_SHOW_LIMIT)
                }
                val newest = async { repo.list(0, 1, MovieHomeSpec.NEWEST_FETCH_LIMIT).take(MovieHomeSpec.NEWEST_SHOW_LIMIT) }
                val sections = MovieRepository.HOME_CATEGORIES.map { cat ->
                    async {
                        HomeSection(
                            category = cat,
                            items = repo.list(cat.id, 1, MovieHomeSpec.CATEGORY_FETCH_LIMIT)
                                .take(MovieHomeSpec.CATEGORY_SHOW_LIMIT),
                            monthly = repo.filter(tid = cat.id, by = MovieHomeSpec.MONTHLY_SORT, limit = MovieHomeSpec.MONTHLY_LIMIT)
                                ?.items.orEmpty().take(MovieHomeSpec.MONTHLY_LIMIT),
                        )
                    }
                }
                MovieHomeData(
                    slides = slides.await(),
                    hot = hot.await(),
                    hotLinks = hotLinks.await(),
                    yugao = yugao.await(),
                    sections = sections.awaitAll(),
                    newest = newest.await(),
                )
            }
        }.onFailure { error = it.message ?: "加载失败" }
        loading = false
    }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Row(
            Modifier.fillMaxWidth().padding(start = 18.dp, end = 12.dp, top = 16.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("影视", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            androidx.compose.material3.IconButton(onClick = onOpenFavorites, modifier = Modifier.size(40.dp)) {
                Icon(Icons.Default.FavoriteBorder, contentDescription = "我的收藏")
            }
            androidx.compose.material3.IconButton(onClick = onOpenHistory, modifier = Modifier.size(40.dp)) {
                Icon(Icons.Default.History, contentDescription = "观看历史")
            }
            androidx.compose.material3.IconButton(onClick = onOpenActors, modifier = Modifier.size(40.dp)) {
                Icon(Icons.Default.Person, contentDescription = "浏览全部演员")
            }
            androidx.compose.material3.IconButton(onClick = { onOpenCategory(0) }, modifier = Modifier.size(40.dp)) {
                Icon(Icons.Default.Category, contentDescription = "分类浏览")
            }
            androidx.compose.material3.IconButton(onClick = onOpenSearch, modifier = Modifier.size(40.dp)) {
                Icon(Icons.Default.Search, contentDescription = "搜索")
            }
        }
        LazyColumn(
            Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(bottom = 24.dp),
        ) {
        if (loading && home == null) {
            item { Box(Modifier.fillMaxWidth().height(320.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() } }
        } else if (error != null && home == null) {
            item { Text("影视数据加载失败：$error", Modifier.padding(20.dp), color = MaterialTheme.colorScheme.error) }
        } else {
            val h = home
            if (h != null) {
                history?.let { h ->
                    item { ContinueCard(h) { onOpenPlayer(h.item, h.episodeIndex, h.positionMs) } }
                }
                if (h.slides.isNotEmpty()) {
                    item { MovieHero(h.slides) { item -> onOpenPlayer(item, 0, -1L) } }
                }

                item { SectionHeader("最新热播", "更多 >") { onOpenCategory(0) } }
                if (h.hotLinks.isNotEmpty()) {
                    item { HotLinks(h.hotLinks, { m -> onOpenPlayer(m, 0, -1L) }) }
                }
                item { PosterGrid(h.hot.take(MovieHomeSpec.HOT_SHOW_LIMIT), { m -> onOpenPlayer(m, 0, -1L) }, columns = 3, imageHeight = 160.dp) }

                if (h.yugao.isNotEmpty()) {
                    item { Spacer(Modifier.height(6.dp)); SectionHeader("电影预告", "更多 >") { onOpenCategory(1) } }
                    item { PosterRail(h.yugao.take(MovieHomeSpec.YUGAO_SHOW_LIMIT), { m -> onOpenPlayer(m, 0, -1L) }) }
                }

                h.sections.forEach { section ->
                    if (section.items.isNotEmpty()) {
                        item { Spacer(Modifier.height(4.dp)); SectionHeader(section.category.name, "更多 >") { onOpenCategory(section.category.id) } }
                        item { PosterGrid(section.items.take(MovieHomeSpec.CATEGORY_SHOW_LIMIT), { m -> onOpenPlayer(m, 0, -1L) }, columns = 2, imageHeight = 240.dp) }
                    }
                    if (section.monthly.isNotEmpty()) {
                        item { SectionHeader("${section.category.name}•月榜", "更多 >") { onOpenCategory(section.category.id) } }
                        item { MonthlyRank(section.monthly.take(MovieHomeSpec.MONTHLY_LIMIT), { m -> onOpenPlayer(m, 0, -1L) }) }
                    }
                }

                if (h.newest.isNotEmpty()) {
                    item { Spacer(Modifier.height(8.dp)); SectionHeader("最新影片", "更多 >") { onOpenCategory(0) } }
                    item { PosterRail(h.newest.take(MovieHomeSpec.NEWEST_SHOW_LIMIT), { m -> onOpenPlayer(m, 0, -1L) }) }
                }
            }
        }
        }
    }
}

@Composable
private fun MovieHero(items: List<MovieItem>, onClick: (MovieItem) -> Unit) {
    val state = rememberPagerState(pageCount = { items.size.coerceAtLeast(1) })
    LaunchedEffect(items.size) {
        if (items.size <= 1) return@LaunchedEffect
        while (true) {
            delay(4500)
            if (!state.isScrollInProgress) state.animateScrollToPage((state.currentPage + 1) % items.size)
        }
    }
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        HorizontalPager(state = state, pageSpacing = 10.dp) { page ->
            val item = items[page % items.size]
            Box(
                Modifier.fillMaxWidth().height(190.dp).clip(RoundedCornerShape(16.dp))
                    .clickable { onClick(item) },
            ) {
                MovieCover(item.pic, contentDescription = item.name, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                Box(
                    Modifier.fillMaxSize().background(
                        Brush.verticalGradient(listOf(Color.Transparent, Color(0xCC000000))),
                    ),
                )
                Column(Modifier.align(Alignment.BottomStart).padding(16.dp)) {
                    Text(item.name, color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        listOf(item.year, item.clazz, item.remarks).filter { it.isNotBlank() }.joinToString(" · "),
                        color = Color.White.copy(alpha = 0.82f), fontSize = 12.sp,
                    )
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.Center, modifier = Modifier.fillMaxWidth()) {
            repeat(items.size) { i ->
                Box(
                    Modifier.padding(horizontal = 2.dp).size(if (i == state.currentPage) 14.dp else 5.dp, 5.dp)
                        .background(if (i == state.currentPage) MaterialTheme.colorScheme.secondary else Color.Gray.copy(alpha = 0.5f), RoundedCornerShape(3.dp)),
                )
            }
        }
    }
}

@Composable
private fun ContinueCard(h: cn.mmusic.app.data.movie.MovieHistory, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f), RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MovieCover(h.item.pic, contentDescription = h.item.name, modifier = Modifier.size(54.dp, 76.dp).clip(RoundedCornerShape(8.dp)), contentScale = ContentScale.Crop)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text("继续观看 · 第${h.episodeIndex + 1}集", fontSize = 12.sp, color = MaterialTheme.colorScheme.secondary, fontWeight = FontWeight.SemiBold)
            Text(h.item.name, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("上次看到 ${formatDuration(h.positionMs)}", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text("›", fontSize = 22.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

private fun formatDuration(ms: Long): String {
    val total = (ms / 1000).coerceAtLeast(0)
    return "%02d:%02d".format(total / 60, total % 60)
}

@Composable
private fun SectionHeader(title: String, more: String, onClick: () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().padding(start = 18.dp, end = 18.dp, top = 16.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(3.dp, 16.dp).background(MaterialTheme.colorScheme.secondary, RoundedCornerShape(2.dp)))
        Spacer(Modifier.width(8.dp))
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
        Text(more, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.clickable(onClick = onClick))
    }
}

@Composable
private fun HotLinks(items: List<MovieItem>, onClick: (MovieItem) -> Unit) {
    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        items(items, key = { it.id }) { item ->
            Text(
                item.name,
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.clickable { onClick(item) },
            )
        }
    }
}

@Composable
private fun MonthlyRank(items: List<MovieItem>, onClick: (MovieItem) -> Unit) {
    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        itemsIndexed(items, key = { _, item -> item.id }) { index, item ->
            Box(Modifier.width(112.dp)) {
                MoviePosterCard(
                    item = item,
                    modifier = Modifier.fillMaxWidth(),
                    imageHeight = 160.dp,
                    onClick = { onClick(item) },
                )
                Text(
                    "${index + 1}",
                    color = Color.White,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .background(Color.Black.copy(alpha = 0.68f), RoundedCornerShape(4.dp))
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                )
            }
        }
    }
}

@Composable
private fun PosterGrid(items: List<MovieItem>, onClick: (MovieItem) -> Unit, columns: Int, imageHeight: androidx.compose.ui.unit.Dp) {
    Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        items.chunked(columns).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEach { item ->
                    PosterCard(item, Modifier.weight(1f), onClick, imageHeight)
                }
                repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun PosterRail(items: List<MovieItem>, onClick: (MovieItem) -> Unit) {
    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        items(items, key = { it.id }) { item ->
            PosterCard(item, Modifier.width(112.dp), onClick, 160.dp)
        }
    }
}

@Composable
private fun PosterCard(item: MovieItem, modifier: Modifier, onClick: (MovieItem) -> Unit, imageHeight: androidx.compose.ui.unit.Dp = 160.dp) {
    MoviePosterCard(item, modifier, imageHeight) { onClick(item) }
}
