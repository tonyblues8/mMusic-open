package cn.mmusic.app.data.zjia

import android.content.Context
import cn.mmusic.app.data.api.ApiConfig
import cn.mmusic.app.data.api.Http
import cn.mmusic.app.data.maccms.MaccmsAuth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Request
import java.io.IOException

class ZJiaApiException(message: String) : Exception(message)

/**
 * Z家 9443 只读 API（R-552）。
 *
 * 只使用用户给定的 4 个数据接口，不请求页面路由/ajaxgetmore：
 * - getAllLoaclitem：目录树
 * - getLoaclitem?p=：首页 albumlist（大图）+ roundlist（小图）
 * - searchalbum?kwd=：搜索（空格与 & 都由服务端解释；App 原样编码传参）
 * - getalbumlist?p=&a=：目录内媒体
 */
object ZJiaApi {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    /** R-570：媒体 API 与评论 API 共用 mMusic cookie；服务端 VIP 门禁依赖它。 */
    @Volatile
    private var client: OkHttpClient = Http.client

    fun init(context: Context) {
        MaccmsAuth.init(context)
        client = Http.client.newBuilder()
            .cookieJar(MaccmsAuth.cookieJar())
            .build()
    }
    private val base: HttpUrl get() = ZJiaUrls.BASE.toHttpUrl()

    /** R-582：首页卡片摘要只允许 2 个并发，避免占满 OkHttp 同 host 连接导致进入目录/播放被排队。 */
    private val summarySemaphore = Semaphore(2)

    internal fun treeUrl(): HttpUrl = base.newBuilder()
        .addPathSegments("mobile/api/getAllLoaclitem")
        .build()

    /**
     * 服务端 p 实际从 0 开始：p=0 才是首页第一屏，p=1 是第二屏（2026-12-21 实测）。
     * p=1 的示例来自接口说明；这里按服务端真实分页调用，避免漏掉第一屏。
     */
    internal fun homeUrl(page: Int): HttpUrl = base.newBuilder()
        .addPathSegments("mobile/api/getLoaclitem")
        .addQueryParameter("p", page.coerceAtLeast(0).toString())
        .build()

    /** OkHttp 会编码 kwd：空格 → %20，& → %26；绝不把 & 拆成 query 参数。 */
    internal fun searchUrl(keyword: String): HttpUrl = base.newBuilder()
        .addPathSegments("mobile/api/searchalbum")
        .addQueryParameter("kwd", keyword)
        .build()

    /** getalbumlist 的 p 从 1 开始（p=0 实测 HTTP 500）。 */
    internal fun albumUrl(path: String, page: Int): HttpUrl = base.newBuilder()
        .addPathSegments("mobile/api/getalbumlist")
        .addQueryParameter("p", page.coerceAtLeast(1).toString())
        .addQueryParameter("a", path)
        .build()

    suspend fun tree(): List<ZJiaAlbum> = parseTree(get(treeUrl()))

    suspend fun home(page: Int): ZJiaHomePage = parseHome(get(homeUrl(page)), page)

    suspend fun search(keyword: String): ZJiaSearchResult = parseSearch(get(searchUrl(keyword)))

    suspend fun albumPage(path: String, page: Int): ZJiaAlbumPage =
        parseAlbumPage(get(albumUrl(path, page)), page)

    /**
     * 首页目录卡片的类型/数量标签：读取该目录全部媒体，只统计音频/视频，排除图片/字幕等其他文件。
     * 查询失败返回 null（卡片不显示误导性的 0），下次重新进入/重试会再取。
     */
    suspend fun directorySummary(path: String): ZJiaDirectorySummary? = summarySemaphore.withPermit {
        try {
            albumAll(path).directorySummary()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }

    internal fun parseTree(body: String): List<ZJiaAlbum> {
        val root = parse(body)
        val status = root.int("status")
        if (status != 1) throw ZJiaApiException(root.messageOr("目录树加载失败"))
        return root.array("localdirlist").mapNotNull { it.obj()?.album() }
    }

    internal fun parseHome(body: String, page: Int): ZJiaHomePage {
        val root = parse(body)
        val status = root.int("status")
        val albums = root.array("albumlist").mapNotNull { it.obj()?.album() }
        // R-611：用户 2026-12-25 改 getLoaclitem（全部目录只走 albumlist）。翻到末尾时新接口返回
        // status=0,msg="失败",albumlist="" —— 这是正常的「没有下一页」，不是错误；其它 status=0
        // （如 VIP 门禁「只有VIP用户才能浏览」）仍抛错并按 msg 显示。
        val endOfList = albums.isEmpty() && root.str("msg") == "失败"
        if (status != 1 && !endOfList) throw ZJiaApiException(root.messageOr("Z家首页加载失败"))
        return ZJiaHomePage(
            albums = albums,
            audioAlbums = root.array("roundlist").mapNotNull { it.obj()?.album() },
            page = page,
            status = status,
            message = root.str("msg"),
            pagec = root.int("pagec"),
        )
    }

    internal fun parseSearch(body: String): ZJiaSearchResult {
        val root = parse(body)
        val status = root.int("status")
        if (status != 1) throw ZJiaApiException(root.messageOr("搜索失败"))
        return ZJiaSearchResult(
            albums = root.array("albumlist").mapNotNull { it.obj()?.album() },
            total = root.int("countc"),
            status = status,
            message = root.str("msg"),
            pagec = root.int("pagec"),
        )
    }

    internal fun parseAlbumPage(body: String, page: Int): ZJiaAlbumPage {
        val root = parse(body)
        return ZJiaAlbumPage(
            items = root.array("songlist").mapNotNull { it.obj()?.media() },
            page = page,
            status = root.int("status"),
            message = root.str("msg"),
            pagec = root.int("pagec"),
        )
    }

    /**
     * 目录列表接口当前一次返回全部（常见 4/100/204/245 条），下一页返回 status=0 空列表；
     * 这里仍按 p=1..N 循环到空/非成功页，服务端以后真分页时也能自动取全。
     */
    suspend fun albumAll(path: String): List<ZJiaMedia> =
        albumAll(path) { page -> albumPage(path, page) }

    /** 可注入页加载器，JVM 单测能锁定 p 递增、去重和终止条件（当前服务端 p=2 起为空）。 */
    internal suspend fun albumAll(
        path: String,
        loadPage: suspend (Int) -> ZJiaAlbumPage,
    ): List<ZJiaMedia> {
        val merged = linkedMapOf<String, ZJiaMedia>()
        for (page in 1..MAX_ALBUM_PAGES) {
            val result = loadPage(page)
            if (page == 1 && result.status != 1) {
                throw ZJiaApiException("该目录暂时没有可播放的文件")
            }
            if (result.items.isEmpty()) break
            var added = 0
            result.items.forEach { media ->
                val key = media.furl.ifBlank { "${media.fname}#${media.pid}" }
                if (key.isNotBlank() && !merged.containsKey(key)) {
                    merged[key] = media
                    added++
                }
            }
            // 防止反向代理/接口异常时同一页反复返回，最多再走一页确认。
            if (added == 0) break
            if (result.status != 1) break
        }
        return merged.values.toList()
    }

    private const val MAX_ALBUM_PAGES = 200

    private suspend fun get(url: HttpUrl): String = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", ApiConfig.USER_AGENT)
            .header("Accept", "application/json")
            .build()
        val response = try {
            client.newCall(request).execute()
        } catch (e: IOException) {
            try {
                client.newCall(request).execute()
            } catch (_: IOException) {
                throw ZJiaApiException("Z家暂时无法访问，请检查网络后重试")
            }
        }
        response.use { resp ->
            val body = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                throw ZJiaApiException("Z家服务暂时不可用（HTTP ${resp.code}）")
            }
            if (body.isBlank()) throw ZJiaApiException("Z家返回了空数据")
            body
        }
    }

    private fun parse(body: String): JsonObject = try {
        json.parseToJsonElement(body).jsonObject
    } catch (_: Exception) {
        throw ZJiaApiException("Z家返回的数据无法解析")
    }

    private fun JsonElement.obj(): JsonObject? = this as? JsonObject

    private fun JsonElement.stringValue(): String? = when (this) {
        is JsonPrimitive -> contentOrNull
        else -> null
    }

    private fun JsonObject.str(key: String): String = this[key]?.stringValue().orEmpty()

    private fun JsonObject.int(key: String): Int =
        this[key]?.let { element ->
            if (element is JsonPrimitive) {
                element.intOrNull ?: element.contentOrNull?.toIntOrNull()
            } else null
        } ?: 0

    private fun JsonObject.long(key: String): Long =
        this[key]?.let { element ->
            if (element is JsonPrimitive) {
                element.contentOrNull?.toLongOrNull()
            } else null
        } ?: 0L

    private fun JsonObject.messageOr(fallback: String): String =
        str("msg").takeIf { it.isNotBlank() && it != "nook" } ?: fallback

    /** albumlist/roundlist/songlist 在空页有时返回 "" 或 0，不能直接反序列化成 List。 */
    private fun JsonObject.array(key: String): List<JsonElement> =
        (this[key] as? JsonArray)?.toList().orEmpty()

    private fun JsonObject.album(): ZJiaAlbum = ZJiaAlbum(
        fdir = str("fdir"),
        count = int("count"),
        furl = str("furl"),
        fname = str("fname"),
        pid = long("pid"),
    )

    private fun JsonObject.media(): ZJiaMedia = ZJiaMedia(
        pid = long("pid"),
        furl = str("furl"),
        fdir = str("fdir"),
        fname = str("fname"),
        img = str("img"),
    )
}
