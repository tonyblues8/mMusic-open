package cn.mmusic.app.data.api

import cn.mmusic.app.data.model.CardItem
import cn.mmusic.app.data.model.CatItem
import cn.mmusic.app.data.model.CatListResponse
import cn.mmusic.app.data.model.TopPlaylistResponse
import kotlinx.serialization.json.Json

class CategoryRepository(private val client: NeteaseClient) {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true; coerceInputValues = true }

    /** 歌单分类：categories 是 {0:语种,1:风格,2:场景,3:情感,4:主题}，sub 是具体分类 */
    suspend fun catList(): Pair<List<CatItem>, Map<String, String>> {
        val resp = json.decodeFromString<CatListResponse>(client.get("/playlist/catlist"))
        return resp.sub to resp.categories
    }

    suspend fun byCategory(cat: String, limit: Int = 30, offset: Int = 0): Pair<List<CardItem>, Boolean> {
        val resp = json.decodeFromString<TopPlaylistResponse>(
            client.get(
                "/top/playlist",
                mapOf("cat" to cat, "limit" to limit.toString(), "offset" to offset.toString()),
            ),
        )
        return resp.playlists to resp.more
    }

    suspend fun highQuality(limit: Int = 20, before: Long = 0): Pair<List<CardItem>, Long> {
        val params = buildMap {
            put("limit", limit.toString())
            if (before > 0) put("before", before.toString())
        }
        val resp = json.decodeFromString<TopPlaylistResponse>(client.get("/top/playlist/highquality", params))
        // before 游标用 lasttime；more=false 时返回 0 表示到底
        return resp.playlists to if (resp.more) resp.lasttime else 0L
    }
}
