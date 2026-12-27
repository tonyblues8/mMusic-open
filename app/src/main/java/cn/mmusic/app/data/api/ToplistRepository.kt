package cn.mmusic.app.data.api

import cn.mmusic.app.data.model.CardItem
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
private data class ToplistResponse(val code: Int = 0, val list: List<ToplistItem> = emptyList())

@Serializable
private data class ToplistItem(
    val id: Long = 0,
    val name: String = "",
    val coverImgUrl: String? = null,
    val updateFrequency: String? = null,
    val trackCount: Int = 0,
    val playCount: Long = 0,
)

class ToplistRepository(private val client: NeteaseClient) {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true; coerceInputValues = true }

    suspend fun toplist(): List<CardItem> = apiRunCatching {
        json.decodeFromString<ToplistResponse>(client.get("/toplist")).list.map {
            CardItem(
                id = it.id,
                name = it.name,
                picUrl = it.coverImgUrl,
                playCount = it.playCount,
                trackCount = it.trackCount,
                copywriter = it.updateFrequency,
            )
        }
    }.getOrDefault(emptyList())
}
