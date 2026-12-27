package cn.mmusic.app.ui.comment

import android.content.Context
import cn.mmusic.app.data.maccms.MaccmsAuth
import cn.mmusic.app.data.model.CommentResponse
import cn.mmusic.app.data.zjia.ZJiaCommentApi

/**
 * R-559：Z家直链音频/视频评论数据源。媒体聚合键是完整 directUrl；
 * 读公开，写/回复/删除需要 mMusic 账号；v1 一层回复、最新排序、无点赞。
 */
class ZJiaCommentBackend(context: Context, directUrl: String) : CommentBackend {
    private val mediaKey = cn.mmusic.app.data.zjia.ZJiaCommentKey.of(directUrl)
    private val api = ZJiaCommentApi(context)

    override val supportsSort: Boolean = false
    override val supportsDelete: Boolean = true

    override fun isLoggedIn(context: Context): Boolean = MaccmsAuth.isLoggedIn

    override suspend fun total(id: Long): Int = api.total(mediaKey)

    override suspend fun list(id: Long, offset: Int, limit: Int, sort: Int): CommentResponse {
        val size = limit.coerceAtLeast(1)
        return api.list(mediaKey, page = offset / size + 1, limit = size)
    }

    override suspend fun post(id: Long, content: String): Result<Unit> = api.send(mediaKey, content, 0)

    override suspend fun reply(id: Long, content: String, commentId: Long): Result<Unit> =
        api.send(mediaKey, content, commentId)

    override suspend fun delete(id: Long, commentId: Long): Result<Unit> =
        api.delete(mediaKey, commentId)

    override fun clearCache() = Unit
}
