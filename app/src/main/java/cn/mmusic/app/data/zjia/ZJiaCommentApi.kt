package cn.mmusic.app.data.zjia

import android.content.Context
import cn.mmusic.app.data.api.Http
import cn.mmusic.app.data.config.AppConfig
import cn.mmusic.app.data.maccms.MaccmsCookieJar
import cn.mmusic.app.data.model.CommentItem
import cn.mmusic.app.data.model.CommentResponse
import cn.mmusic.app.data.model.CommentUser
import cn.mmusic.app.data.model.RepliedComment
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.FormBody
import okhttp3.Request
import okhttp3.HttpUrl.Companion.toHttpUrl
import java.security.MessageDigest

@Serializable
private data class ZJiaCommentListResponse(
    val code: Int = 0,
    val msg: String = "",
    val total: Int = 0,
    val list: List<ZJiaCommentRow> = emptyList(),
)

@Serializable
internal data class ZJiaCommentRow(
    val comment_id: Long = 0,
    val user_id: Long = 0,
    val comment_name: String = "",
    val user_portrait: String = "",
    val comment_content: String = "",
    val comment_time: Long = 0,
    val comment_up: Int = 0,
    val sub: List<ZJiaCommentRow> = emptyList(),
)

@Serializable
private data class ZJiaCommentWriteResponse(val code: Int = 0, val msg: String = "")

/**
 * R-559：9443 Z家评论 JSON 适配。服务端见 docs/ZJIA-COMMENTS-BACKEND.md。
 * 复用 mMusic 账号 cookie（MaccmsCookieJar）；服务端不接受客户端 user_id。
 * media_key 传完整 directUrl 的小写 MD5（R-562）。
 */
/** R-561：评论总数内存表；列表刷新后写回，播放页角标跨页面组合保留。 */
object ZJiaCommentCountStore {
    private val _counts = MutableStateFlow<Map<String, Int>>(emptyMap())
    val counts: StateFlow<Map<String, Int>> = _counts.asStateFlow()

    fun set(mediaKey: String, count: Int) {
        _counts.value = _counts.value + (mediaKey to count.coerceAtLeast(0))
    }
}

/** R-562：评论聚合键 = 完整 directUrl 的小写 MD5；服务端无需解析媒体 URL。 */
object ZJiaCommentKey {
    fun of(directUrl: String): String = md5Hex(directUrl.trim())
}

private fun md5Hex(value: String): String {
    val digest = MessageDigest.getInstance("MD5").digest(value.toByteArray(Charsets.UTF_8))
    return digest.joinToString("") { "%02x".format(it) }
}

class ZJiaCommentApi(context: Context) {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true; coerceInputValues = true }
    private val client = Http.client.newBuilder()
        .cookieJar(MaccmsCookieJar(context.applicationContext))
        .build()
    private val avatarBase = AppConfig.movieBaseUrl.trimEnd('/')

    suspend fun list(mediaKey: String, page: Int, limit: Int): CommentResponse =
        withContext(Dispatchers.IO) {
            val p = page.coerceAtLeast(1)
            val l = limit.coerceIn(1, 50)
            val url = ZJiaUrls.BASE.toHttpUrl().newBuilder()
                .addPathSegments("mobile/api/zjia_comment_list")
                .addQueryParameter("media_key", mediaKey)
                .addQueryParameter("page", p.toString())
                .addQueryParameter("limit", l.toString())
                .build()
            val body = get(url)
            val resp = json.decodeFromString<ZJiaCommentListResponse>(body)
            if (resp.code != 1) error(resp.msg.ifBlank { "评论加载失败" })
            ZJiaCommentCountStore.set(mediaKey, resp.total)
            CommentResponse(
                code = 1,
                total = resp.total,
                more = p * l < resp.total,
                comments = resp.list.map { it.toCommentItem(avatarBase) },
            )
        }

    suspend fun total(mediaKey: String): Int = list(mediaKey, page = 1, limit = 1).total

    suspend fun send(mediaKey: String, content: String, parentId: Long = 0): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val params = mutableMapOf(
                    "media_key" to mediaKey,
                    "content" to content,
                )
                if (parentId > 0) params["comment_pid"] = parentId.toString()
                val body = post("/mobile/api/zjia_comment_send", params)
                val resp = json.decodeFromString<ZJiaCommentWriteResponse>(body)
                if (resp.code != 1) error(resp.msg.ifBlank { "评论发送失败" })
            }
        }

    suspend fun delete(mediaKey: String, commentId: Long): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val body = post(
                    "/mobile/api/zjia_comment_delete",
                    mapOf(
                        "media_key" to mediaKey,
                        "comment_id" to commentId.toString(),
                    ),
                )
                val resp = json.decodeFromString<ZJiaCommentWriteResponse>(body)
                if (resp.code != 1) error(resp.msg.ifBlank { "评论删除失败" })
            }
        }

    private fun get(url: okhttp3.HttpUrl): String {
        val req = Request.Builder()
            .url(url)
            .header("X-Requested-With", "XMLHttpRequest")
            .get()
            .build()
        return client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) error("HTTP ${resp.code}")
            resp.body?.string().orEmpty()
        }
    }

    private fun post(path: String, params: Map<String, String>): String {
        val form = FormBody.Builder().apply { params.forEach { (k, v) -> add(k, v) } }.build()
        val req = Request.Builder()
            .url(ZJiaUrls.BASE.trimEnd('/') + path)
            .header("X-Requested-With", "XMLHttpRequest")
            .post(form)
            .build()
        return client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) error("HTTP ${resp.code}")
            resp.body?.string().orEmpty()
        }
    }
}

/** R-559：ZJia 行 → 公共评论模型；复用 CommentPanel 的一层回复展示。 */
internal fun ZJiaCommentRow.toCommentItem(avatarBase: String): CommentItem = CommentItem(
    commentId = comment_id,
    content = comment_content,
    time = comment_time * 1000L,
    likedCount = comment_up,
    user = CommentUser(
        userId = user_id,
        nickname = maskCommentUserName(comment_name).ifBlank { "匿名" },
        avatarUrl = avatarUrl(user_portrait, avatarBase),
    ),
    inlineReplies = sub.map { subRow ->
        RepliedComment(
            content = subRow.comment_content,
            user = CommentUser(
                userId = subRow.user_id,
                nickname = maskCommentUserName(subRow.comment_name).ifBlank { "匿名" },
                avatarUrl = avatarUrl(subRow.user_portrait, avatarBase),
            ),
            beRepliedCommentId = comment_id,
            replyId = subRow.comment_id,
        )
    },
)

/** R-560：纯数字/手机号形式的评论用户名默认脱敏；昵称不动。 */
internal fun maskCommentUserName(raw: String): String {
    val name = raw.trim()
    if (name.isEmpty()) return name
    val allDigits = name.all { it.isDigit() || it == '+' || it == '-' || it == ' ' }
    if (!allDigits) return name
    val digits = name.filter { it.isDigit() }
    val isChina = (name.startsWith("+86") || name.startsWith("86")) && digits.length == 13
    val local = if (isChina) digits.drop(2) else digits
    if (local.length < 7 || local.length > 15) return name
    val masked = if (local.length == 7) {
        local.take(2) + "***" + local.takeLast(2)
    } else {
        local.take(3) + "*".repeat(local.length - 7) + local.takeLast(4)
    }
    return when {
        name.startsWith("+86") && isChina -> "+86 $masked"
        name.startsWith("86") && isChina -> masked
        else -> masked
    }
}

private fun avatarUrl(raw: String, base: String): String? {
    val value = raw.trim()
    return when {
        value.isBlank() -> null
        value.startsWith("http://") || value.startsWith("https://") -> value
        else -> base + value
    }
}
