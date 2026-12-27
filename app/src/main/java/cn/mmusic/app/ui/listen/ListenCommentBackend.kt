package cn.mmusic.app.ui.listen

import android.content.Context
import cn.mmusic.app.data.model.CommentResponse
import cn.mmusic.app.data.ximalaya.XimalayaStore
import cn.mmusic.app.data.ximalaya.listen.ListenApi
import cn.mmusic.app.ui.comment.CommentBackend

/**
 * 喜马拉雅评论接口的页大小并不固定（实测 17–20 条），PagedListState 传来的 offset
 * 不能再用 offset/limit+1 反推页码，否则一页少于 limit 就会重复拉同一页，
 * 追加出重复 commentId，LazyColumn 的 key 冲突直接崩溃（R-477），也会让续页错乱。
 */
internal fun commentPageForCursor(
    cursorId: Long?,
    cursorOffset: Int,
    cursorPage: Int,
    cursorCount: Int,
    id: Long,
    offset: Int,
    limit: Int,
): Int {
    if (offset <= 0) return 1
    if (cursorId == id) {
        if (offset == cursorOffset + cursorCount) return cursorPage + 1
        // 同一 offset 的失败重试/并发刷新，留在原页，不要多翻一页
        if (offset == cursorOffset) return cursorPage.coerceAtLeast(1)
    }
    return offset / limit.coerceAtLeast(1) + 1
}

/** 听书评论数据源：列表/总数走喜马拉雅评论接口，发表/回复走 web 登录态接口。 */
class ListenCommentBackend(private val api: ListenApi = ListenApi()) : CommentBackend {
    override val supportsSort: Boolean = false
    override val supportsDelete: Boolean = true
    // R-472：听书接口在仍有评论时偶发空首屏，保留旧列表并重试一次
    override val retryEmptyWhenTotalPositive: Boolean = true

    private var cursorId: Long? = null
    private var cursorOffset: Int = -1
    private var cursorPage: Int = 0
    private var cursorCount: Int = 0
    private var lastTotal: Int = 0

    override fun isLoggedIn(context: Context): Boolean =
        XimalayaStore.commentCookie().isNotBlank()

    override suspend fun total(id: Long): Int = api.trackCommentTotal(id)

    override suspend fun list(id: Long, offset: Int, limit: Int, sort: Int): CommentResponse {
        val page = commentPageForCursor(
            cursorId = cursorId,
            cursorOffset = cursorOffset,
            cursorPage = cursorPage,
            cursorCount = cursorCount,
            id = id,
            offset = offset,
            limit = limit,
        )
        val resp = api.trackComments(id, page, limit)
        val total = when {
            page == 1 || cursorId != id -> {
                lastTotal = resp.total
                resp.total
            }
            // 超页时接口会返回 total_count=0；不要把已有评论总数清成 0
            resp.total > 0 -> {
                lastTotal = resp.total
                resp.total
            }
            else -> lastTotal
        }
        cursorId = id
        cursorOffset = offset
        cursorPage = page
        cursorCount = resp.comments.size
        return resp.copy(total = total)
    }

    override suspend fun post(id: Long, content: String): Result<Unit> =
        api.createTrackComment(id, content, 0L)

    override suspend fun reply(id: Long, content: String, commentId: Long): Result<Unit> =
        api.createTrackComment(id, content, commentId)

    override suspend fun delete(id: Long, commentId: Long): Result<Unit> =
        api.deleteTrackComment(id, commentId)

    override fun clearCache() = Unit
}
