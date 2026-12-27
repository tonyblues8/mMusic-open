package cn.mmusic.app.data.api

import cn.mmusic.app.data.model.Track
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** 推荐 MV（/personalized/mv） */
@Serializable
data class RecommendedMv(
    val id: Long = 0,
    val name: String = "",
    val picUrl: String? = null,
    val artistName: String? = null,
    val playCount: Long = 0,
    val duration: Long = 0,
)

/** 排行榜歌手（/toplist/artist） */
@Serializable
data class RankedArtist(
    val id: Long = 0,
    val name: String = "",
    val picUrl: String? = null,
    val musicSize: Int = 0,
    val albumSize: Int = 0,
)

@Serializable
private data class PersonalizedDjProgramResponse(
    val code: Int = 0,
    val result: List<DjProgramEntry> = emptyList(),
)

@Serializable
data class DjProgramEntry(
    val id: Long = 0,
    val name: String = "",
    val picUrl: String? = null,
    val copywriter: String? = null,
    val program: ProgramItem? = null,
)

@Serializable
private data class TopSongResponse(val code: Int = 0, val data: List<Track> = emptyList())

@Serializable
private data class PersonalizedMvResponse(val code: Int = 0, val result: List<RecommendedMv> = emptyList())

@Serializable
private data class ToplistArtistResponse(val code: Int = 0, val list: ToplistArtistList? = null)

@Serializable
private data class ToplistArtistList(val artists: List<RankedArtist> = emptyList())

/**
 * 新歌速递（地区）、推荐 MV、歌手榜。
 * 0.9.179（R-218/R-219/R-220）新增；响应字段与 DESIGN-API.md 对齐。
 */
class RecommendRepository(private val client: NeteaseClient) {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true; coerceInputValues = true }

    /** 新歌速递：type 0 全部 / 7 华语 / 96 欧美 / 8 日本 / 16 韩国 */
    suspend fun topSongs(type: Int, limit: Int = 100): List<Track> = apiRunCatching {
        json.decodeFromString<TopSongResponse>(
            client.get("/top/song", mapOf("type" to type.toString(), "limit" to limit.toString())),
        ).data
    }.getOrDefault(emptyList())

    /** 推荐电台（/personalized/djprogram）：带 mainSong，可直接入播放队列 */
    suspend fun personalizedDjPrograms(): List<DjProgramEntry> = apiRunCatching {
        json.decodeFromString<PersonalizedDjProgramResponse>(
            client.get("/personalized/djprogram"),
        ).result
    }.getOrDefault(emptyList())

    /** 推荐 MV */
    suspend fun personalizedMvs(): List<RecommendedMv> = apiRunCatching {
        json.decodeFromString<PersonalizedMvResponse>(client.get("/personalized/mv")).result
    }.getOrDefault(emptyList())

    /** 排行榜歌手：type 1 华语 / 2 欧美 / 3 韩国 / 4 日本 */
    suspend fun toplistArtists(type: Int): List<RankedArtist> = apiRunCatching {
        json.decodeFromString<ToplistArtistResponse>(
            client.get("/toplist/artist", mapOf("type" to type.toString())),
        ).list?.artists.orEmpty()
    }.getOrDefault(emptyList())
}
