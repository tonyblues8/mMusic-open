package cn.mmusic.app.data.maccms

import android.content.Context
import cn.mmusic.app.data.config.AppConfig
import cn.mmusic.app.data.model.CommentItem
import cn.mmusic.app.data.model.CommentResponse
import cn.mmusic.app.data.model.CommentUser
import cn.mmusic.app.data.model.RepliedComment
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

@Serializable
private data class MaccmsCommentListResponse(
    val code: Int = 0,
    val msg: String = "",
    val total: Int = 0,
    val list: List<MaccmsCommentRow> = emptyList(),
)

@Serializable
internal data class MaccmsCommentRow(
    val comment_id: Long = 0,
    val user_id: Long = 0,
    val comment_name: String = "",
    val user_portrait: String = "",
    val comment_content: String = "",
    val comment_time: Long = 0,
    val comment_up: Int = 0,
    val sub: List<MaccmsCommentRow> = emptyList(),
)

@Serializable
private data class MaccmsCommentWriteResponse(val code: Int = 0, val msg: String = "")

/**
 * FG-01：Maccms 影视评论 JSON 适配。
 * 服务端见 docs/MOVIE-COMMENTS-BACKEND.md；复用 mac_comment，comment_mid=1。
 */
class MaccmsCommentApi(context: Context) {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true; coerceInputValues = true }
    private val cookieJar = MaccmsCookieJar(context.applicationContext)
    private val client = OkHttpClient.Builder()
        .cookieJar(cookieJar)
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .build()

    private val base: String get() = AppConfig.movieBaseUrl.trimEnd('/')

    suspend fun list(vodId: Long, page: Int, limit: Int, sort: Int): CommentResponse =
        withContext(Dispatchers.IO) {
            val body = get(
                "/index.php/user/movie_comment_list?vod_id=$vodId&page=${page.coerceAtLeast(1)}" +
                    "&limit=${limit.coerceIn(1, 50)}&sort=${sort.coerceIn(0, 2)}",
            )
            val resp = json.decodeFromString<MaccmsCommentListResponse>(body)
            if (resp.code != 1) error(resp.msg.ifBlank { "评论加载失败" })
            CommentResponse(
                code = 1,
                total = resp.total,
                more = page * limit < resp.total,
                comments = resp.list.map { row -> row.toCommentItem(base) },
            )
        }

    suspend fun total(vodId: Long): Int = withContext(Dispatchers.IO) {
        val body = get("/index.php/user/movie_comment_list?vod_id=$vodId&page=1&limit=1&sort=2")
        val resp = json.decodeFromString<MaccmsCommentListResponse>(body)
        if (resp.code != 1) error(resp.msg.ifBlank { "评论总数加载失败" })
        resp.total
    }

    suspend fun send(vodId: Long, content: String, parentId: Long = 0): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val params = mutableMapOf(
                "vod_id" to vodId.toString(),
                "content" to content,
            )
            if (parentId > 0) params["comment_pid"] = parentId.toString()
            val body = post("/index.php/user/movie_comment_send", params)
            val resp = json.decodeFromString<MaccmsCommentWriteResponse>(body)
            if (resp.code != 1) error(resp.msg.ifBlank { "评论发送失败" })
        }
    }

    suspend fun delete(vodId: Long, commentId: Long): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val body = post(
                "/index.php/user/movie_comment_delete",
                mapOf("vod_id" to vodId.toString(), "comment_id" to commentId.toString()),
            )
            val resp = json.decodeFromString<MaccmsCommentWriteResponse>(body)
            if (resp.code != 1) error(resp.msg.ifBlank { "评论删除失败" })
        }
    }

    private fun get(path: String): String {
        val req = Request.Builder()
            .url(base + path)
            .header("X-Requested-With", "XMLHttpRequest")
            .get()
            .build()
        return client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw MaccmsException(resp.code, "HTTP ${resp.code}")
            resp.body?.string().orEmpty()
        }
    }

    private fun post(path: String, params: Map<String, String>): String {
        val form = FormBody.Builder().apply { params.forEach { (k, v) -> add(k, v) } }.build()
        val req = Request.Builder()
            .url(base + path)
            .header("X-Requested-With", "XMLHttpRequest")
            .post(form)
            .build()
        return client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw MaccmsException(resp.code, "HTTP ${resp.code}")
            resp.body?.string().orEmpty()
        }
    }
}

/** FG-01：Maccms 行 → 公共评论模型；独立纯映射便于 JVM/数据核对。 */
internal fun MaccmsCommentRow.toCommentItem(base: String): CommentItem = CommentItem(
    commentId = comment_id,
    content = comment_content,
    time = comment_time * 1000L,
    likedCount = comment_up,
    user = CommentUser(
        userId = user_id,
        nickname = comment_name.ifBlank { "匿名" },
        avatarUrl = when {
            user_portrait.isBlank() -> null
            user_portrait.startsWith("http") -> user_portrait
            else -> base + user_portrait
        },
    ),
    inlineReplies = sub.map { s ->
        RepliedComment(
            content = s.comment_content,
            user = CommentUser(
                userId = s.user_id,
                nickname = s.comment_name.ifBlank { "匿名" },
                avatarUrl = when {
                    s.user_portrait.isBlank() -> null
                    s.user_portrait.startsWith("http") -> s.user_portrait
                    else -> base + s.user_portrait
                },
            ),
            beRepliedCommentId = comment_id,
            replyId = s.comment_id,
        )
    },
)

