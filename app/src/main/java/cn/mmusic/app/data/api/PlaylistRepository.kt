package cn.mmusic.app.data.api

import cn.mmusic.app.data.model.PlaylistDetail
import cn.mmusic.app.data.model.PlaylistDetailResponse
import cn.mmusic.app.data.model.Track
import cn.mmusic.app.data.model.TrackPageResponse
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

class PlaylistRepository(private val client: NeteaseClient) {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true; coerceInputValues = true }

    suspend fun detail(id: Long): PlaylistDetail? {
        val body = client.get("/playlist/detail", mapOf("id" to id.toString()))
        return json.decodeFromString<PlaylistDetailResponse>(body).playlist
    }

    /**
     * 分页取曲目。服务端单页上限 1000（limit=1500 直接 400），这里用 pageSize 控制。
     */
    suspend fun tracks(id: Long, offset: Int = 0, pageSize: Int = PAGE_SIZE): List<Track> {
        val body = client.get(
            "/playlist/track/all",
            mapOf(
                "id" to id.toString(),
                "limit" to pageSize.toString(),
                "offset" to offset.toString(),
            ),
        )
        return json.decodeFromString<TrackPageResponse>(body).songs
    }

    /** 收藏/取消收藏歌单 */
    /** R-273：返回具体失败原因（code/message），供 UI 区分「登录过期/网络/不支持」 */
    suspend fun subscribeResult(id: Long, on: Boolean): Result<Unit> = runCatching {
        // 文档：t=1 收藏，t=2 取消收藏（之前取消传 0，部分实现会当成未知操作）
        val body = client.get(
            "/playlist/subscribe",
            mapOf("id" to id.toString(), "t" to if (on) "1" else "2"),
        )
        val root = json.parseToJsonElement(body).jsonObject
        fun codeOf(obj: kotlinx.serialization.json.JsonObject): Int? =
            obj["code"]?.jsonPrimitive?.content?.toIntOrNull()
        val code = codeOf(root) ?: root["body"]?.jsonObject?.let { codeOf(it) }
        val msg = root["message"]?.jsonPrimitive?.content
            ?: root["msg"]?.jsonPrimitive?.content
            ?: root["body"]?.jsonObject?.get("message")?.jsonPrimitive?.content
        android.util.Log.d(
            "mMusic",
            "playlist subscribe id=$id on=$on code=$code msg=$msg body=${body.take(160)}",
        )
        if (code != 200) throw SubscribeException(code ?: -1, msg.orEmpty())
    }

    suspend fun subscribe(id: Long, on: Boolean): Boolean = subscribeResult(id, on).isSuccess

    /** R-275：收藏接口的业务错误（405=操作过于频繁），UI 据此区分重试/冷却 */
    class SubscribeException(val code: Int, val apiMessage: String) :
        Exception("code=$code ${apiMessage}".trim())

    /** 把歌曲加入歌单 */
    suspend fun addTracks(pid: Long, songIds: List<Long>): Boolean = apiRunCatching {
        val body = client.get("/playlist/tracks", mapOf(
            "op" to "add", "pid" to pid.toString(), "tracks" to songIds.joinToString(","),
        ))
        val root = json.parseToJsonElement(body).jsonObject
        val inner = root["body"]?.jsonObject
        val code = inner?.get("code")?.toString()?.trim('"')?.toIntOrNull()
        val message = inner?.get("message")?.toString()?.trim('"').orEmpty()
        // 502 = 歌单内歌曲重复，对用户来说已经收藏成功
        code == 200 || message.contains("重复")
    }.getOrDefault(false)

    companion object {
        const val PAGE_SIZE = 100
    }
}
