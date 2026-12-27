package cn.mmusic.app.data.api

import cn.mmusic.app.data.model.Track
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
data class ProgramItem(
    val id: Long = 0,
    val name: String = "",
    val coverUrl: String? = null,
    val description: String? = null,
    val duration: Long = 0,
    val dj: DjUser? = null,
    val mainSong: Track? = null,
)

@Serializable
data class DjUser(val nickname: String? = null, val avatarUrl: String? = null)

@Serializable
private data class ProgramResponse(val code: Int = 0, val programs: List<ProgramItem> = emptyList())

class ProgramRepository(private val client: NeteaseClient) {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true; coerceInputValues = true }

    suspend fun recommend(limit: Int = 20, offset: Int = 0): List<ProgramItem> = apiRunCatching {
        json.decodeFromString<ProgramResponse>(
            client.get(
                "/program/recommend",
                mapOf("limit" to limit.toString(), "offset" to offset.toString()),
            ),
        ).programs
    }.getOrDefault(emptyList())
}
