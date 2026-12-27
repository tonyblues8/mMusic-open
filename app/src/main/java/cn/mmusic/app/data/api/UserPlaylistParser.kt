package cn.mmusic.app.data.api

import cn.mmusic.app.data.model.CardItem
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
private data class UserPlaylistResponse(val code: Int = 0, val playlist: List<UserPlaylistItem> = emptyList())

@Serializable
private data class UserPlaylistItem(
    val id: Long = 0,
    val name: String = "",
    val coverImgUrl: String? = null,
    val playCount: Long = 0,
    val trackCount: Int = 0,
)

object UserPlaylistParser {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true; coerceInputValues = true }

    fun parse(body: String): List<CardItem> = apiRunCatching {
        json.decodeFromString<UserPlaylistResponse>(body).playlist.map {
            CardItem(
                id = it.id,
                name = it.name,
                picUrl = it.coverImgUrl,
                playCount = it.playCount,
                trackCount = it.trackCount,
            )
        }
    }.getOrDefault(emptyList())
}
