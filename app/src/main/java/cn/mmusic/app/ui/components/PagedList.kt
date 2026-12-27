package cn.mmusic.app.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * 分页列表统一状态机（R-176 / review 待办①）：
 * 首屏、下拉刷新、触底加载、错误态都走同一套逻辑，页面只提供 fetch(offset, limit)。
 *
 * `fetch` 返回 (本页数据, 是否还有更多)。
 */
@Stable
class PagedListState<T>(
    val pageSize: Int = 30,
    private val fetch: suspend (offset: Int, limit: Int) -> Pair<List<T>, Boolean>,
) {
    var items by mutableStateOf<List<T>>(emptyList())
        private set
    var loading by mutableStateOf(true)
        private set
    var refreshing by mutableStateOf(false)
        private set
    var loadingMore by mutableStateOf(false)
        private set
    var hasMore by mutableStateOf(true)
        private set
    var error by mutableStateOf<String?>(null)
        private set

    /** 触底阈值：距离末尾还剩几条就开始加载 */
    var threshold by mutableIntStateOf(4)

    /**
     * 刷新/触底/首屏共用同一把锁，避免下拉刷新与加载更多并发写 items/flag，
     * 出现旧页覆盖、空页覆盖或同一页重复追加（R-472/R-477）。
     */
    private val mutex = Mutex()

    suspend fun initialLoad() = mutex.withLock {
        loading = true
        error = null
        try {
            val (list, more) = fetch(0, pageSize)
            items = list
            hasMore = more && list.isNotEmpty()
        } catch (e: CancellationException) {
            // 页面离开时协程被取消，不是加载失败，别把「scope left composition」显示给用户
            throw e
        } catch (e: Exception) {
            error = e.message ?: "加载失败"
        } finally {
            loading = false
        }
    }

    suspend fun refresh() = mutex.withLock {
        refreshing = true
        try {
            val (list, more) = fetch(0, pageSize)
            items = list
            hasMore = more && list.isNotEmpty()
            error = null
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            error = e.message ?: "刷新失败"
        } finally {
            refreshing = false
        }
    }

    /**
     * 列表回调：可见的最后一项下标。
     * [renderedCount] 是「实际渲染的行数」——评论页会把回复并进父评论，行数少于 items.size；
     * 用 items.size 判断会导致永远触发不了/反复触发（R-210 抖动根因之一）。
     */
    suspend fun maybeLoadMore(lastVisibleIndex: Int, renderedCount: Int = items.size) {
        if (loading || loadingMore || !hasMore) return
        if (items.isEmpty()) return
        if (lastVisibleIndex < renderedCount - threshold) return
        loadMore()
    }

    suspend fun loadMore() = mutex.withLock {
        if (loadingMore || !hasMore) return@withLock
        loadingMore = true
        try {
            val (list, more) = fetch(items.size, pageSize)
            if (list.isNotEmpty()) items = items + list
            hasMore = more && list.isNotEmpty()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            error = e.message ?: "加载失败"
        } finally {
            loadingMore = false
        }
    }
}

/** 记住一个分页列表状态（fetch 变了会重建） */
@Composable
fun <T> rememberPagedList(
    pageSize: Int = 30,
    fetch: suspend (offset: Int, limit: Int) -> Pair<List<T>, Boolean>,
): PagedListState<T> = remember(fetch) { PagedListState(pageSize, fetch) }
