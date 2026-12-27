package cn.mmusic.app.ui.search

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import cn.mmusic.app.data.SearchHistory
import cn.mmusic.app.data.api.CloudSearchItem
import cn.mmusic.app.data.api.CookieStore
import cn.mmusic.app.data.api.LyricHit
import cn.mmusic.app.data.api.NeteaseClient
import cn.mmusic.app.data.api.SearchRepository
import cn.mmusic.app.data.model.SearchSong
import cn.mmusic.app.data.model.toTrack
import cn.mmusic.app.ui.components.AppCover
import cn.mmusic.app.ui.components.EmptyBox
import cn.mmusic.app.ui.components.ErrorBox
import cn.mmusic.app.ui.components.HideOnScrollFilterBar
import cn.mmusic.app.ui.components.rememberFilterBarScrollState
import androidx.compose.ui.input.nestedscroll.nestedScroll

private data class SearchTypeOption(val value: Int, val label: String)

private val SEARCH_TYPES = listOf(
    SearchTypeOption(1, "单曲"),
    SearchTypeOption(1018, "综合"),
    SearchTypeOption(10, "专辑"),
    SearchTypeOption(100, "歌手"),
    SearchTypeOption(1000, "歌单"),
    SearchTypeOption(1002, "用户"),
    SearchTypeOption(1004, "MV"),
    SearchTypeOption(1006, "歌词"),
    SearchTypeOption(1009, "电台"),
    SearchTypeOption(1014, "视频"),
    SearchTypeOption(2000, "声音"),
)

@Composable
fun SearchScreen(
    onBack: () -> Unit,
    onPlay: (List<SearchSong>, Int) -> Unit,
    onOpenPlaylist: (Long) -> Unit,
    onOpenAlbum: (Long) -> Unit = {},
    onOpenArtist: (Long) -> Unit = {},
    onOpenRadio: (Long) -> Unit = {},
    onOpenUser: (Long) -> Unit = {},
    onOpenMv: (Long, String, String?, String?) -> Unit = { _, _, _, _ -> },
    onOpenWeb: (String, String) -> Unit = { _, _ -> },
    onPlayProgram: (Long, String) -> Unit = { _, _ -> },
    onOpenVideo: (Long, String, String?) -> Unit = { _, _, _ -> },
) {
    val context = LocalContext.current
    val filterBar = rememberFilterBarScrollState()
    val repo = remember { SearchRepository(NeteaseClient(CookieStore(context))) }

    var keyword by remember { mutableStateOf(SearchState.keyword) }
    var searchType by remember { mutableIntStateOf(1) }
    var items by remember { mutableStateOf<List<CloudSearchItem>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var searched by remember { mutableStateOf("") }
    var hotWords by remember { mutableStateOf<List<String>>(emptyList()) }
    var historyWords by remember { mutableStateOf<List<String>>(SearchHistory.load()) }
    var suggestions by remember { mutableStateOf<List<String>>(emptyList()) }
    var suggestionsVisible by remember { mutableStateOf(false) }
    var lyricHits by remember { mutableStateOf<List<LyricHit>>(emptyList()) }
    var offset by remember { mutableIntStateOf(0) }
    var hasMore by remember { mutableStateOf(true) }
    var loadingMore by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()
    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current

    val typeLabel = SEARCH_TYPES.firstOrNull { it.value == searchType }?.label ?: "单曲"

    LaunchedEffect(Unit) {
        SearchHistory.init(context)
        historyWords = SearchHistory.load()
        runCatching { repo.hotKeywords() }.onSuccess { hotWords = it }
    }

    // 联想词只在单曲搜索时出现
    LaunchedEffect(keyword, searchType) {
        val query = keyword.trim()
        if (query.isEmpty() || searchType != 1) {
            suggestions = emptyList()
            return@LaunchedEffect
        }
        kotlinx.coroutines.delay(250)
        runCatching { repo.suggest(query) }.onSuccess { suggestions = it }
    }

    LaunchedEffect(keyword, searchType) {
        val query = keyword.trim()
        if (query.isEmpty()) {
            items = emptyList()
            lyricHits = emptyList()
            offset = 0
            hasMore = true
            searched = ""
            SearchState.keyword = ""
            SearchState.results = emptyList()
            SearchState.searched = ""
            return@LaunchedEffect
        }
        if (searchType == 1) {
            SearchRepository.cached(query)?.let {
                items = it.map { s -> CloudSearchItem(s.id, s.name, s.artists.mapNotNull { a -> a.name }.joinToString("/"), s.album?.picUrl, formatDuration(s.duration), s) }
                offset = items.size
                hasMore = items.size >= 30
                searched = query
                SearchState.keyword = query
                SearchState.results = it
                SearchState.searched = query
                return@LaunchedEffect
            }
        }
        kotlinx.coroutines.delay(400)
        loading = true
        error = null
        try {
            if (searchType == 1006) {
                val hits = repo.searchByLyric(query)
                lyricHits = hits
                items = hits.map { h ->
                    CloudSearchItem(h.song.id, h.song.name,
                        h.song.artists.mapNotNull { a -> a.name }.joinToString("/"),
                        h.song.album?.picUrl, h.matchedLyric.orEmpty(), h.song)
                }
            } else {
                lyricHits = emptyList()
                items = repo.searchByType(query, searchType)
            }
            searched = query
            if (searchType == 1) {
                SearchState.keyword = query
                SearchState.results = items.mapNotNull { it.song }
                SearchState.searched = query
            }
            offset = items.size
            hasMore = searchType != 1006 && items.size >= 30
            SearchHistory.add(query)
            historyWords = SearchHistory.load()
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            error = e.message ?: "搜索失败"
        } finally {
            loading = false
        }
    }

    LaunchedEffect(listState, keyword, searchType) {
        snapshotFlow { listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1 }
            .collect { last ->
                if (last >= items.size - 4 && hasMore && !loadingMore && !loading && searched.isNotEmpty()) {
                    loadingMore = true
                    try {
                        val more = repo.searchByType(keyword.trim(), searchType, 30, offset)
                        if (more.isNotEmpty()) {
                            items = items + more
                            offset += more.size
                        }
                        hasMore = more.size >= 30
                    } catch (e: kotlinx.coroutines.CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        hasMore = false
                    } finally {
                        loadingMore = false
                    }
                }
            }
    }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = keyword,
                onValueChange = {
                    keyword = it
                    suggestionsVisible = it.isNotBlank()
                },
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                    imeAction = androidx.compose.ui.text.input.ImeAction.Search,
                ),
                keyboardActions = androidx.compose.foundation.text.KeyboardActions(
                    onSearch = {
                        suggestionsVisible = false
                        focusManager.clearFocus()
                    },
                ),
                placeholder = { Text(if (searchType == 1006) "输入一句歌词" else "搜索$typeLabel") },
                singleLine = true,
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                modifier = Modifier.weight(1f).padding(start = 12.dp, end = 8.dp),
            )
        }

        HideOnScrollFilterBar(filterBar) {
            LazyRow(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(SEARCH_TYPES) { t ->
                    FilterChip(
                        selected = searchType == t.value,
                        onClick = {
                            if (searchType != t.value) {
                                searchType = t.value
                                items = emptyList()
                                lyricHits = emptyList()
                                searched = ""
                                suggestionsVisible = false
                            }
                        },
                        label = { Text(t.label, style = MaterialTheme.typography.labelMedium) },
                    )
                }
            }
        }

        val showSuggestions = searchType == 1 && suggestionsVisible && suggestions.isNotEmpty()
        when {
            showSuggestions -> LazyColumn(Modifier.fillMaxSize().nestedScroll(filterBar.nestedScrollConnection)) {
                items(suggestions) { word ->
                    Row(
                        Modifier.fillMaxWidth().clickable {
                            keyword = word
                            suggestionsVisible = false
                            focusManager.clearFocus()
                        }.padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            Icons.Default.Search, contentDescription = null,
                            modifier = Modifier.size(16.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(word, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
            loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(strokeWidth = 3.dp)
            }
            error != null -> ErrorBox("搜索失败：$error")
            searched.isNotEmpty() && items.isEmpty() -> EmptyBox("没有找到「$searched」")
            keyword.isBlank() -> LazyColumn(Modifier.fillMaxSize().nestedScroll(filterBar.nestedScrollConnection)) {
                if (historyWords.isNotEmpty()) {
                    item {
                        Row(
                            Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("搜索历史", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                            TextButton(onClick = {
                                SearchHistory.clear()
                                historyWords = emptyList()
                            }) { Text("清空") }
                        }
                    }
                    item {
                        FlowChips(historyWords) {
                            keyword = it
                            suggestionsVisible = false
                        }
                    }
                }
                if (hotWords.isNotEmpty()) {
                    item {
                        Text(
                            "热搜榜",
                            style = MaterialTheme.typography.titleSmall,
                            modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 4.dp),
                        )
                    }
                    item {
                        FlowChips(hotWords.take(20)) {
                            keyword = it
                            suggestionsVisible = false
                        }
                    }
                }
            }
            else -> LazyColumn(state = listState, modifier = Modifier.fillMaxSize().nestedScroll(filterBar.nestedScrollConnection)) {
                item {
                    Text(
                        "${typeLabel} · ${items.size} 条",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 16.dp, top = 8.dp, bottom = 4.dp),
                    )
                }
                itemsIndexed(items) { index, item ->
                    val songs = items.mapNotNull { it.song }
                    val songIndex = songs.indexOfFirst { it.id == item.song?.id }
                    ResultRow(
                        item = item,
                        matchedLyric = if (searchType == 1006) lyricHits.getOrNull(index)?.matchedLyric else null,
                        onClick = {
                            when {
                                item.song != null && songIndex >= 0 -> onPlay(songs, songIndex)
                                searchType == 10 -> onOpenAlbum(item.id)
                                searchType == 100 -> onOpenArtist(item.id)
                                searchType == 1000 -> onOpenPlaylist(item.id)
                                searchType == 1009 -> onOpenRadio(item.id)
                                searchType == 1002 -> onOpenUser(item.id)
                                searchType == 1004 -> onOpenMv(item.id, item.title, item.cover, item.subtitle)
                                searchType == 1014 -> onOpenVideo(item.id, item.title, item.cover)
                                searchType == 2000 -> onPlayProgram(item.id, item.title)
                                else -> android.widget.Toast.makeText(
                                    context, "该类型暂不支持打开", android.widget.Toast.LENGTH_SHORT,
                                ).show()
                            }
                        },
                    )
                }
                item {
                    Box(Modifier.fillMaxWidth().padding(12.dp), contentAlignment = Alignment.Center) {
                        when {
                            loadingMore -> CircularProgressIndicator(Modifier.padding(4.dp), strokeWidth = 2.dp)
                            !hasMore && items.isNotEmpty() -> Text(
                                "没有更多了",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ResultRow(item: CloudSearchItem, matchedLyric: String?, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AppCover(
            url = item.cover,
            modifier = Modifier.size(46.dp).clip(RoundedCornerShape(6.dp)),
        )
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                item.title, style = MaterialTheme.typography.bodyMedium,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            val sub = matchedLyric?.takeIf { it.isNotBlank() } ?: item.subtitle
            if (sub.isNotBlank()) {
                Text(
                    sub.replace("\n", " / "), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (item.extra.isNotBlank()) {
            Text(
                item.extra, style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun FlowChips(words: List<String>, onClick: (String) -> Unit) {
    androidx.compose.foundation.layout.FlowRow(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        words.forEach { word ->
            androidx.compose.material3.AssistChip(
                onClick = { onClick(word) },
                label = { Text(word, style = MaterialTheme.typography.bodySmall) },
            )
        }
    }
}

private fun formatDuration(ms: Long): String {
    val total = (ms / 1000).coerceAtLeast(0)
    return "%d:%02d".format(total / 60, total % 60)
}

/** 搜索结果转成队列元素，交给播放器 */
fun List<SearchSong>.asQueue(): List<cn.mmusic.app.data.model.Track> = map { it.toTrack() }
