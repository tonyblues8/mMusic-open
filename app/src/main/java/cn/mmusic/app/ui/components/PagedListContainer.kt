package cn.mmusic.app.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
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

/**
 * 分页列表公共容器（R-176 的 UI 配套）：统一处理
 * 首屏 loading / 错误 / 空态、下拉刷新、触底加载、底部状态。
 *
 * 用法：
 * ```
 * PagedListContainer(state = paged, indexScale = 3) {
 *     items(state.items.chunked(3)) { ... }
 * }
 * ```
 * `indexScale` 用于网格：可见行号 × 每行数量 ≈ 最后一个 item 下标。
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun <T> PagedListContainer(
    state: PagedListState<T>,
    modifier: Modifier = Modifier,
    listState: LazyListState = rememberLazyListState(),
    contentPadding: PaddingValues = PaddingValues(bottom = 24.dp),
    indexScale: Int = 1,
    emptyText: String = "暂无内容",
    resetKey: Any? = null,
    onRefreshExtra: (suspend () -> Unit)? = null,
    /** 实际渲染的行数（列表会合并/过滤条目时传入，默认 = state.items.size） */
    renderedItemCount: Int? = null,
    header: (LazyListScope.() -> Unit)? = null,
    content: LazyListScope.() -> Unit,
) {
    val scope = rememberCoroutineScope()

    LaunchedEffect(resetKey) {
        if (resetKey != null) listState.scrollToItem(0)
    }

    LaunchedEffect(listState, state) {
        snapshotFlow {
            (listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1) to
                listState.layoutInfo.totalItemsCount
        }.collect { (last, _) ->
            state.maybeLoadMore(last * indexScale, renderedItemCount ?: state.items.size)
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
            else -> LazyColumn(
                state = listState,
                contentPadding = contentPadding,
                modifier = Modifier.fillMaxSize(),
            ) {
                header?.invoke(this)
                content()
                item { PagedListFooter(state, scope) }
            }
        }
    }
}

@Composable
private fun <T> PagedListFooter(
    state: PagedListState<T>,
    scope: kotlinx.coroutines.CoroutineScope,
) {
    // R-210：固定 footer 高度，三种状态（加载中/加载更多/没有更多了）切换时列表不再上下跳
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
