package cn.mmusic.app.data.api

import cn.mmusic.app.data.model.MvItem
import cn.mmusic.app.data.model.toHttps
import cn.mmusic.app.data.model.MvListResponse
import cn.mmusic.app.data.model.SimpleCodeResponse
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull

@Serializable
private data class MvSubListResponse(val code: Int = 0, val data: List<MvSubItem> = emptyList())

@Serializable
private data class MvSubItem(val vid: Long = 0)

@Serializable
private data class MvUrlResponse(val code: Int = 0, val data: MvUrlData? = null)

@Serializable
private data class MvUrlData(val id: Long = 0, val url: String? = null, val r: Int = 0)

class MvRepository(private val client: NeteaseClient) {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true; coerceInputValues = true }

    suspend fun top(area: String? = null, limit: Int = 10, offset: Int = 0): List<MvItem> {
        val params = buildMap {
            put("limit", limit.toString())
            put("offset", offset.toString())
            if (!area.isNullOrBlank()) put("area", area)
        }
        return json.decodeFromString<MvListResponse>(client.get("/top/mv", params)).data
    }

    /** 点赞数/转发数/评论数 + 我是否点过赞（/mv/detail 在服务端 404，用这个） */
    suspend fun info(mvid: Long): MvInfo? = apiRunCatching {
        json.decodeFromString<MvInfo>(client.get("/mv/detail/info", mapOf("mvid" to mvid.toString())))
    }.getOrNull()

    /** 收藏 MV：t=1 收藏，其他取消 */
    suspend fun sub(mvid: Long, like: Boolean): Result<Unit> = apiRunCatching {
        val resp = json.decodeFromString<SimpleCodeResponse>(
            client.get("/mv/sub", mapOf("mvid" to mvid.toString(), "t" to if (like) "1" else "0")),
        )
        if (resp.code != 200) error(resp.message ?: resp.msg ?: "操作失败(${resp.code})")
    }

    /**
     * R-206/R-510：视频/MV 元数据（标题/播主/封面）。
     * 32 位 hex vid 走 /video/detail，数字 MV id 走 /mv/detail；禁止把 MV id 当歌曲 id。
     */
    suspend fun meta(mvId: Long = 0, vid: String? = null): MvMetadata? = apiRunCatching {
        if (!vid.isNullOrBlank() && vid.length >= 30) {
            val root = json.parseToJsonElement(
                client.get("/video/detail", mapOf("id" to vid)),
            ).jsonObject
            val d = root["data"]?.jsonObject ?: root
            MvMetadata(
                title = d.text("title") ?: d.text("name").orEmpty(),
                artist = d.text("artistName")
                    ?: d["creator"]?.jsonArray?.firstOrNull()?.jsonObject?.text("userName")
                    ?: d.text("creatorName").orEmpty(),
                cover = d.text("coverUrl") ?: d.text("cover"),
            )
        } else {
            val mvid = mvId.takeIf { it > 0 } ?: vid?.toLongOrNull() ?: return@apiRunCatching null
            val root = json.parseToJsonElement(
                client.get("/mv/detail", mapOf("mvid" to mvid.toString())),
            ).jsonObject
            val d = root["data"]?.jsonObject ?: root
            MvMetadata(
                title = d.text("name") ?: d.text("title").orEmpty(),
                artist = d.text("artistName") ?: d.text("artist").orEmpty(),
                cover = d.text("cover") ?: d.text("coverUrl"),
            )
        }
    }.getOrNull()

    /** 视频/MV 封面（R-206）：离线或失败返回 null（用默认封面）。 */
    suspend fun coverOf(mvId: Long, vid: String?): String? = meta(mvId, vid)?.cover

    private fun JsonObject.text(key: String): String? =
        this[key]?.let { runCatching { it.jsonPrimitive.contentOrNull }.getOrNull() }

    /** 收藏视频（/video/sub，id 为 vid）：t=1 收藏，其他取消 */
    suspend fun subVideo(vid: String, sub: Boolean): Result<Unit> = apiRunCatching {
        val resp = json.decodeFromString<SimpleCodeResponse>(
            client.get("/video/sub", mapOf("id" to vid, "t" to if (sub) "1" else "0")),
        )
        if (resp.code != 200) error(resp.message ?: resp.msg ?: "操作失败(${resp.code})")
    }

    /** 我收藏的 MV id 集合（vid 可能是数字或字符串，做宽松解析） */
    suspend fun sublist(): Set<Long> = apiRunCatching {
        val root = json.parseToJsonElement(client.get("/mv/sublist")).jsonObject
        val arr = root["data"]?.jsonArray ?: return@apiRunCatching emptySet()
        val set = arr.mapNotNull { e ->
            val o = e.jsonObject
            o["vid"]?.jsonPrimitive?.longOrNull ?: o["id"]?.jsonPrimitive?.longOrNull
        }.toSet()
        set
    }.getOrDefault(emptySet())

    /** 视频直链：/video/url?id=<vid> */
    suspend fun videoUrl(vid: String): String? = apiRunCatching {
        val root = json.parseToJsonElement(
            client.get("/video/url", mapOf("id" to vid)),
        ).jsonObject
        val arr = root["urls"]?.jsonArray ?: return@apiRunCatching null
        arr.firstOrNull()?.let { e ->
            runCatching { e.jsonObject["url"]?.jsonPrimitive?.contentOrNull }.getOrNull()
                ?: runCatching { e.jsonPrimitive.contentOrNull }.getOrNull()
        }?.toHttps()
    }.getOrNull()

    /** /song/detail 的 mv 字段：查询某首歌是否有关联 MV */
    suspend fun songMv(songId: Long): Long? = apiRunCatching {
        val root = json.parseToJsonElement(
            client.get("/song/detail", mapOf("ids" to songId.toString())),
        ).jsonObject
        val song = root["songs"]?.jsonArray?.firstOrNull()?.jsonObject ?: return@apiRunCatching null
        song["mv"]?.jsonPrimitive?.longOrNull?.takeIf { it > 0 }
    }.getOrNull()

    suspend fun url(id: Long): String? = apiRunCatching {
        json.decodeFromString<MvUrlResponse>(
            client.get("/mv/url", mapOf("id" to id.toString())),
        ).data?.url?.takeIf { it.isNotBlank() }?.toHttps()
    }.getOrNull()
}

@kotlinx.serialization.Serializable
data class MvInfo(
    val code: Int = 0,
    val likedCount: Int = 0,
    val shareCount: Int = 0,
    val commentCount: Int = 0,
    val liked: Boolean = false,
)

/** R-510：视频/MV 元数据；用于本地视频锁屏封面与 SAF 补标签。 */
data class MvMetadata(
    val title: String = "",
    val artist: String = "",
    val cover: String? = null,
)
