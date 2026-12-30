package cn.mmusic.app.data.api

import cn.mmusic.app.data.model.toHttps
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope

/** 首页扩展栏目（DIFM / 播客 / 数字专辑 / 视频分类 / 推荐节目 / 全部 MV） */
data class ShelfItem(
    val id: Long,
    val title: String,
    val cover: String? = null,
    val subtitle: String = "",
    val songId: Long? = null,
)

class HomeExtrasRepository(
    private val client: NeteaseClient,
    /** 传 app cacheDir 后，视频分类首屏会落盘（10 分钟），重启后再进也不用重新等 2s 的网络 */
    private val cacheDir: java.io.File? = null,
) {
    // 分类页返回时优先用上次结果，避免重新进入一直转圈
    private val videoGroupCache = mutableMapOf<Long, Pair<List<VideoItem>, Boolean>>()
    private val videoDiskCacheFile: java.io.File? = cacheDir?.let { java.io.File(it, "video_group_first_page_v2.json") }
    private val videoDiskCacheTtlMs = 10 * 60 * 1000L
    private var prefetchStarted = false
    // 真实分类接口是否可用：null=未确认，true=可用，false=上游返回空（进程内全局，一次探测即可）
    private var videoGroupRealState: Boolean? = null

    /**
     * 分类名 → 搜索关键词。真实分类接口不可用时的兜底，用实测更准的词（不是分类名原文）：
     * 舞蹈→「舞蹈版」命中 100%，翻唱→「cover」85%，现场→「现场」90%，生活→「生活」95%，
     * 游戏→「game music」60%；听BGM/MV 搜索质量本身一般，保持原名。
     */
    private val videoKeywordTable = mapOf(
        "现场" to "现场",
        "翻唱" to "cover",
        "舞蹈" to "舞蹈版",
        "听BGM" to "BGM",
        "MV" to "MV",
        "生活" to "生活",
        "游戏" to "game music",
        "ACG音乐" to "二次元",
        "最佳饭制" to "粉丝自制",
    )

    private fun videoSearchKeyword(categoryTitle: String): String {
        val name = categoryTitle.trim()
        return videoKeywordTable[name]?.takeIf { it.isNotBlank() } ?: name
    }
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    private fun root(body: String): JsonObject? =
        runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull()

    private fun arr(r: JsonObject, vararg keys: String) =
        keys.firstNotNullOfOrNull { k -> runCatching { r[k]?.jsonArray }.getOrNull() } ?: emptyList()

    private fun str(o: JsonObject, k: String) =
        runCatching { o[k]?.jsonPrimitive?.contentOrNull }.getOrNull()

    private fun lng(o: JsonObject, k: String) =
        runCatching { o[k]?.jsonPrimitive?.longOrNull }.getOrNull()

    /** DIFM 电台（/personalized/djprogram） */
    suspend fun difm(): List<ShelfItem> = apiRunCatching {
        val r = root(client.get("/personalized/djprogram")) ?: return@apiRunCatching emptyList()
        arr(r, "result").mapNotNull { e ->
            val o = e.jsonObject
            val id = lng(o, "id") ?: return@mapNotNull null
            val name = str(o, "name") ?: return@mapNotNull null
            val songId = o["program"]?.jsonObject?.get("mainSong")?.jsonObject?.let { lng(it, "id") }
            ShelfItem(id, name, str(o, "picUrl"), str(o, "copywriter").orEmpty(), songId)
        }
    }.getOrDefault(emptyList())

    /** 播客分类（/dj/category/list，失败退回 /dj/catelist） */
    suspend fun podcastCategories(): List<ShelfItem> = apiRunCatching {
        val r = root(client.get("/dj/category/list")) ?: return@apiRunCatching emptyList()
        val data = r["data"]?.jsonObject
        val parents = data?.get("parentCategoryVoList")?.jsonArray ?: emptyList()

        // 先放所有一级分类（每个都有 coverUrl），不要被第一个分类的子分类占满 9 个位置
        val out = parents.mapNotNull { e ->
            val o = e.jsonObject
            val id = str(o, "id")?.toLongOrNull() ?: return@mapNotNull null
            val name = str(o, "name") ?: return@mapNotNull null
            ShelfItem(id, name, str(o, "coverUrl"))
        }.toMutableList()

        // 一级分类不足 9 个时，再用子分类（无图，文字卡）补齐
        if (out.size < 9) {
            parents.forEach { e ->
                val o = e.jsonObject
                o["subCategoryVO"]?.jsonArray?.forEach { sub ->
                    if (out.size >= 9) return@forEach
                    val so = sub.jsonObject
                    val sn = str(so, "name") ?: return@forEach
                    if (sn != "全部") out += ShelfItem(str(so, "id")?.toLongOrNull() ?: 0L, sn)
                }
            }
        }
        if (out.isNotEmpty()) out else {
            val old = root(client.get("/dj/catelist")) ?: return@apiRunCatching emptyList()
            arr(old, "categories").mapNotNull { e ->
                val o = e.jsonObject
                val id = lng(o, "id") ?: return@mapNotNull null
                val name = str(o, "name") ?: return@mapNotNull null
                ShelfItem(id, name)
            }
        }
    }.getOrDefault(emptyList())

    /** 数字专辑-语种风格馆（/album/list/style） */
    suspend fun digitalAlbums(area: String, limit: Int = 30, offset: Int = 0): List<ShelfItem> = apiRunCatching {
        val r = root(
            client.get("/album/list/style", mapOf("area" to area, "limit" to limit.toString(), "offset" to offset.toString())),
        ) ?: return@apiRunCatching emptyList()
        arr(r, "albumProducts").mapNotNull { e ->
            val o = e.jsonObject
            val id = lng(o, "albumId") ?: return@mapNotNull null
            val name = str(o, "albumName") ?: return@mapNotNull null
            ShelfItem(id, name, str(o, "coverUrl"), str(o, "artistName").orEmpty())
        }
    }.getOrDefault(emptyList())

    /** 视频分类（/video/category/list） */
    suspend fun videoCategories(): List<ShelfItem> = apiRunCatching {
        // 优先用 /video/category/list（分组 id 可用于 /video/group）；失败再退回 group/list
        val first = root(client.get("/video/category/list"))
        if (first != null) {
            val list = arr(first, "data")
            if (list.isNotEmpty()) {
                return@apiRunCatching list.mapNotNull { e ->
                    val o = e.jsonObject
                    val id = lng(o, "id") ?: return@mapNotNull null
                    val name = str(o, "name") ?: return@mapNotNull null
                    ShelfItem(id, name, str(o, "iconUrl") ?: str(o, "picUrl"))
                }
            }
        }
        val r = root(client.get("/video/group/list")) ?: return@apiRunCatching emptyList()
        arr(r, "data").mapNotNull { e ->
            val o = e.jsonObject
            val id = lng(o, "id") ?: return@mapNotNull null
            val name = str(o, "name") ?: return@mapNotNull null
            ShelfItem(id, name)
        }
    }.getOrDefault(emptyList())

    /**
     * 「云音乐私人雷达」账号下的雷达歌单与趋势歌单。
     * 该账号 uid 固定；两类按名称区分，各自横向展示，不做“更多”分页。
     */
    suspend fun radarAndTrendPlaylists(): Pair<List<ShelfItem>, List<ShelfItem>> = apiRunCatching {
        val r = root(
            client.get(
                "/user/playlist",
                mapOf("uid" to "1287293193", "limit" to "100"),
            ),
        ) ?: return@apiRunCatching emptyList<ShelfItem>() to emptyList()
        val all = arr(r, "playlist", "data").mapNotNull { e ->
            val o = e.jsonObject
            val id = lng(o, "id") ?: return@mapNotNull null
            val name = str(o, "name") ?: return@mapNotNull null
            ShelfItem(id, name, str(o, "coverImgUrl"))
        }
        val radar = all.filter {
            it.title.contains("雷达") && !it.title.contains("喜欢的音乐") && !it.title.contains("新歌雷达")
        }.take(8)
        val trend = all.filter { it.title.contains("趋势") }.take(13)
        radar to trend
    }.getOrDefault(emptyList<ShelfItem>() to emptyList())

    /** 推荐节目（/program/recommend） */
    suspend fun recommendPrograms(limit: Int = 30, offset: Int = 0): List<ShelfItem> = apiRunCatching {
        val r = root(
            client.get("/program/recommend", mapOf("limit" to limit.toString(), "offset" to offset.toString())),
        ) ?: return@apiRunCatching emptyList()
        arr(r, "programs").mapNotNull { e ->
            val o = e.jsonObject
            val id = lng(o, "id") ?: return@mapNotNull null
            val main = o["mainSong"]?.jsonObject
            val radio = o["radio"]?.jsonObject
            val name = main?.let { str(it, "name") } ?: str(o, "name") ?: return@mapNotNull null
            val cover = main?.get("al")?.jsonObject?.let { str(it, "picUrl") }
                ?: radio?.let { str(it, "picUrl") }
            val songId = main?.let { lng(it, "id") }
            ShelfItem(id, name, cover, radio?.let { str(it, "name") }.orEmpty(), songId)
        }
    }.getOrDefault(emptyList())

    /** 全部 MV（/mv/all，area/type 见文档） */
    suspend fun mvAll(area: String, type: String, limit: Int = 30, offset: Int = 0): Pair<List<ShelfItem>, Boolean> =
        apiRunCatching {
            val params = buildMap {
                put("limit", limit.toString())
                put("offset", offset.toString())
                if (area.isNotBlank()) put("area", area)
                if (type.isNotBlank()) put("type", type)
            }
            val r = root(client.get("/mv/all", params)) ?: return@apiRunCatching emptyList<ShelfItem>() to false
            val list = arr(r, "data").mapNotNull { e ->
                val o = e.jsonObject
                val id = lng(o, "id") ?: return@mapNotNull null
                val name = str(o, "name") ?: return@mapNotNull null
                val play = lng(o, "playCount") ?: 0L
                ShelfItem(
                    id, name, str(o, "cover"),
                    listOfNotNull(str(o, "artistName"), if (play > 0) cn.mmusic.app.data.model.formatPlayCount(play) else null)
                        .joinToString(" · "),
                )
            }
            val more = str(r, "hasMore")?.toBooleanStrictOrNull() ?: (list.size >= limit)
            list to more
        }.getOrDefault(emptyList<ShelfItem>() to false)

    /**
     * 视频分类页数据。
     *
     * 真实分类接口 `/video/group` 在本部署不可用：网易上游
     * `/api/videotimeline/videogroup/otherclient/get` 对所有 groupId 返回 `datas:null`
     * （登录/匿名都实测过；API 项目 master 至今未改）。因此这里：
     * 1) 首次进入时**并行**探测 `/video/group` 与分类名搜索，避免串行多等一轮；
     * 2) 真实接口确认不可用后，进程内所有分类直接走搜索（关键词见 [videoKeywordTable]）；
     * 3) 搜索为空时用 `/video/timeline` 不同窗口兜底。
     */
    suspend fun videoGroup(
        id: Long,
        offset: Int = 0,
        keyword: String = "",
        fallbackIndex: Int = 0,
    ): Pair<List<VideoItem>, Boolean> {
        if (offset == 0) {
            videoGroupCache[id]?.let { return it }
            readVideoDiskCache(id)?.let {
                videoGroupCache[id] = it
                return it
            }
        }
        val searchKeyword = videoSearchKeyword(keyword)

        // 状态未知的首屏：并行探测，总耗时≈较慢的那一个，而不是两者相加
        if (offset == 0 && videoGroupRealState == null) {
            return apiRunCatching {
                coroutineScope {
                    val groupDeferred = async {
                        runCatching { fetchVideoGroupPage(id, 0) }.getOrNull()
                    }
                    val searchDeferred = async {
                        runCatching { fetchVideoSearchPage(searchKeyword, 0) }.getOrNull()
                    }
                    val groupList = groupDeferred.await()
                    if (!groupList.isNullOrEmpty()) {
                        videoGroupRealState = true
                        val result = groupList to true
                        videoGroupCache[id] = result
                        return@coroutineScope result
                    }
                    videoGroupRealState = false
                    val searchList = searchDeferred.await().orEmpty()
                    val list = searchList.ifEmpty { fetchVideoTimelinePage(fallbackIndex * 20) }
                    val result = list to (list.size >= 20)
                    if (list.isNotEmpty()) {
                        videoGroupCache[id] = result
                        writeVideoDiskCache(id, list)
                    }
                    result
                }
            }.getOrDefault(emptyList<VideoItem>() to false)
        }

        return apiRunCatching {
            if (videoGroupRealState != false) {
                val list = runCatching { fetchVideoGroupPage(id, offset) }.getOrNull().orEmpty()
                if (list.isNotEmpty()) {
                    val result = list to true
                    if (offset == 0) videoGroupCache[id] = result
                    return@apiRunCatching result
                }
                videoGroupRealState = false
            }
            val list = runCatching { fetchVideoSearchPage(searchKeyword, offset) }.getOrNull()
                ?: emptyList()
            val result = list to (list.size >= 20)
            if (offset == 0 && list.isNotEmpty()) {
                videoGroupCache[id] = result
                writeVideoDiskCache(id, list)
            }
            result
        }.getOrDefault(emptyList<VideoItem>() to false)
    }

    /** 读首屏磁盘缓存（10 分钟内有效）；文件很小，直接在 IO 线程读写 */
    private suspend fun readVideoDiskCache(id: Long): Pair<List<VideoItem>, Boolean>? =
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            val file = videoDiskCacheFile ?: return@withContext null
            if (!file.exists()) return@withContext null
            runCatching {
                val rootObj = json.parseToJsonElement(file.readText()).jsonObject
                val entry = rootObj[id.toString()]?.jsonObject ?: return@runCatching null
                val ts = entry["ts"]?.jsonPrimitive?.longOrNull ?: return@runCatching null
                if (System.currentTimeMillis() - ts > videoDiskCacheTtlMs) return@runCatching null
                val arr = entry["items"]?.jsonArray ?: return@runCatching null
                val items = arr.mapNotNull { el ->
                    val a = el.jsonArray
                    VideoItem(
                        vid = a[0].jsonPrimitive.contentOrNull ?: return@mapNotNull null,
                        title = a[1].jsonPrimitive.contentOrNull ?: return@mapNotNull null,
                        cover = a[2].jsonPrimitive.contentOrNull,
                        creator = a[3].jsonPrimitive.contentOrNull,
                        duration = a[4].jsonPrimitive.longOrNull ?: 0L,
                        playCount = a[5].jsonPrimitive.longOrNull ?: 0L,
                    )
                }
                items.takeIf { it.isNotEmpty() }?.let { it to (it.size >= 20) }
            }.getOrNull()
        }

    /** 写首屏磁盘缓存（只保留最近 9 个分类） */
    private suspend fun writeVideoDiskCache(id: Long, items: List<VideoItem>) {
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            val file = videoDiskCacheFile ?: return@withContext
            runCatching {
                val rootObj = if (file.exists()) {
                    runCatching { json.parseToJsonElement(file.readText()).jsonObject }
                        .getOrElse { kotlinx.serialization.json.JsonObject(emptyMap()) }
                } else {
                    kotlinx.serialization.json.JsonObject(emptyMap())
                }
                val keep = rootObj.entries
                    .filter { it.key != id.toString() }
                    .sortedByDescending { e ->
                        e.value.jsonObject["ts"]?.jsonPrimitive?.longOrNull ?: 0L
                    }
                    .take(8)
                    .associate { it.key to it.value }
                val itemsJson = kotlinx.serialization.json.JsonArray(items.map { v ->
                    kotlinx.serialization.json.JsonArray(
                        listOf(
                            kotlinx.serialization.json.JsonPrimitive(v.vid),
                            kotlinx.serialization.json.JsonPrimitive(v.title),
                            kotlinx.serialization.json.JsonPrimitive(v.cover),
                            kotlinx.serialization.json.JsonPrimitive(v.creator),
                            kotlinx.serialization.json.JsonPrimitive(v.duration),
                            kotlinx.serialization.json.JsonPrimitive(v.playCount),
                        ),
                    )
                })
                val entry = kotlinx.serialization.json.buildJsonObject {
                    put("ts", kotlinx.serialization.json.JsonPrimitive(System.currentTimeMillis()))
                    put("items", itemsJson)
                }
                val newObj = kotlinx.serialization.json.JsonObject(keep + (id.toString() to entry))
                file.parentFile?.mkdirs()
                file.writeText(newObj.toString())
            }
        }
    }

    /**
     * 首页预取（R-201）：提前把第一个视频分类的首屏拉下来并写磁盘，
     * 用户点进去时直接命中缓存。进程内只做一次，失败静默。
     */
    suspend fun prefetchFirstVideoCategory(categories: List<ShelfItem>) {
        if (prefetchStarted) return
        val first = categories.firstOrNull() ?: return
        prefetchStarted = true
        runCatching { videoGroup(first.id, offset = 0, keyword = first.title, fallbackIndex = 0) }
    }

    /** 下拉刷新时清掉该分类的首屏内存/磁盘缓存，否则永远返回缓存 */
    suspend fun clearVideoGroupCache(id: Long) {
        videoGroupCache.remove(id)
        val file = videoDiskCacheFile ?: return
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            runCatching {
                if (!file.exists()) return@runCatching
                val rootObj = json.parseToJsonElement(file.readText()).jsonObject
                if (!rootObj.containsKey(id.toString())) return@runCatching
                val rest = rootObj.filterKeys { it != id.toString() }
                file.writeText(kotlinx.serialization.json.JsonObject(rest).toString())
            }
        }
    }

    /** `/video/group?id=&offset=`：真实分类（上游可用时） */
    private suspend fun fetchVideoGroupPage(id: Long, offset: Int): List<VideoItem> {
        val body = client.get(
            "/video/group",
            mapOf("id" to id.toString(), "offset" to offset.toString()),
        )
        val r = root(body) ?: return emptyList()
        return toVideoItems(arr(r, "datas", "data", "videos"))
    }

    /** `/cloudsearch?type=1014`：分类名/关键词搜索兜底（支持 offset 翻页） */
    private suspend fun fetchVideoSearchPage(keyword: String, offset: Int): List<VideoItem> {
        if (keyword.isBlank()) return emptyList()
        val body = client.get(
            "/cloudsearch",
            mapOf(
                "keywords" to keyword,
                "type" to "1014",
                "limit" to "20",
                "offset" to offset.toString(),
            ),
        )
        val r = root(body) ?: return emptyList()
        val videos = runCatching { r["result"]?.jsonObject?.get("videos")?.jsonArray }
            .getOrNull() ?: return emptyList()
        return toVideoItems(videos)
    }

    /** `/video/timeline`：搜索也为空时的最后兜底 */
    private suspend fun fetchVideoTimelinePage(offset: Int): List<VideoItem> {
        for (path in listOf("/video/timeline/all", "/video/timeline/recommend")) {
            val body = runCatching {
                client.get(path, mapOf("offset" to offset.toString()))
            }.getOrNull() ?: continue
            val r = root(body) ?: continue
            val list = toVideoItems(arr(r, "datas", "data", "videos"))
            if (list.isNotEmpty()) return list
        }
        return emptyList()
    }

    /** 把 /video/group、搜索、timeline 三种结构的条目统一成 VideoItem */
    private fun toVideoItems(rawList: List<kotlinx.serialization.json.JsonElement>): List<VideoItem> =
        rawList.mapNotNull { e ->
            val rawItem = runCatching { e.jsonObject }.getOrNull() ?: return@mapNotNull null
            val o = runCatching { rawItem["data"]?.jsonObject }.getOrNull() ?: rawItem
            val vid = str(o, "vid") ?: str(o, "videoId") ?: return@mapNotNull null
            val title = str(o, "title") ?: str(o, "name") ?: return@mapNotNull null
            val creator = runCatching {
                val c = o["creator"] ?: return@runCatching str(o, "nickname")
                if (c is kotlinx.serialization.json.JsonArray) {
                    val first = c.firstOrNull()?.jsonObject ?: return@runCatching null
                    str(first, "nickname") ?: str(first, "userName")
                } else {
                    val obj = c.jsonObject
                    str(obj, "nickname") ?: str(obj, "userName")
                }
            }.getOrNull() ?: str(o, "nickname")
            VideoItem(
                vid, title,
                str(o, "coverUrl") ?: str(o, "cover"),
                creator,
                lng(o, "durationms") ?: 0L,
                lng(o, "playTime") ?: 0L,
            )
        }

    /** 视频播放直链（/video/url） */
    suspend fun videoUrl(vid: String): String? = apiRunCatching {
        val r = root(client.get("/video/url", mapOf("id" to vid))) ?: return@apiRunCatching null
        val arr = r["urls"]?.jsonArray ?: return@apiRunCatching null
        arr.firstOrNull()?.let { e ->
            runCatching { e.jsonObject["url"]?.jsonPrimitive?.contentOrNull }.getOrNull()
                ?: runCatching { e.jsonPrimitive.contentOrNull }.getOrNull()
        }?.toHttps()
    }.getOrNull()

    /** 数字专辑详情（文档对应 /album/detail，与 /digitalAlbum/detail 字段一致） */
    suspend fun digitalAlbum(id: Long): DigitalAlbumInfo? = apiRunCatching {
        val raw = try {
            client.get("/digitalAlbum/detail", mapOf("id" to id.toString()))
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Throwable) {
            client.get("/album/detail", mapOf("id" to id.toString()))
        }
        val r = root(raw) ?: return@apiRunCatching null
        val a = r["album"]?.jsonObject
        val p = r["product"]?.jsonObject
        DigitalAlbumInfo(
            id = id,
            name = a?.let { str(it, "albumName") }.orEmpty(),
            cover = a?.let { str(it, "coverUrl") },
            artist = a?.let { str(it, "artistName") }.orEmpty(),
            price = p?.let { lng(it, "price") } ?: 0L,
            saleNum = p?.let { lng(it, "saleNum") } ?: 0L,
            desc = p?.let { str(it, "descr") }.orEmpty(),
            pubTime = p?.let { lng(it, "pubTime") } ?: 0L,
        )
    }.getOrNull()
}

data class VideoItem(
    val vid: String,
    val title: String,
    val cover: String?,
    val creator: String?,
    val duration: Long,
    val playCount: Long,
)

data class DigitalAlbumInfo(
    val id: Long,
    val name: String,
    val cover: String?,
    val artist: String,
    val price: Long,
    val saleNum: Long,
    val desc: String,
    val pubTime: Long,
)
