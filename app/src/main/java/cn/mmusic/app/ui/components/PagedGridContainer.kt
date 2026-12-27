package cn.mmusic.app.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/** 网格版分页容器：与 PagedListContainer 同一套刷新/加载/空态/底部状态。 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun <T> PagedGridContainer(
    state: PagedListState<T>,
    columns: Int = 2,
    modifier: Modifier = Modifier,
    gridState: LazyGridState = rememberLazyGridState(),
    contentPadding: PaddingValues = PaddingValues(16.dp),
    horizontalArrangement: androidx.compose.foundation.layout.Arrangement.Horizontal =
        androidx.compose.foundation.layout.Arrangement.spacedBy(12.dp),
    verticalArrangement: androidx.compose.foundation.layout.Arrangement.Vertical =
        androidx.compose.foundation.layout.Arrangement.spacedBy(14.dp),
    emptyText: String = "暂无内容",
    resetKey: Any? = null,
    onRefreshExtra: (suspend () -> Unit)? = null,
    content: LazyGridScope.() -> Unit,
) {
    val scope = rememberCoroutineScope()

    LaunchedEffect(resetKey) {
        if (resetKey != null) gridState.scrollToItem(0)
    }

    LaunchedEffect(gridState, state) {
        snapshotFlow {
            (gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1) to
                gridState.layoutInfo.totalItemsCount
        }.collect { (last, _) ->
            // 追加数据后 totalItemsCount 变化会再次触发，避免停在第二页
            state.maybeLoadMore((last / columns) * columns)
        }
    }

    PullToRefreshBox(
        isRefreshing = state.refreshing,
        onRefresh = {
            scope.launch {
                runCatching { onRefreshExtra?.invoke() }
                state.refresh()
            }
        },
        modifier = modifier.fillMaxSize(),
    ) {
        when {
            state.loading && state.items.isEmpty() -> LoadingBox()
            state.error != null && state.items.isEmpty() -> ErrorBox(
                text = "加载失败：${state.error}",
                onRetry = { scope.launch { state.initialLoad() } },
            )
            state.items.isEmpty() -> EmptyBox(emptyText)
            else -> LazyVerticalGrid(
                columns = GridCells.Fixed(columns),
                state = gridState,
                contentPadding = contentPadding,
                horizontalArrangement = horizontalArrangement,
                verticalArrangement = verticalArrangement,
                modifier = Modifier.fillMaxSize(),
            ) {
                content()
                item(span = { GridItemSpan(maxLineSpan) }) {
                    // R-210：固定高度，避免 footer 状态切换时网格跳动
                    Box(
                        Modifier.fillMaxWidth().height(48.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        when {
                            state.loadingMore -> CircularProgressIndicator(strokeWidth = 2.dp)
                            state.hasMore -> TextButton(onClick = { scope.launch { state.loadMore() } }) {
                                Text("加载更多")
                            }
                            state.items.isNotEmpty() -> Text(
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
