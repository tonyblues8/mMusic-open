package cn.mmusic.app.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.lazy.LazyListState

/**
 * 触底加载公共副作用：监听 LazyListState，滚到倒数若干项时触发 onLoadMore。
 * 适用于无法直接套 PagedListContainer 的自定义多 Tab 页面。
 */
@Composable
fun PagedLoadMoreEffect(
    listState: LazyListState,
    enabled: Boolean,
    hasMore: Boolean,
    loadingMore: Boolean,
    threshold: Int = 4,
    onLoadMore: () -> Unit,
) {
    LaunchedEffect(listState, enabled, hasMore, loadingMore) {
        if (!enabled || !hasMore) return@LaunchedEffect
        snapshotFlow { listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1 }
            .collect { last ->
                val total = listState.layoutInfo.totalItemsCount
                if (total > 0 && last >= total - threshold && !loadingMore) onLoadMore()
            }
    }
}

/** 分页列表底部状态：加载中 / 加载更多 / 没有更多了。 */
@Composable
fun PagedFooter(
    loadingMore: Boolean,
    hasMore: Boolean,
    itemCount: Int,
    noMoreText: String = "没有更多了",
    onLoadMore: (() -> Unit)? = null,
) {
    Box(
        Modifier.fillMaxWidth().padding(12.dp),
        contentAlignment = Alignment.Center,
    ) {
        when {
            loadingMore -> CircularProgressIndicator(strokeWidth = 2.dp)
            hasMore -> onLoadMore?.let {
                TextButton(onClick = it) { Text("加载更多") }
            }
            itemCount > 0 -> Text(
                noMoreText,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
