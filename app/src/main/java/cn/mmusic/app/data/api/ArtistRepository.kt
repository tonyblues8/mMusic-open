package cn.mmusic.app.data.api

import cn.mmusic.app.data.model.ArtistDetailInfo
import cn.mmusic.app.data.model.ArtistDetailResponse
import cn.mmusic.app.data.model.ArtistListResponse
import cn.mmusic.app.data.model.ArtistSummary
import cn.mmusic.app.data.model.ArtistTopSongsResponse
import cn.mmusic.app.data.model.Track
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull

class ArtistRepository(private val client: NeteaseClient) {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true; coerceInputValues = true }

    /**
     * 全部歌星。area: -1 全部, 7 华语, 96 欧美, 8 日本, 16 韩国, 0 其他
     * initial: 返回名字首字母为它的艺人，空表示热门
     */
    suspend fun artists(area: Int = -1, initial: String = "", limit: Int = 60, offset: Int = 0): Pair<List<ArtistSummary>, Boolean> {
        val params = buildMap {
            put("type", "1")
            put("area", area.toString())
            put("limit", limit.toString())
            put("offset", offset.toString())
            if (initial.isNotBlank()) put("initial", initial)
        }
        val resp = json.decodeFromString<ArtistListResponse>(client.get("/artist/list", params))
        return resp.artists to resp.more
    }

    suspend fun detail(id: Long): ArtistDetailInfo? =
        json.decodeFromString<ArtistDetailResponse>(
            client.get("/artist/detail", mapOf("id" to id.toString())),
        ).data?.artist

    /** 是否已关注该歌手（用收藏歌手列表判断，服务端详情不保证返回 followed） */
    suspend fun isFollowed(id: Long): Boolean = apiRunCatching {
        var offset = 0
        repeat(10) {
            val root = json.parseToJsonElement(
                client.get("/artist/sublist", mapOf("limit" to "100", "offset" to offset.toString())),
            ).jsonObject
            val arr = root["data"]?.jsonArray ?: return@apiRunCatching false
            if (arr.any { it.jsonObject["id"]?.jsonPrimitive?.longOrNull == id }) return@apiRunCatching true
            if (arr.size < 100) return@apiRunCatching false
            offset += arr.size
        }
        false
    }.getOrDefault(false)

    /** 关注/取消关注歌手 */
    suspend fun follow(id: Long, on: Boolean): Boolean = apiRunCatching {
        val body = client.get(
            "/artist/sub",
            mapOf("id" to id.toString(), "t" to if (on) "1" else "0"),
        )
        val root = json.parseToJsonElement(body).jsonObject
        val code = root["code"]?.jsonPrimitive?.content?.toIntOrNull()
            ?: root["body"]?.jsonObject?.get("code")?.jsonPrimitive?.content?.toIntOrNull()
        android.util.Log.d("mMusic", "artist follow id=$id on=$on code=$code body=${body.take(160)}")
        code == 200
    }.getOrDefault(false)

    /** 歌手详细介绍（/artist/desc）：返回分段（标题 + 正文），没有则空 */
    suspend fun desc(id: Long): List<cn.mmusic.app.data.model.ArtistDescSection> =
        runCatching {
            json.decodeFromString<cn.mmusic.app.data.model.ArtistDescResponse>(
                client.get("/artist/desc", mapOf("id" to id.toString())),
            ).introduction.filter { it.txt.isNotBlank() }
        }.getOrDefault(emptyList())

    suspend fun topSongs(id: Long): List<Track> =
        json.decodeFromString<ArtistTopSongsResponse>(
            client.get("/artist/top/song", mapOf("id" to id.toString())),
        ).songs
}
