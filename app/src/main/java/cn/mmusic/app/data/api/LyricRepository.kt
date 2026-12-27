package cn.mmusic.app.data.api

import cn.mmusic.app.data.model.LyricParser
import cn.mmusic.app.data.model.Lyrics
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
private data class LyricNewResponse(
    val code: Int = 0,
    val lrc: LyricBody? = null,
    val yrc: LyricBody? = null,
)

@Serializable
private data class LyricBody(val lyric: String? = null)

class LyricRepository(private val client: NeteaseClient) {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true; coerceInputValues = true }

    suspend fun load(songId: Long): Lyrics {
        val body = client.get("/lyric/new", mapOf("id" to songId.toString()))
        val resp = json.decodeFromString<LyricNewResponse>(body)
        return LyricParser.parse(resp.yrc?.lyric, resp.lrc?.lyric)
    }
}
