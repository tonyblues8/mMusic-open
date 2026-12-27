package cn.mmusic.app.ui.home

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import cn.mmusic.app.data.api.CookieStore
import cn.mmusic.app.data.api.DiscoverRepository
import cn.mmusic.app.data.api.HomeExtrasRepository
import cn.mmusic.app.data.api.NeteaseClient
import cn.mmusic.app.data.api.ProgramItem
import cn.mmusic.app.data.api.ProgramRepository
import cn.mmusic.app.data.api.RecommendedMv
import cn.mmusic.app.data.api.RecommendRepository
import cn.mmusic.app.data.model.NewsongItem
import cn.mmusic.app.data.model.Track
import cn.mmusic.app.ui.components.AppCover
import cn.mmusic.app.ui.components.AppTopBar
import cn.mmusic.app.ui.components.HideOnScrollFilterBar
import cn.mmusic.app.ui.components.PagedListContainer
import cn.mmusic.app.ui.components.PagedListState
import cn.mmusic.app.ui.components.rememberFilterBarScrollState

/** 推荐页一行（五种推荐归一成同一行模型，便于共用分页容器） */
private data class RecRow(
    val id: Long,
    val title: String,
    val subtitle: String,
    val cover: String?,
    val kind: Int,
    val song: Track? = null,
    val mv: cn.mmusic.app.data.model.MvItem? = null,
)

private const val TAB_PROGRAM = 0
private const val TAB_MV = 1
private const val TAB_PLAYLIST = 2
private const val TAB_NEWSONG = 3
private const val TAB_RADIO = 4

/**
 * 相关推荐（R-219）：首页「相关推荐 → 更多」进入。
 * 头部 5 个 tab：推荐节目 / 推荐MV / 推荐歌单 / 推荐新音乐 / 推荐电台。
 * 推荐节目支持 offset 分页；其余接口不支持 offset，一次取完（下拉刷新重取，上拉显示「没有更多了」）。
 */
@Composable
fun RecommendScreen(
    onBack: () -> Unit,
    onOpenMv: (Long, String, String?, String?, List<cn.mmusic.app.data.model.MvItem>, Int) -> Unit = { _, _, _, _, _, _ -> },
    onOpenPlaylist: (Long) -> Unit,
    onPlayQueue: (List<Track>, Int) -> Unit,
) {
    val context = LocalContext.current
    val filterBar = rememberFilterBarScrollState()
    val programRepo = remember { ProgramRepository(NeteaseClient(CookieStore(context))) }
    val discoverRepo = remember { DiscoverRepository(NeteaseClient(CookieStore(context))) }
    val extrasRepo = remember { HomeExtrasRepository(NeteaseClient(CookieStore(context))) }
    val recommendRepo = remember { RecommendRepository(NeteaseClient(CookieStore(context))) }
    val listState = rememberLazyListState()

    var tab by remember { androidx.compose.runtime.mutableIntStateOf(TAB_PROGRAM) }

    // fetch 在调用时读取 tab，避免切换 tab 重建 PagedListState（L-82）
    val paged = remember {
        PagedListState<RecRow>(20) { offset, limit ->
            when (tab) {
                TAB_PROGRAM -> {
                    programRepo.recommend(limit, offset).map { p ->
                        RecRow(
                            id = p.id,
                            title = p.name,
                            subtitle = p.dj?.nickname ?: "播客节目",
                            cover = p.coverUrl ?: p.mainSong?.al?.picUrl,
                            kind = TAB_PROGRAM,
                            song = p.mainSong,
                        )
                    } to (true)
                }

                TAB_MV -> if (offset > 0) emptyList<RecRow>() to false else
                    recommendRepo.personalizedMvs().map { it.toRow() } to false

                TAB_PLAYLIST -> if (offset > 0) emptyList<RecRow>() to false else
                    discoverRepo.personalized(limit = 30).map {
                        RecRow(
                            id = it.id,
                            title = it.name,
                            subtitle = "歌单 · ${it.playCount.playText()}",
                            cover = it.picUrl,
                            kind = TAB_PLAYLIST,
                        )
                    } to false

                TAB_NEWSONG -> if (offset > 0) emptyList<RecRow>() to false else
                    discoverRepo.newSongs(limit = 30).map { it.toRow() } to false

                else -> if (offset > 0) emptyList<RecRow>() to false else
                    recommendRepo.personalizedDjPrograms().map { p ->
                        RecRow(
                            id = p.id,
                            title = p.name,
                            subtitle = p.copywriter ?: p.program?.dj?.nickname ?: "推荐电台",
                            cover = p.picUrl ?: p.program?.mainSong?.al?.picUrl,
                            kind = TAB_RADIO,
                            song = p.program?.mainSong,
                        )
                    } to false
            }
        }
    }

    LaunchedEffect(tab) { paged.initialLoad() }

    Column(Modifier.fillMaxSize()) {
        AppTopBar(title = "相关推荐", onBack = onBack)
        HideOnScrollFilterBar(filterBar) {
            LazyRow(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val tabs = listOf("推荐节目", "推荐MV", "推荐歌单", "推荐新音乐", "推荐电台")
                items(tabs.size) { i ->
                    FilterChip(
                        selected = tab == i,
                        onClick = { tab = i },
                        label = { Text(tabs[i]) },
                    )
                }
            }
        }
        PagedListContainer(
            state = paged,
            listState = listState,
            modifier = Modifier.nestedScroll(filterBar.nestedScrollConnection),
            contentPadding = PaddingValues(16.dp),
            emptyText = "暂无推荐内容",
        ) {
            items(paged.items.size) { index ->
                val row = paged.items[index]
                RecRowItem(
                    row = row,
                    onClick = {
                        when (row.kind) {
                            TAB_MV -> {
                                // 整个 tab 的 MV 一起带过去，支持上下滑切换
                                val items = paged.items.mapNotNull { it.mv }
                                val idx = paged.items.indexOfFirst { it === row }.coerceAtLeast(0)
                                onOpenMv(row.id, row.title, row.cover, row.subtitle, items, idx)
                            }
                            TAB_PLAYLIST -> onOpenPlaylist(row.id)
                            else -> {
                                // 节目/新音乐/电台：整个分类生成播放队列，点击的项作为起点
                                val tracks = paged.items.mapNotNull { it.song }
                                val idx = paged.items.takeWhile { it !== row }.count { it.song != null }
                                if (tracks.isNotEmpty()) onPlayQueue(tracks, idx.coerceIn(0, tracks.lastIndex))
                            }
                        }
                    },
                )
            }
        }
    }
}

@Composable
private fun RecRowItem(row: RecRow, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        AppCover(
            url = row.cover,
            contentDescription = row.title,
            modifier = Modifier.size(52.dp).clip(RoundedCornerShape(8.dp)),
        )
        Column(Modifier.weight(1f)) {
            Text(
                row.title,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                row.subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

private fun RecommendedMv.toRow() = RecRow(
    id = id,
    title = name,
    subtitle = "MV · ${artistName.orEmpty()}",
    cover = picUrl,
    kind = TAB_MV,
    mv = cn.mmusic.app.data.model.MvItem(
        id = id,
        name = name,
        cover = picUrl,
        artistName = artistName,
        playCount = playCount,
        duration = duration,
    ),
)

private fun NewsongItem.toRow() = RecRow(
    id = song?.id ?: id,
    title = song?.name ?: name,
    subtitle = song?.artistsText ?: "新音乐",
    cover = song?.al?.picUrl ?: picUrl,
    kind = TAB_NEWSONG,
    song = song,
)

private fun Long.playText(): String = when {
    this >= 100_000_000 -> "%.1f亿".format(this / 100_000_000.0)
    this >= 10_000 -> "%.1f万".format(this / 10_000.0)
    else -> toString()
}
