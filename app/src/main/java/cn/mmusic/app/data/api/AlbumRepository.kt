package cn.mmusic.app.data.api

import cn.mmusic.app.data.model.AlbumDetail
import cn.mmusic.app.data.model.AlbumDetailResponse
import cn.mmusic.app.data.model.ArtistAlbumItem
import cn.mmusic.app.data.model.ArtistAlbumResponse
import cn.mmusic.app.data.model.ArtistMvItem
import cn.mmusic.app.data.model.ArtistMvResponse
import cn.mmusic.app.data.model.Track
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull

/** 专辑 / 歌手 MV / 歌手专辑（R-171） */
class AlbumRepository(private val client: NeteaseClient) {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true; coerceInputValues = true }

    suspend fun artistMvs(id: Long, limit: Int = 30, offset: Int = 0): Pair<List<ArtistMvItem>, Boolean> =
        apiRunCatching {
            val r = json.decodeFromString<ArtistMvResponse>(
                client.get(
                    "/artist/mv",
                    mapOf("id" to id.toString(), "limit" to limit.toString(), "offset" to offset.toString()),
                ),
            )
            r.mvs to r.hasMore
        }.getOrDefault(emptyList<ArtistMvItem>() to false)

    suspend fun artistAlbums(id: Long, limit: Int = 30, offset: Int = 0): Pair<List<ArtistAlbumItem>, Boolean> =
        apiRunCatching {
            val r = json.decodeFromString<ArtistAlbumResponse>(
                client.get(
                    "/artist/album",
                    mapOf("id" to id.toString(), "limit" to limit.toString(), "offset" to offset.toString()),
                ),
            )
            r.hotAlbums to r.more
        }.getOrDefault(emptyList<ArtistAlbumItem>() to false)

    /** 专辑详情 + 歌曲列表 */
    /** 是否已收藏该专辑（用收藏专辑列表判断，详情接口不保证返回 isSub） */
    suspend fun isSubscribed(id: Long): Boolean = apiRunCatching {
        var offset = 0
        repeat(10) {
            val root = json.parseToJsonElement(
                client.get("/album/sublist", mapOf("limit" to "100", "offset" to offset.toString())),
            ).jsonObject
            val arr = root["data"]?.jsonArray ?: return@apiRunCatching false
            if (arr.any { it.jsonObject["id"]?.jsonPrimitive?.longOrNull == id }) return@apiRunCatching true
            if (arr.size < 100) return@apiRunCatching false
            offset += arr.size
        }
        false
    }.getOrDefault(false)

    /** 收藏/取消收藏专辑 */
    suspend fun subscribe(id: Long, on: Boolean): Boolean = apiRunCatching {
        val body = client.get(
            "/album/sub",
            mapOf("id" to id.toString(), "t" to if (on) "1" else "0"),
        )
        val root = json.parseToJsonElement(body).jsonObject
        val code = root["code"]?.jsonPrimitive?.content?.toIntOrNull()
            ?: root["body"]?.jsonObject?.get("code")?.jsonPrimitive?.content?.toIntOrNull()
        android.util.Log.d("mMusic", "album subscribe id=$id on=$on code=$code body=${body.take(160)}")
        code == 200
    }.getOrDefault(false)

    suspend fun album(id: Long): Pair<AlbumDetail?, List<Track>> = apiRunCatching {
        val r = json.decodeFromString<AlbumDetailResponse>(
            client.get("/album", mapOf("id" to id.toString())),
        )
        r.album to r.songs
    }.getOrDefault(null to emptyList())
}
