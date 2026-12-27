package cn.mmusic.app.ui.comment

import android.content.Context
import cn.mmusic.app.data.api.CommentRepository
import cn.mmusic.app.data.api.CookieStore
import cn.mmusic.app.data.model.CommentResponse

/**
 * 评论数据源适配（R-465/R-466）。评论 UI 用同一个 CommentPanel，音乐/听书只换数据源。
 * 音乐：网易 CommentRepository；听书：听书原生接口（读走 common.php 签名，写走 web create）。
 */
interface CommentBackend {
    val supportsSort: Boolean
    val supportsDelete: Boolean
    /** 听书旧接口偶发「仍有评论但空首屏」，需要重试并保留旧列表；新接口默认不启用（R-472/R-559）。 */
    val retryEmptyWhenTotalPositive: Boolean get() = false
    fun isLoggedIn(context: Context): Boolean
    suspend fun total(id: Long): Int
    suspend fun list(id: Long, offset: Int, limit: Int, sort: Int): CommentResponse
    suspend fun post(id: Long, content: String): Result<Unit>
    suspend fun reply(id: Long, content: String, commentId: Long): Result<Unit>
    suspend fun delete(id: Long, commentId: Long): Result<Unit>
    fun clearCache()
}

class NeteaseCommentBackend(
    private val repo: CommentRepository,
    private val type: Int,
    private val cookies: CookieStore,
) : CommentBackend {
    override val supportsSort: Boolean = true
    override val supportsDelete: Boolean = true
    override fun isLoggedIn(context: Context): Boolean = cookies.isLoggedIn

    override suspend fun total(id: Long): Int = repo.total(id, type)
    override suspend fun list(id: Long, offset: Int, limit: Int, sort: Int): CommentResponse =
        repo.list(id, type, offset, limit, sort)

    override suspend fun post(id: Long, content: String): Result<Unit> = repo.post(id, content, type)
    override suspend fun reply(id: Long, content: String, commentId: Long): Result<Unit> =
        repo.reply(id, content, commentId, type)

    override suspend fun delete(id: Long, commentId: Long): Result<Unit> =
        repo.delete(id, commentId, type)

    override fun clearCache() = repo.clearCache()
}
