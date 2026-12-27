package cn.mmusic.app.data.movie

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLDecoder
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

data class MovieItem(
    val id: Long,
    val name: String,
    val pic: String,
    val year: String = "",
    val area: String = "",
    val remarks: String = "",
    val actor: String = "",
    val clazz: String = "",
    val blurb: String = "",
    val serial: Int = 0,
    val typeId: Int = 0,
    val typeName: String = "",
)

data class MovieCategory(val id: Int, val name: String)

data class MovieEpisode(val name: String, val url: String)

data class MovieSource(val name: String, val episodes: List<MovieEpisode>)

data class MovieDetail(
    val id: Long,
    val name: String,
    val pic: String,
    val year: String = "",
    val area: String = "",
    val remarks: String = "",
    val actor: String = "",
    val director: String = "",
    val clazz: String = "",
    val blurb: String = "",
    val typeId: Int = 0,
    val sources: List<MovieSource> = emptyList(),
)

data class MovieActorDetail(
    val id: Int,
    val name: String,
    val pic: String,
    val en: String,
    val alias: String,
    val sex: String,
    val birthday: String,
    val height: String,
    val weight: String,
    val blood: String,
    val area: String,
    val birthArea: String,
    val school: String,
    val imdb: String,
    val blurb: String,
)

data class MovieActorType(
    val id: Int,
    val name: String,
    val count: Int,
)

data class MovieActorItem(
    val id: Int,
    val name: String,
    val pic: String,
    val area: String,
)

data class MovieActorPage(
    val items: List<MovieActorItem>,
    val total: Int,
    val page: Int,
    val pageCount: Int,
)

data class MovieFilterOptions(
    val classes: List<String> = emptyList(),
    val areas: List<String> = emptyList(),
    val years: List<String> = emptyList(),
    val langs: List<String> = emptyList(),
)

data class MovieFilterPage(
    val items: List<MovieItem>,
    val total: Int,
    val page: Int,
    val pageCount: Int,
    val options: MovieFilterOptions,
)

/** 只读 Maccms 站点数据：列表走 ajax/data，详情/播放页解析现有页面。 */
class MovieRepository {
    companion object {
        val BASE: String get() = cn.mmusic.app.data.config.AppConfig.movieBaseUrl
        val CATEGORIES = listOf(
            MovieCategory(1, "电影"),
            MovieCategory(2, "连续剧"),
            MovieCategory(3, "综艺"),
            MovieCategory(4, "动漫"),
        )

        /** 手机端 list1 的首页分类：mxonest s2.logtype = 1,2,3,4,7,8,13,25（2026-12-26）。 */
        val HOME_CATEGORIES = listOf(
            MovieCategory(1, "电影"),
            MovieCategory(2, "连续剧"),
            MovieCategory(3, "综艺"),
            MovieCategory(4, "动漫"),
            MovieCategory(7, "喜剧片"),
            MovieCategory(8, "爱情片"),
            MovieCategory(13, "国产剧"),
            MovieCategory(25, "大陆综艺"),
        )
    }

    private val client = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .build()

    suspend fun list(typeId: Int = 0, page: Int = 1, limit: Int = 20): List<MovieItem> =
        withContext(Dispatchers.IO) {
            // 说明：Provide.php 的 ac=list&t= 在站点当前配置下会 500；
            // 列表继续用站点现成的 ajax/data（带封面），详情/播放用 provide/vod JSON。
            val url = buildString {
                append(BASE).append("/index.php/ajax/data?mid=1&limit=").append(limit)
                append("&page=").append(page)
                if (typeId > 0) append("&tid=").append(typeId)
            }
            val body = get(url) ?: return@withContext emptyList()
            runCatching {
                val arr = JSONObject(body).optJSONArray("list") ?: return@withContext emptyList()
                (0 until arr.length()).mapNotNull { i ->
                    runCatching { parseItem(arr.getJSONObject(i)) }.getOrNull()
                }
            }.getOrDefault(emptyList())
        }

    data class SearchResult(
        val items: List<MovieItem>,
        val total: Int,
        val page: Int,
        val pageCount: Int,
    )

    /** 影视搜索：服务器 user/vod_search，支持分页。 */
    suspend fun search(keyword: String, page: Int = 1, limit: Int = 30): SearchResult? =
        withContext(Dispatchers.IO) {
            val key = URLEncoder.encode(keyword.trim(), "UTF-8").replace("+", "%20")
            if (key.isEmpty()) return@withContext SearchResult(emptyList(), 0, 1, 0)
            val url = "$BASE/index.php/user/vod_search?wd=$key&page=$page&limit=$limit"
            val body = get(url) ?: return@withContext null
            runCatching {
                val o = JSONObject(body)
                if (o.optInt("code") != 1) return@runCatching null
                val arr = o.optJSONArray("list") ?: return@runCatching SearchResult(emptyList(), 0, page, 0)
                val items = (0 until arr.length()).mapNotNull { i ->
                    runCatching { parseItem(arr.getJSONObject(i)) }.getOrNull()
                }
                SearchResult(
                    items = items,
                    total = o.optInt("total", items.size),
                    page = o.optInt("page", page),
                    pageCount = o.optInt("pagecount", 0),
                )
            }.getOrNull()
        }

    /** 演员分类：从 mac_actor 实际统计。 */
    suspend fun actorTypes(): List<MovieActorType>? = withContext(Dispatchers.IO) {
        val body = get("$BASE/index.php/user/actor_types") ?: return@withContext null
        runCatching {
            val o = JSONObject(body)
            if (o.optInt("code") != 1) return@runCatching null
            val arr = o.optJSONArray("list") ?: return@runCatching emptyList()
            (0 until arr.length()).mapNotNull { i ->
                val a = arr.optJSONObject(i) ?: return@mapNotNull null
                MovieActorType(
                    id = a.optInt("type_id"),
                    name = a.optString("type_name").ifBlank { "未分类" },
                    count = a.optInt("cnt"),
                )
            }
        }.getOrNull()
    }

    /** 全部演员列表。 */
    suspend fun actors(page: Int = 1, typeId: Int = 0): MovieActorPage? = withContext(Dispatchers.IO) {
        // Maccms actor API 用 pg 分页，不是 page；limit 固定用站点 pagesize。
        val type = if (typeId > 0) "&t=$typeId" else ""
        val body = get("$BASE/api.php/provide/actor/?ac=list&pg=$page$type")
            ?: return@withContext null
        runCatching {
            val o = JSONObject(body)
            if (o.optInt("code") != 1) return@runCatching null
            val arr = o.optJSONArray("list") ?: return@runCatching MovieActorPage(emptyList(), 0, page, 0)
            val items = (0 until arr.length()).mapNotNull { i ->
                runCatching {
                    val a = arr.getJSONObject(i)
                    val name = a.optString("actor_name")
                    val area = a.optString("actor_area")
                    val typeId = a.optInt("type_id")
                    val stale = typeId == 42 || area.isBlank()
                    val key = URLEncoder.encode(name, "UTF-8").replace("+", "%20")
                    MovieActorItem(
                        id = a.optInt("actor_id"),
                        name = name,
                        pic = if (stale) "$BASE/index.php/user/actor_image?name=$key&refresh=1"
                        else img(a.optString("actor_pic")),
                        area = area,
                    )
                }.getOrNull()
            }
            MovieActorPage(items, o.optInt("total"), o.optInt("page", page), o.optInt("pagecount"))
        }.getOrNull()
    }

    /** 演员资料：按名字找 actor_id，再取 detail。 */
    suspend fun actorDetail(name: String): MovieActorDetail? = withContext(Dispatchers.IO) {
        val key = URLEncoder.encode(name.trim(), "UTF-8").replace("+", "%20")
        val listBody = get("$BASE/api.php/provide/actor/?ac=list&wd=$key") ?: return@withContext null
        val actorId = runCatching {
            val arr = JSONObject(listBody).optJSONArray("list") ?: return@runCatching 0
            val rows = (0 until arr.length()).mapNotNull { i -> runCatching { arr.getJSONObject(i) }.getOrNull() }
            (rows.firstOrNull { it.optString("actor_name").trim() == name.trim() } ?: rows.firstOrNull())
                ?.optInt("actor_id") ?: 0
        }.getOrDefault(0)
        if (actorId <= 0) return@withContext null
        val body = get("$BASE/api.php/provide/actor/?ac=detail&ids=$actorId") ?: return@withContext null
        runCatching {
            val arr = JSONObject(body).optJSONArray("list") ?: return@runCatching null
            val o = arr.optJSONObject(0) ?: return@runCatching null
            MovieActorDetail(
                id = o.optInt("actor_id"),
                name = o.optString("actor_name"),
                pic = img(o.optString("actor_pic")),
                en = o.optString("actor_en"),
                alias = o.optString("actor_alias"),
                sex = o.optString("actor_sex"),
                birthday = o.optString("actor_birthday"),
                height = o.optString("actor_height"),
                weight = o.optString("actor_weight"),
                blood = o.optString("actor_blood"),
                area = o.optString("actor_area"),
                birthArea = o.optString("actor_birtharea"),
                school = o.optString("actor_school"),
                imdb = o.optString("actor_imdbno").takeIf { it != "0" }.orEmpty(),
                blurb = clean(o.optString("actor_blurb").ifBlank { o.optString("actor_content") }),
            )
        }.getOrNull()
    }

    /** 站点搜索页的「大家都在搜」关键词。 */
    suspend fun hotKeywords(): List<String> = withContext(Dispatchers.IO) {
        val html = get("$BASE/index.php/vod/search.html") ?: return@withContext emptyList()
        runCatching {
            val block = Regex("""class="search-tag".*?</div>""", RegexOption.DOT_MATCHES_ALL)
                .find(html)?.value ?: return@runCatching emptyList()
            Regex("""<a[^>]*>(.*?)</a>""", RegexOption.DOT_MATCHES_ALL)
                .findAll(block)
                .map { it.groupValues[1].replace(Regex("<[^>]+>"), "").trim() }
                .filter { it.isNotBlank() }
                .distinct().take(8).toList()
        }.getOrDefault(emptyList())
    }

    /** 分类筛选：服务器 user/vod_filter，返回 total/filters/list。 */
    suspend fun filter(
        tid: Int = 0,
        className: String = "",
        area: String = "",
        year: String = "",
        lang: String = "",
        letter: String = "",
        level: String = "",
        by: String = "time",
        order: String = "desc",
        page: Int = 1,
        limit: Int = 30,
    ): MovieFilterPage? = withContext(Dispatchers.IO) {
        val url = movieFilterUrl(
            BASE, tid, className, area, year, lang, letter, level, by, order, page, limit,
        )
        val body = get(url) ?: return@withContext null
        runCatching {
            val o = JSONObject(body)
            if (o.optInt("code") != 1) return@runCatching null
            val arr = o.optJSONArray("list") ?: JSONArray()
            val list = (0 until arr.length()).mapNotNull { i ->
                runCatching { parseItem(arr.getJSONObject(i)) }.getOrNull()
            }
            val f = o.optJSONObject("filters")
            fun vals(key: String): List<String> {
                val a = f?.optJSONArray(key) ?: return emptyList()
                return (0 until a.length()).map { a.optString(it) }.filter { it.isNotBlank() }
            }
            MovieFilterPage(
                items = list,
                total = o.optInt("total"),
                page = o.optInt("page", page),
                pageCount = o.optInt("pagecount"),
                options = MovieFilterOptions(
                    classes = vals("class"),
                    areas = vals("area"),
                    years = vals("year"),
                    langs = vals("lang"),
                ),
            )
        }.getOrNull()
    }

    /** 演员头像：演员库有记录时取 actor_pic；没有返回 null。 */
    suspend fun actorPic(name: String): String? = withContext(Dispatchers.IO) {
        val key = URLEncoder.encode(name.trim(), "UTF-8").replace("+", "%20")
        val body = get("$BASE/api.php/provide/actor/?ac=list&wd=$key")
        val list = body?.let { runCatching { JSONObject(it).optJSONArray("list") }.getOrNull() }
        val exact = list?.let { arr ->
            (0 until arr.length()).mapNotNull { i -> runCatching { arr.getJSONObject(i) }.getOrNull() }
                .firstOrNull { it.optString("actor_name").trim() == name.trim() }
                ?: (0 until arr.length()).mapNotNull { i -> runCatching { arr.getJSONObject(i) }.getOrNull() }.firstOrNull()
        }
        val raw = exact?.optString("actor_pic").orEmpty()
        val typeId = exact?.optInt("type_id") ?: 0
        val area = exact?.optString("actor_area").orEmpty()
        // 旧自动入库行的 type/area 不完整时，走服务器 refresh 自动重查
        if (exact != null && (typeId == 42 || area.isBlank())) {
            return@withContext "$BASE/index.php/user/actor_image?name=$key&refresh=1"
        }
        val maccms = when {
            raw.isNotBlank() -> img(raw)
            exact != null -> maccmsActorDetailPic(exact.optInt("actor_id"))
            else -> null
        }
        // Maccms 没有图时走自建服务器：服务器查 Wikidata/Commons、落盘并补 mac_actor。
        maccms ?: "$BASE/index.php/user/actor_image?name=$key"
    }

    /** actor 详情页兜底：部分演员列表不返回 pic，但详情页有 upload/actor 图。 */
    private fun maccmsActorDetailPic(actorId: Int): String? {
        if (actorId <= 0) return null
        val html = get("$BASE/index.php/actor/detail/id/$actorId.html") ?: return null
        val path = Regex("""(?:src|data-original)="([^"]*upload/actor[^"]*)"""")
            .find(html)?.groupValues?.getOrNull(1) ?: return null
        return img(path)
    }

    /** 演员作品：站点 actor 搜索页能按 vod_actor 字段筛选，再用 API 批量补详情。 */
    suspend fun actorWorks(name: String): List<MovieItem> = withContext(Dispatchers.IO) {
        val key = URLEncoder.encode(name.trim(), "UTF-8").replace("+", "%20")
        val html = get("$BASE/index.php/vod/search/actor/$key.html") ?: return@withContext emptyList()
        val ids = Regex("""/index\.php/vod/detail/id/(\d+)\.html""")
            .findAll(html).map { it.groupValues[1].toLong() }.distinct().take(12).toList()
        if (ids.isEmpty()) return@withContext emptyList()
        val body = get("$BASE/api.php/provide/vod/?ac=detail&ids=" + ids.joinToString(","))
            ?: return@withContext emptyList()
        runCatching {
            val arr = JSONObject(body).optJSONArray("list") ?: return@withContext emptyList()
            val byId = (0 until arr.length()).mapNotNull { i ->
                runCatching { val o = arr.getJSONObject(i); o.optLong("vod_id") to parseItem(o) }.getOrNull()
            }.toMap()
            ids.mapNotNull { byId[it] }
        }.getOrDefault(emptyList())
    }

    internal fun parseItem(o: JSONObject): MovieItem = MovieItem(
        id = o.optLong("vod_id"),
        name = clean(o.optString("vod_name")),
        pic = img(o.optString("vod_pic")),
        year = o.optString("vod_year"),
        area = o.optString("vod_area"),
        remarks = o.optString("vod_remarks"),
        actor = clean(o.optString("vod_actor")).replace(",", " / "),
        clazz = o.optString("vod_class"),
        blurb = clean(o.optString("vod_content").ifBlank { o.optString("vod_blurb") }),
        serial = o.optInt("vod_serial"),
        typeId = o.optInt("type_id"),
        typeName = o.optJSONObject("type")?.optString("type_name").orEmpty()
            .ifBlank { o.optString("type_name") }.trim(),
    )

    suspend fun detail(id: Long): MovieDetail? = withContext(Dispatchers.IO) {
        val body = get("$BASE/api.php/provide/vod/?ac=detail&ids=$id") ?: return@withContext null
        runCatching {
            val arr = JSONObject(body).optJSONArray("list") ?: return@withContext null
            if (arr.length() == 0) return@withContext null
            val o = arr.getJSONObject(0)
            MovieDetail(
                id = id,
                name = clean(o.optString("vod_name")).ifBlank { "影片 $id" },
                pic = img(o.optString("vod_pic")),
                year = o.optString("vod_year"),
                area = o.optString("vod_area"),
                remarks = o.optString("vod_remarks"),
                actor = clean(o.optString("vod_actor")).replace(",", " / "),
                director = clean(o.optString("vod_director")).replace(",", " / "),
                clazz = o.optString("vod_class"),
                blurb = clean(o.optString("vod_content").ifBlank { o.optString("vod_blurb") }),
                typeId = o.optInt("vod_type_id"),
                sources = parseSources(o),
            )
        }.getOrNull()
    }

    internal fun parseSources(o: JSONObject): List<MovieSource> {
        val names = o.optString("vod_play_from").split("$$$")
        val groups = o.optString("vod_play_url").split("$$$")
        return names.indices.mapNotNull { i ->
            val eps = groups.getOrNull(i).orEmpty().split("#").mapNotNull { raw ->
                val idx = raw.indexOf('$')
                if (idx <= 0 || idx >= raw.length - 1) null
                else MovieEpisode(raw.substring(0, idx).trim(), raw.substring(idx + 1).trim())
            }.filter { it.url.startsWith("http") }
            if (eps.isEmpty()) null
            else MovieSource(friendlySource(names.getOrNull(i).orEmpty(), i), eps)
        }
    }

    private fun friendlySource(raw: String, index: Int): String {
        val r = raw.trim()
        if (r.isBlank()) return "资源${index + 1}"
        if (r.contains("m3u8", true) || r.contains("ff", true) || r.contains("ffzy", true)) {
            return if (index == 0) "影视资源" else "影视资源 ${index + 1}"
        }
        return r
    }

    private fun clean(s: String): String = s
        .replace("&amp;", "&")
        .replace("&nbsp;", " ")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&quot;", "\"")
        .replace(Regex("<[^>]+>"), "")
        .replace(Regex("\\s+"), " ")
        .trim()

    private fun img(raw: String): String {
        if (raw.isBlank()) return ""
        var url = raw
        if (url.startsWith("/img.php?url=")) {
            url = runCatching { URLDecoder.decode(url.substringAfter("url="), "UTF-8") }.getOrDefault(url)
        }
        if (url.startsWith("//")) return "https:$url"
        if (url.startsWith("/")) return BASE + url
        // Maccms API 的图片常是相对路径 upload/actor/...（没有前导 /），必须补 BASE。
        if (!url.startsWith("http://") && !url.startsWith("https://")) return "$BASE/$url"
        if (url.contains("doubanio.com") || url.contains("douban.com")) return url // 豆瓣要 Referer，直连
        if (url.startsWith("http")) {
            return "$BASE/img.php?url=" + URLEncoder.encode(url, "UTF-8")
        }
        return url
    }

    private fun get(url: String): String? = runCatching {
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", "Mozilla/5.0 (Linux; Android 13) mMusic")
            .header("Accept", "*/*")
            .build()
        client.newCall(req).execute().use { if (!it.isSuccessful) null else it.body?.string() }
    }.getOrNull()
}

/** 影视首页取数定义：严格按 mxone 手机端模板（list1/banner/hot/yugao/new）与 mxonest 配置。 */
object MovieHomeSpec {
    const val SLIDE_LEVEL = "9"            // 推荐9-幻灯片
    const val SLIDE_LIMIT = 8              // slidenum
    const val HOT_LEVELS = "1,5,9"         // hotlevel
    const val HOT_FETCH_LIMIT = 16         // hot.html num=16
    const val HOT_SHOW_LIMIT = 12          // 手机 CSS .module-lines-list .module-item:nth-child(n+13) 隐藏后 = 12 宫格
    const val HOT_LINKS_LEVEL = "5"        // 副标题 6 文字链 level=5
    const val HOT_LINKS_LIMIT = 6
    const val YUGAO_TID = 1                // yugaoall=1（电影）
    const val YUGAO_SHOW_LIMIT = 16
    const val CATEGORY_FETCH_LIMIT = 20    // ajax/data 只认 10/20/30；取 20 再 take 16
    const val CATEGORY_SHOW_LIMIT = 16
    const val MONTHLY_SORT = "hits_month"  // listphbby
    const val MONTHLY_LIMIT = 10
    const val NEWEST_FETCH_LIMIT = 20
    const val NEWEST_SHOW_LIMIT = 16
    val HOME_CATEGORY_IDS = listOf(1, 2, 3, 4, 7, 8, 13, 25) // mxonest s2.logtype
}

/** 供 MovieRepository.filter 与单测共用的 URL 构造：level 为服务端新增的 vod_level 过滤。 */
internal fun movieFilterUrl(
    base: String,
    tid: Int,
    className: String,
    area: String,
    year: String,
    lang: String,
    letter: String,
    level: String,
    by: String,
    order: String,
    page: Int,
    limit: Int,
): String {
    fun enc(v: String) = URLEncoder.encode(v, "UTF-8").replace("+", "%20")
    return buildString {
        append(base).append("/index.php/user/vod_filter?tid=").append(tid)
        append("&page=").append(page).append("&limit=").append(limit)
        if (className.isNotBlank()) append("&class=").append(enc(className))
        if (area.isNotBlank()) append("&area=").append(enc(area))
        if (year.isNotBlank()) append("&year=").append(enc(year))
        if (lang.isNotBlank()) append("&lang=").append(enc(lang))
        if (letter.isNotBlank()) append("&letter=").append(enc(letter))
        if (level.isNotBlank()) append("&level=").append(enc(level))
        append("&by=").append(enc(by)).append("&order=").append(enc(order))
    }
}
