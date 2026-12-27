package cn.mmusic.app.ui.comment

import android.content.Context
import cn.mmusic.app.data.maccms.MaccmsAuth
import cn.mmusic.app.data.maccms.MaccmsCommentApi
import cn.mmusic.app.data.model.CommentResponse

/** FG-01：影视评论数据源。native JSON，复用 CommentPanel；不使用 WebView。 */
class MaccmsCommentBackend(context: Context) : CommentBackend {
    private val api = MaccmsCommentApi(context)

    override val supportsSort: Boolean = true
    override val supportsDelete: Boolean = true

    override fun isLoggedIn(context: Context): Boolean = MaccmsAuth.isLoggedIn

    override suspend fun total(id: Long): Int = api.total(id)

    override suspend fun list(id: Long, offset: Int, limit: Int, sort: Int): CommentResponse {
        val pageSize = limit.coerceAtLeast(1)
        return api.list(id, offset / pageSize + 1, pageSize, sort)
    }

    override suspend fun post(id: Long, content: String): Result<Unit> = api.send(id, content, 0)

    override suspend fun reply(id: Long, content: String, commentId: Long): Result<Unit> =
        api.send(id, content, commentId)

    override suspend fun delete(id: Long, commentId: Long): Result<Unit> = api.delete(id, commentId)

    override fun clearCache() = Unit
}
