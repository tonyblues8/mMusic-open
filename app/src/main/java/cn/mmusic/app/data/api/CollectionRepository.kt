package cn.mmusic.app.data.api

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull

/** 「我喜欢的专辑/歌手/MV」「我收藏的电台」等收藏列表。 */
data class CollectionItem(
    val id: Long,
    val title: String,
    val cover: String?,
    val subtitle: String = "",
    val artist: String? = null,
)

class CollectionRepository(private val client: NeteaseClient) {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    private suspend fun fetch(path: String, key: String, limit: Int, offset: Int): Pair<List<CollectionItem>, Boolean> {
        val raw = runCatching {
            client.get(path, mapOf("limit" to limit.toString(), "offset" to offset.toString()))
        }.getOrNull() ?: return emptyList<CollectionItem>() to false
        val root = runCatching { json.parseToJsonElement(raw).jsonObject }.getOrNull()
            ?: return emptyList<CollectionItem>() to false
        val arr = (root[key] ?: root["data"])?.jsonArray ?: emptyList()
        val more = root["more"]?.jsonPrimitive?.contentOrNull?.toBooleanStrictOrNull()
            ?: root["hasMore"]?.jsonPrimitive?.contentOrNull?.toBooleanStrictOrNull()
            ?: (arr.size >= limit)
        return arr.mapNotNull { e -> toItem(path, e.jsonObject) } to more
    }

    private fun toItem(path: String, o: JsonObject): CollectionItem? {
        if (path.startsWith("/mv")) {
            val vid = o["vid"]?.jsonPrimitive?.longOrNull
                ?: o["id"]?.jsonPrimitive?.longOrNull ?: return null
            val title = o["title"]?.jsonPrimitive?.contentOrNull
                ?: o["name"]?.jsonPrimitive?.contentOrNull ?: return null
            val creator = o["creator"]?.jsonArray?.firstOrNull()?.jsonObject
                ?.get("userName")?.jsonPrimitive?.contentOrNull
            val playTime = o["playTime"]?.jsonPrimitive?.longOrNull ?: 0L
            return CollectionItem(
                vid, title,
                o["coverUrl"]?.jsonPrimitive?.contentOrNull ?: o["cover"]?.jsonPrimitive?.contentOrNull,
                if (playTime > 0) cn.mmusic.app.data.model.formatPlayCount(playTime) else "",
                creator,
            )
        }
        val id = o["id"]?.jsonPrimitive?.longOrNull
            ?: o["userId"]?.jsonPrimitive?.longOrNull
            ?: return null
        val name = o["name"]?.jsonPrimitive?.contentOrNull
            ?: o["title"]?.jsonPrimitive?.contentOrNull
            ?: return null
        return when {
            path.startsWith("/album") -> CollectionItem(
                id, name, o["picUrl"]?.jsonPrimitive?.contentOrNull,
                listOfNotNull(
                    o["artist"]?.jsonObject?.get("name")?.jsonPrimitive?.contentOrNull,
                    o["size"]?.jsonPrimitive?.contentOrNull?.let { "$it 首" },
                ).joinToString(" · "),
            )
            path.startsWith("/artist") -> CollectionItem(
                id, name, o["picUrl"]?.jsonPrimitive?.contentOrNull,
                o["albumSize"]?.jsonPrimitive?.contentOrNull?.let { "$it 张专辑" }.orEmpty(),
            )
            path.startsWith("/dj") -> CollectionItem(
                id, name, o["picUrl"]?.jsonPrimitive?.contentOrNull,
                o["programCount"]?.jsonPrimitive?.contentOrNull?.let { "$it 个节目" }.orEmpty(),
            )
            else -> CollectionItem(id, name, null)
        }
    }

    suspend fun albums(limit: Int = 30, offset: Int = 0) = fetch("/album/sublist", "data", limit, offset)
    suspend fun artists(limit: Int = 30, offset: Int = 0) = fetch("/artist/sublist", "data", limit, offset)
    suspend fun mvs(limit: Int = 30, offset: Int = 0) = fetch("/mv/sublist", "data", limit, offset)
    suspend fun radios(limit: Int = 30, offset: Int = 0) = fetch("/dj/sublist", "djRadios", limit, offset)
}
