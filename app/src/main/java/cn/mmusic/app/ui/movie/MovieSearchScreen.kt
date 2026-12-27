package cn.mmusic.app.ui.movie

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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.mmusic.app.ui.theme.posterColumns
import cn.mmusic.app.data.movie.MovieItem
import cn.mmusic.app.data.movie.MovieRepository
import cn.mmusic.app.data.movie.MovieSearchHistoryStore
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch

@Composable
fun MovieSearchScreen(
    onBack: () -> Unit,
    onOpenPlayer: (MovieItem) -> Unit,
) {
    val repo = remember { MovieRepository() }
    var query by remember { mutableStateOf("") }
    var items by remember { mutableStateOf<List<MovieItem>>(emptyList()) }
    var total by remember { mutableStateOf(0) }
    var page by remember { mutableStateOf(1) }
    var pageCount by remember { mutableStateOf(0) }
    var loading by remember { mutableStateOf(false) }
    var searched by remember { mutableStateOf(false) }
    var end by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var history by remember { mutableStateOf<List<String>>(emptyList()) }
    var hot by remember { mutableStateOf<List<String>>(emptyList()) }
    val context = androidx.compose.ui.platform.LocalContext.current
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val scope = rememberCoroutineScope()
    val gridState = rememberLazyGridState()

    suspend fun runSearch(reset: Boolean) {
        if (loading) return
        val q = query.trim()
        if (q.isEmpty()) return
        if (!reset && end) return
        loading = true
        if (reset) {
            history = MovieSearchHistoryStore.add(context, q)
            items = emptyList(); page = 1; pageCount = 0; end = false
            error = null; searched = true
        }
        val result = repo.search(q, page, 30)
        loading = false
        if (result == null) {
            error = "搜索失败"
            if (reset) items = emptyList()
            return
        }
        items = if (reset) result.items else items + result.items
        total = result.total
        pageCount = result.pageCount
        page = if (result.page >= pageCount || result.items.isEmpty()) {
            end = true
            result.page
        } else {
            result.page + 1
        }
        keyboard?.hide()
    }

    LaunchedEffect(Unit) {
        history = MovieSearchHistoryStore.load(context)
        hot = repo.hotKeywords()
        delay(150)
        focus.requestFocus()
        keyboard?.show()
    }

    LaunchedEffect(gridState, items.size) {
        snapshotFlow { gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1 }
            .distinctUntilChanged()
            .filter { it >= items.size - 4 && items.isNotEmpty() && !end }
            .collect { runSearch(false) }
    }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Row(
            Modifier.fillMaxWidth().padding(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回") }
            OutlinedTextField(
                value = query,
                onValueChange = {
                    query = it
                    if (it.isBlank()) {
                        searched = false
                        items = emptyList()
                        error = null
                    }
                },
                singleLine = true,
                placeholder = { Text("搜索影视", fontSize = 13.sp) },
                leadingIcon = { Icon(Icons.Default.Search, null, tint = MaterialTheme.colorScheme.onSurfaceVariant) },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { scope.launch { runSearch(true) } }),
                modifier = Modifier.weight(1f).height(52.dp).focusRequester(focus).padding(end = 8.dp),
            )
            Text(
                "搜索",
                color = androidx.compose.ui.graphics.Color.White,
                fontSize = 12.sp,
                modifier = Modifier
                    .background(MaterialTheme.colorScheme.secondary, RoundedCornerShape(14.dp))
                    .clickable { scope.launch { runSearch(true) } }
                    .padding(horizontal = 14.dp, vertical = 9.dp),
            )
        }

        if (!searched) {
            if (history.isNotEmpty()) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("搜索历史", fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    Text(
                        "清空",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.clickable {
                            MovieSearchHistoryStore.clear(context)
                            history = emptyList()
                        },
                    )
                }
                KeywordChips(history) { q ->
                    query = q
                    scope.launch { runSearch(true) }
                }
            }
            if (hot.isNotEmpty()) {
                Text(
                    "大家都在搜",
                    fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                )
                KeywordChips(hot) { q ->
                    query = q
                    scope.launch { runSearch(true) }
                }
            }
        }

        if (loading && items.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        } else if (searched && error != null) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(error.orEmpty(), color = MaterialTheme.colorScheme.error)
            }
        } else if (searched && items.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("没有找到相关影视", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else if (items.isNotEmpty()) {
            Column(Modifier.fillMaxSize()) {
                Text(
                    "共 $total 条",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp),
                )
                LazyVerticalGrid(
                    state = gridState,
                    columns = GridCells.Fixed(posterColumns()),
                    contentPadding = PaddingValues(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    items(items, key = { it.id }) { m ->
                        MoviePosterCard(m, Modifier.fillMaxWidth(), 160.dp) { onOpenPlayer(m) }
                    }
                    if (loading && items.isNotEmpty()) {
                        item(span = { GridItemSpan(3) }) {
                            Box(Modifier.fillMaxWidth().height(52.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                        }
                    }
                }
            }
        }
    }
}


@Composable
private fun KeywordChips(values: List<String>, onClick: (String) -> Unit) {
    androidx.compose.foundation.layout.FlowRow(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        values.forEach { v ->
            Text(
                v,
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier
                    .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(14.dp))
                    .clickable { onClick(v) }
                    .padding(horizontal = 12.dp, vertical = 7.dp),
            )
        }
    }
}
