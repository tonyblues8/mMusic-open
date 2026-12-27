package cn.mmusic.app.data.api

import cn.mmusic.app.data.model.SearchResponse
import cn.mmusic.app.data.model.SongSearchPageResponse
import cn.mmusic.app.data.model.toSearchSong
import cn.mmusic.app.data.model.SearchSong
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull

data class LyricHit(
    val song: SearchSong,
    val matchedLyric: String?,
    val highlight: String?,
)

data class CloudSearchItem(
    val id: Long,
    val title: String,
    val subtitle: String = "",
    val cover: String? = null,
    val extra: String = "",
    val song: SearchSong? = null,
)

class SearchRepository(private val client: NeteaseClient) {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true; coerceInputValues = true }

    suspend fun search(keywords: String, limit: Int = 50, offset: Int = 0): List<SearchSong> {
        if (keywords.isBlank()) return emptyList()
        // R-144：改用新版单曲搜索分页接口（v9.6.13 客户端在用），
        // 返回的 simpleSongData 里已带 picUrl，不用再为封面多打一次 /song/detail
        val body = client.get(
            "/search/song/list/page",
            mapOf(
                "keyword" to keywords,
                "limit" to limit.toString(),
                "offset" to offset.toString(),
            ),
        )
        val resp = json.decodeFromString<SongSearchPageResponse>(body)
        var songs = resp.data.resources.mapNotNull { it.baseInfo.simpleSongData?.toSearchSong() }
        // 该接口会被服务端限流（code 405/空 resources），失败时回退 /cloudsearch type=1
        if (resp.code != 200 || songs.isEmpty()) {
            songs = cloudSongs(keywords, limit, offset)
        }
        if (songs.isNotEmpty()) putCache(keywords, songs)
        return songs
    }

    /** /cloudsearch?type=1 的回退解析（ar/al/dt 新字段） */
    private suspend fun cloudSongs(keywords: String, limit: Int, offset: Int): List<SearchSong> {
        return apiRunCatching {
            val root = json.parseToJsonElement(
                client.get("/cloudsearch", mapOf(
                    "keywords" to keywords, "type" to "1",
                    "limit" to limit.toString(), "offset" to offset.toString(),
                )),
            ).jsonObject["result"]?.jsonObject ?: return emptyList()
            val songs = root["songs"]?.jsonArray ?: emptyList()
            songs.mapNotNull { e ->
                val o = e.jsonObject
                val id = o["id"]?.jsonPrimitive?.longOrNull ?: return@mapNotNull null
                val name = o["name"]?.jsonPrimitive?.contentOrNull.orEmpty()
                if (name.isBlank()) return@mapNotNull null
                val artists = o["ar"]?.jsonArray?.map { a ->
                    val ao = a.jsonObject
                    cn.mmusic.app.data.model.ArtistRef(
                        name = ao["name"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                    )
                }.orEmpty()
                val albumObj = o["al"]?.jsonObject
                val album = albumObj?.let {
                    cn.mmusic.app.data.model.AlbumRef(
                        id = it["id"]?.jsonPrimitive?.longOrNull ?: 0L,
                        name = it["name"]?.jsonPrimitive?.contentOrNull,
                        picUrl = it["picUrl"]?.jsonPrimitive?.contentOrNull,
                    )
                }
                SearchSong(id, name, artists, album, o["dt"]?.jsonPrimitive?.longOrNull ?: 0L)
            }
        }.getOrDefault(emptyList())
    }

    /** 按歌词搜索（R-141） */
    suspend fun searchByLyric(keyword: String, limit: Int = 50): List<LyricHit> {
        if (keyword.isBlank()) return emptyList()
        return apiRunCatching {
            json.decodeFromString<cn.mmusic.app.data.model.LyricSearchResponse>(
                client.get("/search/lyric", mapOf("keyword" to keyword, "limit" to limit.toString())),
            ).data.resources.mapNotNull { r ->
                val song = r.song ?: return@mapNotNull null
                LyricHit(song.toSearchSong(), r.matchedLyric, r.highlightText)
            }
        }.getOrDefault(emptyList())
    }

    /** 用 /song/detail 补齐封面（失败就用原数据，不影响搜索） */
    private suspend fun enrich(songs: List<SearchSong>): List<SearchSong> {
        if (songs.isEmpty()) return songs
        val details = apiRunCatching {
            json.decodeFromString<SearchSongsDetailResponse>(
                client.get("/song/detail", mapOf("ids" to songs.joinToString(",") { it.id.toString() })),
            ).songs
        }.getOrNull() ?: return songs
        val byId = details.associateBy { it.id }
        return songs.map { song ->
            val detail = byId[song.id] ?: return@map song
            song.copy(
                album = detail.al ?: song.album,
                artists = detail.ar.ifEmpty { song.artists },
                duration = if (detail.dt > 0) detail.dt else song.duration,
            )
        }
    }

    /**
     * 多类型搜索（/cloudsearch）：1 单曲 / 10 专辑 / 100 歌手 / 1000 歌单 /
     * 1002 用户 / 1004 MV / 1009 电台 / 1014 视频；1018 综合走歌曲搜索；
     * 2000 声音走 /search（cloudsearch 返回空）。
     */
    suspend fun searchByType(keywords: String, type: Int, limit: Int = 30, offset: Int = 0): List<CloudSearchItem> {
        if (keywords.isBlank()) return emptyList()
        if (type == 1 || type == 1018) {
            return search(keywords, limit, offset).map {
                CloudSearchItem(
                    id = it.id, title = it.name,
                    subtitle = it.artists.mapNotNull { a -> a.name }.joinToString("/"),
                    cover = it.album?.picUrl, extra = formatDuration(it.duration), song = it,
                )
            }
        }
        if (type == 2000) return soundSearch(keywords, limit, offset)
        return apiRunCatching {
            val root = json.parseToJsonElement(
                client.get(
                    "/cloudsearch",
                    mapOf("keywords" to keywords, "type" to type.toString(),
                        "limit" to limit.toString(), "offset" to offset.toString()),
                ),
            ).jsonObject["result"]?.jsonObject
            if (root == null) emptyList() else mapCloudSearchItems(root, type)
        }.getOrDefault(emptyList())
    }
    private suspend fun soundSearch(keywords: String, limit: Int, offset: Int): List<CloudSearchItem> = apiRunCatching {
        val root = json.parseToJsonElement(
            client.get("/search", mapOf("keywords" to keywords, "type" to "2000",
                "limit" to limit.toString(), "offset" to offset.toString())),
        ).jsonObject["data"]?.jsonObject
        val resources = root?.get("resources")?.jsonArray ?: emptyList()
        resources.mapNotNull { e ->
            val o = e.jsonObject
            val ui = o["uiElement"]?.jsonObject ?: return@mapNotNull null
            val title = ui["mainTitle"]?.jsonObject?.let { it["title"]?.jsonPrimitive?.contentOrNull }.orEmpty()
            if (title.isBlank()) return@mapNotNull null
            CloudSearchItem(
                o["resourceId"]?.jsonPrimitive?.longOrNull ?: 0L,
                title,
                ui["subTitle"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                ui["image"]?.jsonObject?.get("imageUrl")?.jsonPrimitive?.contentOrNull,
            )
        }
    }.getOrDefault(emptyList())

    companion object {
        // 从播放页返回时页面会重建，靠这个小缓存把上次结果立刻恢复出来
        private val cache = object : LinkedHashMap<String, List<SearchSong>>(16, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<SearchSong>>?) = size > 20
        }

        fun cached(keyword: String): List<SearchSong>? = cache[keyword]
        fun putCache(keyword: String, songs: List<SearchSong>) {
            cache[keyword] = songs
        }
    }

    /** 热搜榜关键词 */
    suspend fun hotKeywords(): List<String> = apiRunCatching {
        val body = client.get("/search/hot/detail")
        val root = json.parseToJsonElement(body).jsonObject
        root["data"]?.jsonArray?.mapNotNull {
            it.jsonObject["searchWord"]?.jsonPrimitive?.contentOrNull
        }.orEmpty()
    }.getOrDefault(emptyList())

    /**
     * 搜索联想词，失败就当没有。
     * R-140：改用 App 移动端版 /search/suggest/mobile，参数名必须是 `keyword`
     * （传 keywords/s 会返回 HTTP 400 空体）。
     */
    suspend fun suggest(keywords: String): List<String> {
        if (keywords.isBlank()) return emptyList()
        return apiRunCatching {
            json.decodeFromString<cn.mmusic.app.data.model.SuggestResponse>(
                client.get("/search/suggest/mobile", mapOf("keyword" to keywords)),
            ).data.suggests.mapNotNull { it.keyword.takeIf { k -> k.isNotBlank() } }
        }.getOrDefault(emptyList())
    }
}

private fun formatDuration(ms: Long): String {
    val total = (ms / 1000).coerceAtLeast(0)
    return "%d:%02d".format(total / 60, total % 60)
}

@kotlinx.serialization.Serializable
private data class SearchSongsDetailResponse(
    val code: Int = 0,
    val songs: List<cn.mmusic.app.data.model.Track> = emptyList(),
)

/** `/cloudsearch` 的 result 对象 → 各类型结果行；纯映射，便于 JVM 契约测试。 */
internal fun mapCloudSearchItems(root: kotlinx.serialization.json.JsonObject, type: Int): List<CloudSearchItem> {
    fun arr(key: String) = root[key]?.jsonArray ?: emptyList()
    fun s(o: kotlinx.serialization.json.JsonObject, key: String) =
        o[key]?.jsonPrimitive?.contentOrNull.orEmpty()
    fun l(o: kotlinx.serialization.json.JsonObject, key: String) =
        o[key]?.jsonPrimitive?.longOrNull ?: 0L
    return when (type) {
        10 -> arr("albums").map { e ->
            val o = e.jsonObject
            val artist = o["artist"]?.jsonObject?.let { s(it, "name") }.orEmpty()
            CloudSearchItem(l(o, "id"), s(o, "name"), listOf(artist, "${l(o, "size")} 首").filter { it.isNotBlank() }.joinToString(" · "), s(o, "picUrl"))
        }
        100 -> arr("artists").map { e ->
            val o = e.jsonObject
            CloudSearchItem(l(o, "id"), s(o, "name"),
                listOf("${l(o, "albumSize")} 张专辑", "${l(o, "musicSize")} 首歌").filter { it.isNotBlank() }.joinToString(" · "),
                s(o, "picUrl"))
        }
        1000 -> arr("playlists").map { e ->
            val o = e.jsonObject
            val creator = o["creator"]?.jsonObject?.let {
                s(it, "nickname").ifBlank { s(it, "userName") }
            }.orEmpty()
            CloudSearchItem(l(o, "id"), s(o, "name"),
                listOf(creator, "${l(o, "trackCount")} 首").filter { it.isNotBlank() }.joinToString(" · "),
                s(o, "coverImgUrl"))
        }
        1002 -> arr("userprofiles").map { e ->
            val o = e.jsonObject
            CloudSearchItem(l(o, "userId"), s(o, "nickname"), s(o, "signature"), s(o, "avatarUrl"))
        }
        1004 -> arr("mvs").map { e ->
            val o = e.jsonObject
            CloudSearchItem(l(o, "id"), s(o, "name"), s(o, "artistName"), s(o, "cover"),
                l(o, "playCount").toString())
        }
        1009 -> arr("djRadios").map { e ->
            val o = e.jsonObject
            CloudSearchItem(l(o, "id"), s(o, "name"), "${l(o, "programCount")} 个节目", s(o, "picUrl"))
        }
        1014 -> arr("videos").map { e ->
            val o = e.jsonObject
            // 服务端视频 creator 是数组（[{userId,userName}]）；按对象取会抛异常，整类搜索因此为空。
            val firstCreator = when (val c = o["creator"]) {
                null -> null
                is kotlinx.serialization.json.JsonArray -> c.firstOrNull()?.jsonObject
                else -> runCatching { c.jsonObject }.getOrNull()
            }
            val creator = firstCreator?.let { s(it, "nickname").ifBlank { s(it, "userName") } }.orEmpty()
            CloudSearchItem(l(o, "vid"), s(o, "title"), creator, s(o, "coverUrl"))
        }
        else -> emptyList()
    }
}
