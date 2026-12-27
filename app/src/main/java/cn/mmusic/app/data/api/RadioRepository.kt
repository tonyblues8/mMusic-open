package cn.mmusic.app.data.api

import cn.mmusic.app.data.model.Track
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.contentOrNull

@Serializable
data class RadioItem(
    val id: Long = 0,
    val name: String = "",
    val picUrl: String? = null,
    val desc: String? = null,
    val programCount: Int = 0,
    val subCount: Long = 0,
    val rcmdtext: String? = null,
    val lastProgramName: String? = null,
    val lastProgramCreateTime: Long = 0,
    val score: Double = 0.0,
)

@Serializable
data class DjBanner(
    val pic: String? = null,
    val targetId: Long = 0,
    val targetType: Int = 0,
    val url: String? = null,
    val typeTitle: String? = null,
)

@Serializable
data class DjCategory(val id: Int = 0, val name: String = "")

@Serializable
data class DjCategoryGroup(
    val categoryId: Int = 0,
    val categoryName: String = "",
    val radios: List<RadioItem> = emptyList(),
)

@Serializable
data class DjProgramItem(
    val id: Long = 0,
    val name: String = "",
    val mainSong: Track? = null,
    val radio: RadioItem? = null,
    val listenerCount: Long = 0,
    val createTime: Long = 0,
)

@Serializable
data class DjDetail(
    val id: Long = 0,
    val name: String = "",
    val picUrl: String? = null,
    val desc: String? = null,
    val programCount: Int = 0,
    val subCount: Long = 0,
)

/** 榜单条目：节目榜/24 小时节目榜都是 {program, rank, score} */
@Serializable
data class DjProgramTopEntry(
    val program: DjProgramItem = DjProgramItem(),
    val rank: Int = 0,
    val score: Long = 0,
)

/** 主播榜条目 */
@Serializable
data class DjUserTopEntry(
    val id: Long = 0,
    val rank: Int = 0,
    val score: Long = 0,
    val nickName: String = "",
    val avatarUrl: String? = null,
    val mainAuthDesc: String? = null,
)

/** 订阅者 */
@Serializable
data class DjSubscriber(
    val userId: Long = 0,
    val nickname: String = "",
    val avatarUrl: String? = null,
    val signature: String? = null,
)

@Serializable
private data class DjResponse(val code: Int = 0, val djRadios: List<RadioItem> = emptyList(), val hasMore: Boolean = false)

@Serializable
private data class DjBannerResponse(val code: Int = 0, val data: List<DjBanner> = emptyList())

@Serializable
private data class DjPersonalizeResponse(val code: Int = 0, val data: List<RadioItem> = emptyList())

@Serializable
private data class DjCatelistResponse(val code: Int = 0, val categories: List<DjCategory> = emptyList())

@Serializable
private data class DjCategoryRecommendResponse(val code: Int = 0, val data: List<DjCategoryGroup> = emptyList())

@Serializable
private data class DjProgramToplistResponse(val code: Int = 0, val toplist: List<DjProgramTopEntry> = emptyList())

@Serializable
private data class TopListWrapper<T>(val total: Int = 0, val list: List<T> = emptyList())

@Serializable
private data class DjTopUserResponse(val code: Int = 0, val data: TopListWrapper<DjUserTopEntry>? = null)

@Serializable
private data class DjProgramHoursResponse(val code: Int = 0, val data: TopListWrapper<DjProgramTopEntry>? = null)

@Serializable
private data class DjRadioTopResponse(val code: Int = 0, val toplist: List<RadioItem> = emptyList())

@Serializable
private data class DjSubscriberResponse(val code: Int = 0, val subscribers: List<DjSubscriber> = emptyList())

@Serializable
private data class DjSubListResponse(val code: Int = 0, val data: DjSubListData? = null)

@Serializable
private data class DjSubListData(val djRadios: List<RadioItem> = emptyList())

@Serializable
private data class DjTodayResponse(val code: Int = 0, val data: List<RadioItem> = emptyList())

@Serializable
private data class DjPayGiftData(val total: Int = 0, val list: List<RadioItem> = emptyList())

@Serializable
private data class DjPayGiftResponse(val code: Int = 0, val data: DjPayGiftData? = null)

@Serializable
private data class DjDetailResponse(val code: Int = 0, val data: DjDetail? = null)

@Serializable
private data class DjProgramDetailResponse(val code: Int = 0, val program: DjProgramItem? = null)

@Serializable
private data class DjRecommendProgramsResponse(val code: Int = 0, val programs: List<DjProgramItem> = emptyList())

@Serializable
private data class DjProgramListResponse(
    val code: Int = 0,
    val programs: List<DjProgramItem> = emptyList(),
    val more: Boolean = false,
)

data class PodcastCategoryNode(
    val id: Long,
    val name: String,
    val cover: String? = null,
    val subs: List<Pair<Long, String>> = emptyList(),
)

class RadioRepository(private val client: NeteaseClient) {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true; coerceInputValues = true }

    /** 电台 banner */
    suspend fun banners(): List<DjBanner> = apiRunCatching {
        json.decodeFromString<DjBannerResponse>(client.get("/dj/banner")).data
    }.getOrDefault(emptyList())

    /** 个性推荐（最多 6 条） */
    suspend fun personalize(limit: Int = 6): List<RadioItem> = apiRunCatching {
        json.decodeFromString<DjPersonalizeResponse>(
            client.get("/dj/personalize/recommend", mapOf("limit" to limit.toString())),
        ).data
    }.getOrDefault(emptyList())

    /** 播客新版分类树（/dj/category/list） */
    suspend fun podcastCategoryTree(): List<PodcastCategoryNode> = apiRunCatching {
        val root = json.parseToJsonElement(client.get("/dj/category/list")).jsonObject
        val data = root["data"]?.jsonObject
        data?.get("parentCategoryVoList")?.jsonArray?.mapNotNull { e ->
            val o = e.jsonObject
            val id = o["id"]?.jsonPrimitive?.contentOrNull?.toLongOrNull() ?: return@mapNotNull null
            val name = o["name"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            val subs = o["subCategoryVO"]?.jsonArray?.mapNotNull { sub ->
                val so = sub.jsonObject
                val sid = so["id"]?.jsonPrimitive?.contentOrNull?.toLongOrNull() ?: return@mapNotNull null
                val sname = so["name"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                if (sname == "全部") sid to sname else sid to sname
            }.orEmpty()
            PodcastCategoryNode(id, name, o["coverUrl"]?.jsonPrimitive?.contentOrNull, subs)
        }.orEmpty()
    }.getOrDefault(emptyList())

    /** 电台分类（图标 + 名称） */
    suspend fun categories(): List<DjCategory> = apiRunCatching {
        json.decodeFromString<DjCatelistResponse>(client.get("/dj/catelist")).categories
    }.getOrDefault(emptyList())

    /** 推荐分类（每个分类自带一批电台，省请求） */
    suspend fun categoryRecommend(): List<DjCategoryGroup> = apiRunCatching {
        json.decodeFromString<DjCategoryRecommendResponse>(client.get("/dj/category/recommend")).data
    }.getOrDefault(emptyList())

    suspend fun recommend(): List<RadioItem> =
        apiRunCatching { json.decodeFromString<DjResponse>(client.get("/dj/recommend")).djRadios }
            .getOrDefault(emptyList())

    suspend fun hot(limit: Int = 12): List<RadioItem> = apiRunCatching {
        json.decodeFromString<DjResponse>(client.get("/dj/hot", mapOf("limit" to limit.toString()))).djRadios
    }.getOrDefault(emptyList())

    /** 分类下的热门电台（分页） */
    suspend fun categoryHot(cateId: Int, limit: Int = 30, offset: Int = 0): List<RadioItem> = apiRunCatching {
        json.decodeFromString<DjResponse>(
            client.get(
                "/dj/radio/hot",
                mapOf(
                    "cateId" to cateId.toString(),
                    "limit" to limit.toString(),
                    "offset" to offset.toString(),
                ),
            ),
        ).djRadios
    }.getOrDefault(emptyList())

    /** 电台节目榜 */
    suspend fun programToplist(limit: Int = 20): List<DjProgramTopEntry> = apiRunCatching {
        json.decodeFromString<DjProgramToplistResponse>(
            client.get("/dj/program/toplist", mapOf("limit" to limit.toString())),
        ).toplist
    }.getOrDefault(emptyList())

    /** 24 小时节目榜 */
    suspend fun programToplistHours(limit: Int = 20): List<DjProgramTopEntry> = apiRunCatching {
        json.decodeFromString<DjProgramHoursResponse>(
            client.get("/dj/program/toplist/hours", mapOf("limit" to limit.toString())),
        ).data?.list.orEmpty()
    }.getOrDefault(emptyList())

    /** 主播榜：kind = newcomer（新人）/ popular（最热） */
    suspend fun djToplist(kind: String, limit: Int = 20): List<DjUserTopEntry> = apiRunCatching {
        json.decodeFromString<DjTopUserResponse>(
            client.get("/dj/toplist/$kind", mapOf("limit" to limit.toString())),
        ).data?.list.orEmpty()
    }.getOrDefault(emptyList())

    /** 电台榜：type = new（新晋）/ hot（热门） */
    suspend fun radioToplist(type: String, limit: Int = 30, offset: Int = 0): List<RadioItem> = apiRunCatching {
        json.decodeFromString<DjRadioTopResponse>(
            client.get(
                "/dj/toplist",
                mapOf(
                    "type" to type,
                    "limit" to limit.toString(),
                    "offset" to offset.toString(),
                ),
            ),
        ).toplist
    }.getOrDefault(emptyList())

    /** 订阅者列表 */
    suspend fun subscribers(rid: Long, limit: Int = 30): List<DjSubscriber> = apiRunCatching {
        json.decodeFromString<DjSubscriberResponse>(
            client.get("/dj/subscriber", mapOf("id" to rid.toString(), "limit" to limit.toString())),
        ).subscribers
    }.getOrDefault(emptyList())

    /** 订阅 / 取消订阅电台 */
    suspend fun setSubscribed(rid: Long, on: Boolean): Boolean = apiRunCatching {
        val body = client.get(
            "/dj/sub",
            mapOf("rid" to rid.toString(), "t" to if (on) "1" else "0"),
        )
        val root = json.parseToJsonElement(body).jsonObject
        val code = root["code"]?.toString()?.trim('"')?.toIntOrNull()
            ?: root["body"]?.jsonObject?.get("code")?.toString()?.trim('"')?.toIntOrNull()
        android.util.Log.d("mMusic", "radio subscribe rid=$rid on=$on code=$code body=${body.take(160)}")
        code == 200
    }.getOrDefault(false)

    /**
     * 我订阅的电台。
     * 接口实际是转发 `/api/djradio/get/subed`，返回体里 `djRadios` 在**顶层**（不是在 data 里），
     * 之前按 data.djRadios 解析导致永远是空列表。
     */
    suspend fun subList(limit: Int = 30, offset: Int = 0): List<RadioItem> = apiRunCatching {
        json.decodeFromString<DjResponse>(
            client.get(
                "/dj/sublist",
                mapOf("limit" to limit.toString(), "offset" to offset.toString()),
            ),
        ).djRadios
    }.getOrDefault(emptyList())

    /** 节目详情（需要 program id，不是 mainSong id） */
    suspend fun programDetail(programId: Long): DjProgramItem? = apiRunCatching {
        json.decodeFromString<DjProgramDetailResponse>(
            client.get("/dj/program/detail", mapOf("id" to programId.toString())),
        ).program
    }.getOrNull()

    /** 节目评论：/comment/dj，id 传 program id */
    suspend fun programComments(programId: Long, limit: Int = 20, offset: Int = 0): cn.mmusic.app.data.model.CommentResponse =
        apiRunCatching {
            json.decodeFromString<cn.mmusic.app.data.model.CommentResponse>(
                client.get(
                    "/comment/dj",
                    mapOf("id" to programId.toString(), "limit" to limit.toString(), "offset" to offset.toString()),
                ),
            )
        }.getOrDefault(cn.mmusic.app.data.model.CommentResponse())

    /** 推荐节目 */
    suspend fun recommendPrograms(limit: Int = 20): List<DjProgramItem> = apiRunCatching {
        json.decodeFromString<DjRecommendProgramsResponse>(
            client.get("/program/recommend", mapOf("limit" to limit.toString())),
        ).programs
    }.getOrDefault(emptyList())

    /** 某个用户（主播）创建的电台 */
    suspend fun userRadios(uid: Long): List<RadioItem> = apiRunCatching {
        json.decodeFromString<DjResponse>(client.get("/user/audio", mapOf("uid" to uid.toString()))).djRadios
    }.getOrDefault(emptyList())

    /** 今日优选（登录后才有内容） */
    suspend fun todayPreferred(): List<RadioItem> = apiRunCatching {
        json.decodeFromString<DjTodayResponse>(client.get("/dj/today/perfered")).data
    }.getOrDefault(emptyList())

    /** 付费精品 */
    suspend fun payGift(limit: Int = 12): List<RadioItem> = apiRunCatching {
        json.decodeFromString<DjPayGiftResponse>(
            client.get("/dj/toplist/pay", mapOf("limit" to limit.toString())),
        ).data?.list.orEmpty()
    }.getOrDefault(emptyList())

    /** 电台详情 */
    suspend fun detail(rid: Long): DjDetail? = apiRunCatching {
        json.decodeFromString<DjDetailResponse>(client.get("/dj/detail", mapOf("rid" to rid.toString()))).data
    }.getOrNull()

    /** 电台节目（分页，mp3Url 无效，播放要用 mainTrackId 走 /song/url） */
    suspend fun programs(rid: Long, limit: Int = 30, offset: Int = 0, asc: Boolean = false): Pair<List<DjProgramItem>, Boolean> =
        apiRunCatching {
            val resp = json.decodeFromString<DjProgramListResponse>(
                client.get(
                    "/dj/program",
                    mapOf(
                        "rid" to rid.toString(),
                        "limit" to limit.toString(),
                        "offset" to offset.toString(),
                        "asc" to asc.toString(),
                    ),
                ),
            )
            resp.programs to resp.more
        }.getOrDefault(emptyList<DjProgramItem>() to false)

    /** 电台的第一个节目歌曲，用来"点开就听" */
    suspend fun firstSong(rid: Long): Track? = apiRunCatching {
        json.decodeFromString<DjProgramListResponse>(
            client.get("/dj/program", mapOf("rid" to rid.toString(), "limit" to "1")),
        ).programs.firstOrNull()?.mainSong
    }.getOrNull()
}
