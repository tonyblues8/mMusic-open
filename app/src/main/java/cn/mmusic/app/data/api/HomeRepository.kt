package cn.mmusic.app.data.api

import cn.mmusic.app.data.model.HomeBlock
import cn.mmusic.app.data.model.HomeResponse
import kotlinx.serialization.json.Json

data class HomePage(
    val blocks: List<HomeBlock>,
    val cursor: String?,
    val hasMore: Boolean,
)

class HomeRepository(private val client: NeteaseClient) {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true; coerceInputValues = true }

    suspend fun loadBlocks(cursor: String? = null): HomePage {
        val params = buildMap {
            put("refresh", "false")
            if (!cursor.isNullOrBlank()) put("cursor", cursor)
        }
        val body = client.get("/homepage/block/page", params)
        val resp = json.decodeFromString<HomeResponse>(body)
        return HomePage(
            blocks = resp.data?.blocks.orEmpty(),
            cursor = resp.data?.cursor,
            hasMore = resp.data?.hasMore == true,
        )
    }
}
