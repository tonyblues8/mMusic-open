package cn.mmusic.app.data.api

import cn.mmusic.app.data.model.CommentItem
import cn.mmusic.app.data.model.CommentResponse
import cn.mmusic.app.data.model.RepliedComment
import cn.mmusic.app.data.model.SimpleCodeResponse
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
private data class CommentTotalResponse(val code: Int = 0, val total: Int = 0)

class CommentRepository(private val client: NeteaseClient) {
    private companion object {
        const val MAX_COMMENTS = 1000
        // 进程级缓存：退出评论页/歌曲播完不丢；最多保留 4 首歌的评论
        val fullCommentCache = object : LinkedHashMap<String, List<CommentItem>>(4, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<CommentItem>>?) =
                size > 4
        }
    }
    private val json = Json { ignoreUnknownKeys = true; isLenient = true; coerceInputValues = true }

    suspend fun total(songId: Long, type: Int = 0): Int = apiRunCatching {
        val path = when (type) {
            1 -> "/comment/mv"
            2 -> "/comment/playlist"
            3 -> "/comment/album"
            else -> "/comment/music"
        }
        val body = client.get(
            path,
            mapOf("id" to songId.toString(), "limit" to "1", "offset" to "0"),
        )
        json.decodeFromString<CommentTotalResponse>(body).total
    }.getOrDefault(0)

    /**
     * 评论列表。type: 0 歌曲 / 1 MV / 2 歌单 / 3 专辑
     * sort: 推荐=普通接口，最热=/comment/hot
     */
    /** sort: 0 推荐 / 1 最热 / 2 最新 */
    suspend fun list(
        id: Long,
        type: Int = 0,
        offset: Int = 0,
        limit: Int = 20,
        sort: Int = 0,
    ): CommentResponse {
        // 推荐继续走旧接口的 offset 分页，保留语音评论
        if (sort == 0) {
            val raw = client.get(
                oldPath(type),
                mapOf("id" to id.toString(), "limit" to limit.toString(), "offset" to offset.toString()),
            )
            return json.decodeFromString<CommentResponse>(raw)
        }

        // 最热/最新：旧接口有完整文字/语音/回复；按 100 条一页拉满到 1000 条，
        // 本地全局排序后再分页，避免新接口缺语音、也避免混页。
        val all = allOldComments(id, type)
        val sorted = if (sort == 1) {
            all.sortedByDescending { it.likedCount }
        } else {
            all.sortedByDescending { it.time }
        }
        var page = sorted.drop(offset).take(limit)
        // 回复不能追加成独立条目：那会让本页长度 > limit，下游用 items.size 当下一页 offset
        // 就会重复/跳过（L-77）。这里把「父评论在本页、本身不在本页」的回复合并进父评论的
        // beReplied，由 UI 在父评论下渲染，页长恒等于 limit。
        val pageIds = page.map { it.commentId }.toSet()
        val repliesByParent = sorted
            .filter { c -> c.commentId !in pageIds && c.beReplied.any { it.beRepliedCommentId in pageIds } }
            .groupBy { it.beReplied.first().beRepliedCommentId }
        if (repliesByParent.isNotEmpty()) {
            page = page.map { parent ->
                val extra = repliesByParent[parent.commentId] ?: return@map parent
                parent.copy(
                    beReplied = (parent.beReplied + extra.map { r ->
                        RepliedComment(
                            content = r.content,
                            user = r.user,
                            beRepliedCommentId = parent.commentId,
                            contentResource = r.contentResource,
                        )
                    }).distinctBy { it.beRepliedCommentId to it.content },
                )
            }
        }
        return CommentResponse(
            code = 200,
            total = sorted.size,
            comments = page,
            hotComments = emptyList(),
            more = offset + page.size < sorted.size,
        )
    }

    private fun oldPath(type: Int): String = when (type) {
        1 -> "/comment/mv"
        2 -> "/comment/playlist"
        3 -> "/comment/album"
        else -> "/comment/music"
    }

    private suspend fun allOldComments(id: Long, type: Int): List<CommentItem> {
        val key = "$id:$type"
        fullCommentCache[key]?.let { return it }
        val merged = LinkedHashMap<Long, CommentItem>()
        var offset = 0
        while (offset < MAX_COMMENTS) {
            val raw = runCatching {
                client.get(
                    oldPath(type),
                    mapOf("id" to id.toString(), "limit" to "100", "offset" to offset.toString()),
                )
            }.getOrNull() ?: break
            val page = runCatching {
                json.decodeFromString<CommentResponse>(raw).comments
            }.getOrDefault(emptyList())
            if (page.isEmpty()) break
            page.forEach { old ->
                val e = merged[old.commentId]
                if (e == null) {
                    merged[old.commentId] = old
                } else {
                    merged[old.commentId] = e.copy(
                        content = e.content?.takeIf { it.isNotBlank() } ?: old.content,
                        contentResource = e.contentResource ?: old.contentResource,
                        beReplied = (e.beReplied + old.beReplied)
                            .distinctBy { it.beRepliedCommentId to it.content },
                        likedCount = maxOf(e.likedCount, old.likedCount),
                        time = if (e.time > 0) e.time else old.time,
                    )
                }
            }
            offset += page.size
            if (page.size < 100 || merged.size >= MAX_COMMENTS) break
        }
        val result = merged.values.toList()
        if (result.isNotEmpty()) fullCommentCache[key] = result
        return result
    }

    fun clearCache() {
        fullCommentCache.clear()
    }

    /** 回复某条评论（t=2 + commentId） */
    suspend fun reply(targetId: Long, content: String, commentId: Long, type: Int = 0): Result<Unit> =
        runCatching {
            val resp = json.decodeFromString<SimpleCodeResponse>(
                client.get(
                    "/comment",
                    mapOf(
                        "t" to "2",
                        "type" to type.toString(),
                        "id" to targetId.toString(),
                        "content" to content,
                        "commentId" to commentId.toString(),
                    ),
                ),
            )
            android.util.Log.d("mMusic", "comment reply id=$targetId type=$type code=${resp.code} msg=${resp.message ?: resp.msg}")
            if (resp.code != 200) error(resp.message ?: resp.msg ?: "回复失败(${resp.code})")
            clearCache()
        }

    /** 发评论（t=1） */
    suspend fun post(id: Long, content: String, type: Int = 0): Result<Unit> = apiRunCatching {
        val resp = json.decodeFromString<SimpleCodeResponse>(
            client.get(
                "/comment",
                mapOf(
                    "t" to "1",
                    "type" to type.toString(),
                    "id" to id.toString(),
                    "content" to content,
                ),
            ),
        )
        android.util.Log.d("mMusic", "comment post id=$id type=$type code=${resp.code} msg=${resp.message ?: resp.msg}")
        if (resp.code != 200) error(resp.message ?: resp.msg ?: "发送失败(${resp.code})")
        clearCache()
    }

    /** 删自己的评论（t=0） */
    suspend fun delete(id: Long, commentId: Long, type: Int = 0): Result<Unit> = apiRunCatching {
        val resp = json.decodeFromString<SimpleCodeResponse>(
            client.get(
                "/comment",
                mapOf(
                    "t" to "0",
                    "type" to type.toString(),
                    "id" to id.toString(),
                    "commentId" to commentId.toString(),
                ),
            ),
        )
        if (resp.code != 200) error(resp.message ?: resp.msg ?: "删除失败(${resp.code})")
        clearCache()
    }
}

@kotlinx.serialization.Serializable
private data class NewCommentsEnvelope(
    val code: Int = 0,
    val data: NewCommentsData? = null,
)

@kotlinx.serialization.Serializable
private data class NewCommentsData(
    val comments: List<cn.mmusic.app.data.model.CommentItem> = emptyList(),
    val total: Int = 0,
    val totalCount: Int = 0,
    val more: Boolean = false,
    val hasMore: Boolean = false,
    val cursor: String? = null,
)
