package cn.mmusic.app.ui.radio

import cn.mmusic.app.ui.components.RefreshContainer

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import cn.mmusic.app.ui.components.AppCover
import cn.mmusic.app.ui.components.LoadingBox
import cn.mmusic.app.ui.components.AppTopBar
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import cn.mmusic.app.data.api.CookieStore
import cn.mmusic.app.data.api.DjProgramTopEntry
import cn.mmusic.app.data.api.DjUserTopEntry
import cn.mmusic.app.data.api.NeteaseClient
import cn.mmusic.app.data.api.RadioItem
import cn.mmusic.app.data.api.RadioRepository
import cn.mmusic.app.player.Playback
import cn.mmusic.app.ui.components.CoverCard
import kotlinx.coroutines.launch
import cn.mmusic.app.ui.components.HideOnScrollFilterBar
import cn.mmusic.app.ui.components.rememberFilterBarScrollState
import androidx.compose.ui.input.nestedscroll.nestedScroll

/** 电台榜单：节目榜 / 24 小时节目榜 / 主播榜 / 电台榜（R-146） */
@Composable
fun RadioRankingScreen(
    onBack: () -> Unit,
    onOpenRadio: (Long) -> Unit,
    onOpenUser: (Long, String) -> Unit = { _, _ -> },
) {
    val context = LocalContext.current
    val filterBar = rememberFilterBarScrollState()
    val repo = remember { RadioRepository(NeteaseClient(CookieStore(context))) }
    val tabs = listOf("节目榜", "24小时节目榜", "热门主播", "新人主播", "热门电台", "新晋电台")
    var tab by remember { mutableIntStateOf(0) }
    var programs by remember { mutableStateOf<List<DjProgramTopEntry>>(emptyList()) }
    var djs by remember { mutableStateOf<List<DjUserTopEntry>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var refreshing by remember { mutableStateOf(false) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val staticListState = androidx.compose.foundation.lazy.rememberLazyListState()
    val radioListState = androidx.compose.foundation.lazy.rememberLazyListState()

    val radioFetch: suspend (Int, Int) -> Pair<List<RadioItem>, Boolean> = remember(tab, repo) {
        { offset, limit ->
            val type = if (tab == 4) "hot" else "new"
            val page = repo.radioToplist(type, limit, offset)
            page to (page.size >= limit)
        }
    }
    val radioPaged = remember(radioFetch) { cn.mmusic.app.ui.components.PagedListState(30, radioFetch) }

    suspend fun loadTab(t: Int) {
        when (t) {
            0 -> programs = repo.programToplist(30)
            1 -> programs = repo.programToplistHours(30)
            2 -> { djs = repo.djToplist("popular", 30); programs = emptyList() }
            3 -> { djs = repo.djToplist("newcomer", 30); programs = emptyList() }
        }
    }

    LaunchedEffect(tab) {
        loading = true
        if (tab >= 4) radioPaged.initialLoad() else loadTab(tab)
        loading = false
    }

    Column(Modifier.fillMaxSize()) {
        AppTopBar(title = "电台榜单", onBack = onBack)
        HideOnScrollFilterBar(filterBar) {
            ScrollableTabRow(selectedTabIndex = tab, edgePadding = 8.dp) {
                tabs.forEachIndexed { index, title ->
                    Tab(selected = tab == index, onClick = { tab = index }, text = { Text(title, style = MaterialTheme.typography.labelMedium) })
                }
            }
        }
        if (loading) {
            LoadingBox()
            return@Column
        }
        if (tab >= 4) {
            cn.mmusic.app.ui.components.PagedListContainer(
                state = radioPaged,
                listState = radioListState,
                modifier = Modifier.nestedScroll(filterBar.nestedScrollConnection),
                indexScale = 3,
                resetKey = tab,
                contentPadding = PaddingValues(bottom = 24.dp),
                emptyText = "暂无电台",
            ) {
                items(radioPaged.items.chunked(3)) { row ->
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
        } else {
            RefreshContainer(
                isRefreshing = refreshing,
                onRefresh = {
                    refreshing = true
                    scope.launch { loadTab(tab); refreshing = false }
                },
                modifier = Modifier.fillMaxSize().nestedScroll(filterBar.nestedScrollConnection),
            ) {
                LazyColumn(
                    state = staticListState,
                    contentPadding = PaddingValues(bottom = 24.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    when (tab) {
                        0, 1 -> itemsIndexed(programs) { index, entry ->
                            ProgramRow(entry.rank.takeIf { it > 0 } ?: (index + 1), entry.program) {
                                entry.program.mainSong?.let { Playback.playQueue(listOf(it), 0, explicitContinuous = true) }
                            }
                        }
                        else -> itemsIndexed(djs) { index, dj ->
                            DjUserRow(dj.rank.takeIf { it > 0 } ?: (index + 1), dj) {
                                onOpenUser(dj.id, dj.nickName)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DjUserRow(rank: Int, dj: DjUserTopEntry, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            "$rank",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(end = 10.dp),
        )
        AppCover(
            url = dj.avatarUrl,
            contentDescription = dj.nickName,
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(40.dp).clip(CircleShape),
        )
        Column(Modifier.weight(1f).padding(start = 10.dp)) {
            Text(dj.nickName, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            dj.mainAuthDesc?.takeIf { it.isNotBlank() }?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (dj.score > 0) {
            Text(
                "${dj.score}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
