package cn.mmusic.app.ui.radio.global

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import cn.mmusic.app.data.model.isRadio
import cn.mmusic.app.data.radio.RadioBrowserClient
import cn.mmusic.app.data.radio.RadioSearchHistoryStore
import cn.mmusic.app.data.radio.RadioSearchParams
import cn.mmusic.app.data.radio.RadioStation
import cn.mmusic.app.player.Playback
import cn.mmusic.app.ui.components.AppTopBar
import cn.mmusic.app.ui.components.EmptyBox
import cn.mmusic.app.ui.components.ErrorBox
import cn.mmusic.app.ui.components.LoadingBox
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val PAGE_SIZE = 50

private val RADIO_QUICK_FILTERS = listOf(
    "" to "全部",
    "music" to "音乐",
    "news" to "新闻",
    "talk" to "脱口秀",
    "sport" to "体育",
)

private val RADIO_POPULAR_SEARCHES = listOf(
    "Jazz", "Rock", "Pop", "Classical", "News", "Talk",
    "Electronic", "Hip Hop", "Country", "Blues",
)

/** 全球电台搜索（R-514）：中文输入、标签快筛、历史词、热门词、上拉加载更多。 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GlobalRadioSearchScreen(
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current
    val history by RadioSearchHistoryStore.queries.collectAsState()
    val playback by Playback.state.collectAsState()
    var keyword by remember { mutableStateOf("") }
    var activeTag by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<RadioStation>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var hasSearched by remember { mutableStateOf(false) }
    var hasMore by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) { RadioSearchHistoryStore.init(context) }

    suspend fun submit(append: Boolean) {
        val query = keyword.trim()
        if (query.isBlank() && activeTag.isBlank()) {
            results = emptyList()
            hasSearched = false
            hasMore = false
            error = null
            return
        }
        loading = true
        hasSearched = true
        error = null
        if (!append) results = emptyList()
        val offset = if (append) results.size else 0
        runCatching {
            RadioBrowserClient.search(
                RadioSearchParams(
                    name = query.takeIf { it.isNotBlank() },
                    tag = activeTag.takeIf { it.isNotBlank() },
                    order = "random",
                    limit = PAGE_SIZE,
                    offset = offset,
                ),
            )
        }.onSuccess { batch ->
            if (!append) {
                results = batch.distinctBy { it.stationUuid }
                if (query.isNotBlank()) RadioSearchHistoryStore.add(context, query)
            } else {
                results = (results + batch).distinctBy { it.stationUuid }
            }
            hasMore = batch.size >= PAGE_SIZE
        }.onFailure {
            error = it.message ?: "搜索失败"
            if (!append) {
                results = emptyList()
                hasMore = false
            }
        }
        loading = false
    }

    // 输入停顿 350ms 自动搜索；中文输入法提交后也会立刻触发一次。
    LaunchedEffect(keyword, activeTag) {
        delay(350)
        submit(append = false)
    }

    Column(Modifier.fillMaxSize()) {
        AppTopBar(title = "搜索电台", onBack = onBack)
        OutlinedTextField(
            value = keyword,
            onValueChange = { keyword = it },
            placeholder = { Text("搜索电台名、地区（支持中文）") },
            singleLine = true,
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
            trailingIcon = {
                if (keyword.isNotBlank()) {
                    IconButton(onClick = { keyword = ""; focusManager.clearFocus() }) {
                        Icon(Icons.Default.Search, contentDescription = "清空搜索")
                    }
                }
            },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = {
                focusManager.clearFocus()
                scope.launch { submit(append = false) }
            }),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
        )
        FlowRow(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            RADIO_QUICK_FILTERS.forEach { (tag, label) ->
                FilterChip(
                    selected = activeTag == tag,
                    onClick = { activeTag = tag },
                    label = { Text(label) },
                )
            }
        }

        if (keyword.isBlank() && activeTag.isBlank()) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 24.dp),
            ) {
                if (history.isNotEmpty()) {
                    item(key = "history-title") {
                        Row(
                            Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 12.dp),
                            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                        ) {
                            Text("搜索历史", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                            TextButton(onClick = { RadioSearchHistoryStore.clear(context) }) { Text("清除") }
                        }
                    }
                    item(key = "history") {
                        FlowRow(
                            Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            history.forEach { q ->
                                FilterChip(selected = false, onClick = { keyword = q }, label = { Text(q) })
                            }
                        }
                    }
                }
                item(key = "popular-title") {
                    Text(
                        "热门搜索",
                        style = MaterialTheme.typography.titleSmall,
                        modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 6.dp),
                    )
                }
                item(key = "popular") {
                    FlowRow(
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        RADIO_POPULAR_SEARCHES.forEach { q ->
                            FilterChip(selected = false, onClick = { keyword = q }, label = { Text(q) })
                        }
                    }
                }
            }
            return@Column
        }

        when {
            loading && results.isEmpty() -> LoadingBox(Modifier.fillMaxSize())
            error != null && results.isEmpty() -> ErrorBox(
                text = "搜索失败：$error",
                modifier = Modifier.fillMaxSize(),
                onRetry = { scope.launch { submit(append = false) } },
            )
            results.isEmpty() -> EmptyBox(
                text = if (hasSearched) "没有找到相关电台" else "输入电台名，或选择上面的分类",
                modifier = Modifier.fillMaxSize(),
            )
            else -> LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 24.dp),
            ) {
                items(results, key = { it.stationUuid.ifBlank { it.name } }) { station ->
                    RadioStationSongRow(
                        index = results.indexOf(station),
                        station = station,
                        isCurrent = playback.track?.isRadio == true &&
                            playback.track?.radioStation?.stationUuid == station.stationUuid,
                        onPlay = { Playback.playRadioStation(station) },
                    )
                }
                if (hasMore) {
                    item(key = "more") {
                        Row(
                            Modifier.fillMaxWidth().padding(16.dp),
                            horizontalArrangement = Arrangement.Center,
                        ) {
                            OutlinedButton(
                                onClick = { scope.launch { submit(append = true) } },
                                enabled = !loading,
                            ) { Text(if (loading) "加载中…" else "加载更多") }
                        }
                    }
                }
            }
        }
    }
}
