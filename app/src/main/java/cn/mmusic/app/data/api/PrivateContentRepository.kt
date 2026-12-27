package cn.mmusic.app.data.api

import cn.mmusic.app.data.model.PrivateContent
import cn.mmusic.app.data.model.PrivateContentResponse
import kotlinx.serialization.json.Json

/** 独家放送（R-170）：/personalized/privatecontent/list 分页 */
class PrivateContentRepository(private val client: NeteaseClient) {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true; coerceInputValues = true }

    /** 返回 (条目, 是否还有更多) */
    suspend fun list(limit: Int = 60, offset: Int = 0): Pair<List<PrivateContent>, Boolean> =
        apiRunCatching {
            val r = json.decodeFromString<PrivateContentResponse>(
                client.get(
                    "/personalized/privatecontent/list",
                    mapOf("limit" to limit.toString(), "offset" to offset.toString()),
                ),
            )
            r.result to r.more
        }.getOrDefault(emptyList<PrivateContent>() to false)
}
