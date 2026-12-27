package cn.mmusic.app.data.ximalaya.listen

import cn.mmusic.app.data.model.CommentResponse
import cn.mmusic.app.data.ximalaya.XimalayaStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

class ListenApiException(message: String) : Exception(message)

/**
 * 听书接口层：全部原生直连喜马拉雅公开接口，不依赖 zspcms PHP。
 *
 * 排行榜一级菜单用官方 top 页实际调用的 `rank/v4/rankTabs?sceneId=1`（19 组 / 129 项），
 * 自动获取而不是使用旧的硬编码 xm_ph 列表；排行榜二级专辑用 dws `xm-sign` 直连
 * `rank/v4/element`。分类/频道等请求会带上用户已登录的喜马拉雅 web cookie（未登录也可浏览）。
 */
class ListenApi(
    private val client: OkHttpClient = defaultClient(),
) {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true; coerceInputValues = true }
    private val categoryMetaCache = mutableMapOf<String, List<ListenCategoryMetaGroup>>()

    /**
     * 当前分类页使用 /revision/category/v2/allCategory（18 个带内容分类），
     * 同时保留首页/榜单仍引用的旧分类（头条、情感、人文、IT科技等），
     * 旧分类没有 category/albums 数据时由 category screen 改用 indexModuleKey。
     */
    suspend fun categories(): List<ListenCategory> {
        val active = ListenParsers.parseActiveCategories(
            get("$WWW_BASE/revision/category/v2/allCategory"),
        )
        val legacy = runCatching {
            ListenParsers.parseCategories(get("$WWW_BASE/revision/category/allCategoryInfo"))
        }.getOrDefault(emptyList())
        val cards = runCatching { homeRecommendCards() }.getOrDefault(emptyList())
        val ranks = runCatching { homeRankSections() }.getOrDefault(emptyList())
        return ListenParsers.mergeCategories(active, legacy, cards, ranks)
    }

    suspend fun categoryAlbums(
        categoryId: Int,
        page: Int,
        pageSize: Int,
        sort: Int,
    ): ListenAlbumPage = ListenParsers.parseCategoryAlbums(
        get("$M_BASE/revision/category/v2/albums?pageNum=$page&pageSize=$pageSize&sort=$sort&categoryId=$categoryId"),
    )

    /** 分类页元数据筛选（是否付费/会员畅听等），按 categoryCode 缓存。 */
    suspend fun categoryMeta(categoryCode: String): List<ListenCategoryMetaGroup> {
        val cacheKey = categoryCode.trim().lowercase()
        categoryMetaCache[cacheKey]?.let { return it }
        val code = URLEncoder.encode(categoryCode, Charsets.UTF_8.name())
        val groups = ListenParsers.parseCategoryMetaGroups(
            get("$M_BASE/m-revision/page/category/queryCategoryPage?categoryCode=$code&pageSize=1&sort=0"),
        )
        if (groups.isNotEmpty()) categoryMetaCache[cacheKey] = groups
        return groups
    }

    /**
     * 带元数据筛选的分类分页。metas 形如 132_2721-249_3720；
     * 新分类页的 sort：0 综合/最火、1 最新、2 播放最多，与旧接口 1/2/3 映射。
     */
    suspend fun categoryPageAlbums(
        categoryCode: String,
        page: Int,
        pageSize: Int,
        sort: Int,
        metas: String,
    ): ListenAlbumPage {
        val code = URLEncoder.encode(categoryCode, Charsets.UTF_8.name())
        val serverSort = when (sort) { 1 -> 0; 2 -> 1; 3 -> 2; else -> 0 }
        val metaQuery = if (metas.isBlank()) "" else "&metas=${URLEncoder.encode(metas, Charsets.UTF_8.name())}"
        return ListenParsers.parseCategoryPageAlbums(
            get("$M_BASE/m-revision/page/category/queryCategoryAlbumsByPage?categoryCode=$code&page=$page&pageSize=$pageSize&sort=$serverSort$metaQuery"),
        )
    }

    /** 起始页「新人必听」：与分类专辑同端点，但不传 categoryId（R-470）。 */
    suspend fun newAlbums(page: Int = 1, pageSize: Int = 6, sort: Int = 1): ListenAlbumPage =
        ListenParsers.parseCategoryAlbums(
            get("$M_BASE/revision/category/v2/albums?pageNum=$page&pageSize=$pageSize&sort=$sort"),
        )

    /** 起始页轮播：m.ximalaya.com 首页 mbanner（R-470）。 */
    suspend fun homeBanners(): List<ListenHomeBanner> =
        ListenParsers.parseHomeBanners(
            get("$M_BASE/web-config/api/jc/queryAllData?app=web&group=www-revision&key=mbanner"),
        )

    /** 起始页推荐卡片：m.ximalaya.com 首页 getRecommend（R-470）。 */
    suspend fun homeRecommendCards(): List<ListenHomeCard> =
        ListenParsers.parseHomeRecommendCards(
            get("$M_BASE/revision/explore/v2/getRecommend?useCache=true"),
        )

    /** 起始页分类榜：m.ximalaya.com 首页 queryIndexTabContent（R-470，无需 xm-sign）。 */
    suspend fun homeRankSections(moduleKey: String = "tuijian"): List<ListenHomeSection> =
        ListenParsers.parseHomeRankSections(
            get("$M_BASE/m-revision/page/index/queryIndexTabContent?moduleKey=$moduleKey"),
        )

    suspend fun searchAlbums(keyword: String, page: Int, pageSize: Int): ListenAlbumPage {
        val kw = URLEncoder.encode(keyword, Charsets.UTF_8.name())
        return ListenParsers.parseSearchAlbums(
            get("$WWW_BASE/revision/search?core=album&kw=$kw&page=$page&rows=$pageSize"),
        )
    }

    /**
     * 排行榜一级菜单：自动抓取官方 top 页（www/m.ximalaya.com/top/）使用的
     * `rank/v4/rankTabs?sceneId=1`。返回 19 个分组（全站/小说/…）及各组榜单项
     * （热播/完结/… + rankingId）；不做 HTML 解析，直接取页面自身的数据接口，稳定性更高。
     * 旧的 xm_ph 183 条硬编码列表已不再使用。做 10 分钟内存缓存。
     */
    suspend fun rankTabs(forceRefresh: Boolean = false): List<ListenRankTabGroup> {
        val cached = rankTabsCache
        if (!forceRefresh && cached != null &&
            System.currentTimeMillis() - cached.first < RANK_TABS_TTL_MS
        ) {
            return cached.second
        }
        val tabs = try {
            ListenParsers.parseRankTabs(get("$WWW_BASE/revision/rank/v4/rankTabs?sceneId=1"))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (cached != null) return cached.second
            throw e
        }
        if (tabs.isNotEmpty()) rankTabsCache = System.currentTimeMillis() to tabs
        return tabs
    }

    /**
     * 排行榜二级：按菜单 typeId 直连喜马拉雅 rank/v4/element。
     * 该接口要求 xm-sign；签名由 App 内隐藏 WebView 运行官方 dws 脚本生成（见 XimalayaSignWebView）。
     * 与旧 JS 一致，带上已登录的喜马拉雅 web cookie（没有也可）。
     */
    suspend fun rankAlbums(rankingId: Int, sign: String): ListenRankAlbums {
        if (sign.isBlank()) throw ListenApiException("排行榜签名未生成")
        return ListenParsers.parseRankAlbumsElement(
            get(
                "$M_BASE/revision/rank/v4/element?rankingId=$rankingId",
                extraHeaders = mapOf("xm-sign" to sign),
            ),
        )
    }

    suspend fun channelGroups(): List<ListenChannelGroup> =
        ListenParsers.parseChannelGroups(
            get("$WWW_BASE/revision/metadata/v2/group/all"),
        )

    suspend fun groupChannels(groupId: Int): List<ListenChannel> =
        ListenParsers.parseGroupChannels(
            get("$WWW_BASE/revision/metadata/v2/group/channels?groupId=$groupId"),
        )

    suspend fun channelAlbums(
        metadataValueId: Int,
        page: Int,
        pageSize: Int,
        sort: Int,
    ): ListenAlbumPage = ListenParsers.parseCategoryAlbums(
        get("$WWW_BASE/revision/metadata/v2/channel/albums?pageNum=$page&pageSize=$pageSize&sort=$sort&metadataValueId=$metadataValueId&metadata=%7B%7D"),
    )

    suspend fun albumDetail(albumId: Long): ListenAlbumDetail =
        ListenParsers.parseAlbumDetail(
            get("$WWW_BASE/revision/album/v1/simple?albumId=$albumId"),
        )

    suspend fun albumTracks(
        albumId: Long,
        page: Int,
        pageSize: Int,
        sort: Int,
    ): ListenTrackPage = ListenParsers.parseAlbumTracks(
        get("$WWW_BASE/revision/album/getTracksList?albumId=$albumId&pageNum=$page&sort=$sort&pageSize=$pageSize"),
    )

    /** 主播全部专辑（分页）：旧 Audio.php::getAnchorAlbumsList / fetchAnchorAlbums。 */
    suspend fun anchorAlbums(uid: Long, page: Int, pageSize: Int): ListenAlbumPage =
        ListenParsers.parseAnchorAlbums(
            get("$WWW_BASE/revision/user/pub?page=$page&pageSize=$pageSize&keyWord=&uid=$uid"),
            pageSize,
        )

    /** 相关专辑兜底：旧 Audio.php::ajaxgetmoresongnew 里的 `revision/seo/hotWordAlbums`（xgalbums）。 */
    suspend fun hotWordAlbums(albumId: Long): List<ListenAlbum> =
        ListenParsers.parseHotWordAlbums(
            get("$WWW_BASE/revision/seo/hotWordAlbums?id=$albumId&queryType=1"),
        )

    /**
     * 相关专辑：搜索核心词（旧 JS getRelatedAlbums）+ hotWordAlbums 兜底。
     * 当前个别专辑的官方 relative_album 接口已返回空；这里按旧 JS 的真实调用链取数据。
     */
    suspend fun relatedAlbums(albumId: Long, albumTitle: String): List<ListenAlbum> {
        val hot = runCatching { hotWordAlbums(albumId) }.getOrDefault(emptyList())
        val core = ListenRelated.extractCoreWords(albumTitle)
        val searched = if (core.length >= 2) {
            runCatching { searchAlbums(core, 1, 22).albums }.getOrDefault(emptyList())
        } else {
            emptyList()
        }
        return ListenRelated.select(albumId, albumTitle, hot, searched)
    }

    /** 听书评论列表：读接口走 common.php 的 XmlycreateSig/createUrl + /comments/track_comments。 */
    suspend fun trackComments(
        trackId: Long,
        page: Int,
        count: Int,
        sort: String = "desc",
    ): CommentResponse {
        val body = signedGet(
            "/comments/track_comments",
            mapOf(
                "track_id" to trackId.toString(),
                "page" to page.toString(),
                "count" to count.toString(),
                "sort" to sort,
            ),
        )
        return ListenParsers.parseTrackComments(body)
    }

    /** 评论总数：拿 total_count，供播放页评论角标。 */
    suspend fun trackCommentTotal(trackId: Long): Int {
        val body = signedGet(
            "/comments/track_comments",
            mapOf(
                "track_id" to trackId.toString(),
                "page" to "1",
                "count" to "1",
                "sort" to "desc",
            ),
        )
        return ListenParsers.parseTrackCommentTotal(body)
    }

    /**
     * 删除自己的评论/回复（R-473）：桌面 web 评论模块使用的 cancel 接口。
     * POST /revision/comment/v1/cancel，表单 trackId/commentId；需要喜马拉雅登录态。
     * 复用 commentCookie（web 优先 / APK 合成），不调用旧 Node/PHP。
     */
    suspend fun deleteTrackComment(trackId: Long, commentId: Long): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                if (commentId <= 0) error("评论 id 无效")
                val cookie = XimalayaStore.commentCookie()
                if (cookie.isBlank()) error("请先登录喜马拉雅后再删除")
                val form = FormBody.Builder()
                    .add("trackId", trackId.toString())
                    .add("commentId", commentId.toString())
                    .build()
                val request = Request.Builder()
                    .url("$WWW_BASE/revision/comment/v1/cancel")
                    .header("User-Agent", DESKTOP_UA)
                    .header("Accept", "application/json, text/plain, */*")
                    .header("Accept-Language", "zh-CN,zh;q=0.9,en;q=0.8")
                    .header("Referer", "$WWW_BASE/sound/$trackId")
                    .header("Origin", WWW_BASE)
                    .header("Cookie", cookie)
                    .post(form)
                    .build()
                val response = try {
                    client.newCall(request).execute()
                } catch (e: IOException) {
                    throw ListenApiException("连接服务失败：${e.message ?: "请检查网络"}")
                }
                response.use { resp ->
                    val body = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) {
                        throw ListenApiException("删除请求失败（HTTP ${resp.code}）")
                    }
                    val root = runCatching {
                        json.parseToJsonElement(body) as? JsonObject
                    }.getOrNull()
                    val ret = root?.get("ret")?.jsonPrimitive?.contentOrNull?.toIntOrNull()
                        ?: root?.get("code")?.jsonPrimitive?.contentOrNull?.toIntOrNull()
                    if (ret != null && ret != 0 && ret != 200) {
                        val msg = root?.get("msg")?.jsonPrimitive?.contentOrNull.orEmpty()
                        throw ListenApiException(msg.ifBlank { "删除失败（ret=$ret）" })
                    }
                }
            }.onFailure { e ->
                if (e is CancellationException) throw e
            }
        }

    /**
     * 发表评论/回复：旧 comment_page.html + public/bin/server.js 的 web 路径
     * `POST https://www.ximalaya.com/revision/comment/v1/create`（Cookie 鉴权）。
     * 返回失败时给出接口 msg；web 登录优先，只有 APK 登录时用合成的 App cookie（R-469）。
     */
    suspend fun createTrackComment(trackId: Long, content: String, parentId: Long = 0L): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val text = content.trim()
                if (text.isEmpty()) error("评论内容不能为空")
                val cookie = XimalayaStore.commentCookie()
                if (cookie.isBlank()) error("请先登录喜马拉雅后再评论")
                val form = FormBody.Builder()
                    .add("trackId", trackId.toString())
                    .add("content", text)
                    .add("parentId", parentId.toString())
                    .build()
                val request = Request.Builder()
                    .url("$WWW_BASE/revision/comment/v1/create")
                    .header("User-Agent", DESKTOP_UA)
                    .header("Accept", "application/json, text/plain, */*")
                    .header("Accept-Language", "zh-CN,zh;q=0.9,en;q=0.8")
                    .header("Referer", "$WWW_BASE/sound/$trackId")
                    .header("Origin", WWW_BASE)
                    .header("Cookie", cookie)
                    .post(form)
                    .build()
                val response = try {
                    client.newCall(request).execute()
                } catch (e: IOException) {
                    throw ListenApiException("连接服务失败：${e.message ?: "请检查网络"}")
                }
                response.use { resp ->
                    val body = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) {
                        throw ListenApiException("评论请求失败（HTTP ${resp.code}）")
                    }
                    val root = runCatching {
                        json.parseToJsonElement(body) as? JsonObject
                    }.getOrNull()
                    val ret = root?.get("ret")?.jsonPrimitive?.contentOrNull?.toIntOrNull()
                        ?: root?.get("code")?.jsonPrimitive?.contentOrNull?.toIntOrNull()
                    if (ret != null && ret != 0 && ret != 200) {
                        val msg = root?.get("msg")?.jsonPrimitive?.contentOrNull.orEmpty()
                        throw ListenApiException(msg.ifBlank { "评论发送失败（ret=$ret）" })
                    }
                }
            }.onFailure { e ->
                if (e is CancellationException) throw e
            }
        }

    private suspend fun signedGet(path: String, params: Map<String, String>): String {
        val query = XimalayaOpenSigner.signedQuery(params)
        return get(
            "$API_BASE$path?$query",
            extraHeaders = mapOf("User-Agent" to DESKTOP_UA),
            withXimalayaCookie = true,
        )
    }

    /**
     * R-483：本地听书下载文件缺失 tag/封面时，按 trackId 取章节元数据（不取播放地址）。
     * 先走 www 的毫秒时间戳 baseInfo（实测可用），失败再退回播放同款 mobile 秒级 URL。
     * 返回的封面是原始 https 地址，调用方负责下载/压缩/写回。
     */
    suspend fun trackMeta(trackId: Long): ListenTrackMeta {
        val now = System.currentTimeMillis()
        val urls = listOf(
            "https://www.ximalaya.com/mobile-playpage/track/v3/baseInfo/$now?device=web&trackId=$trackId&trackQualityLevel=1",
            "$PLAY_BASE/mobile-playpage/track/v3/baseInfo/${now / 1000}?device=web&trackId=$trackId",
        )
        var last: Throwable? = null
        for (url in urls) {
            try {
                val body = get(
                    url,
                    extraHeaders = mapOf(
                        "Referer" to "$WWW_BASE/sound/$trackId",
                    ),
                )
                return ListenParsers.parseTrackMeta(body)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                last = e
            }
        }
        throw last ?: ListenApiException("获取章节元数据失败")
    }

    /**
     * 播放地址：baseInfo 返回的 playUrlList.url 是 AES-ECB 密文，解析时解密。
     * 请求需要当前时间戳；已登录的喜马拉雅 web cookie 由 get() 自动带上。
     */
    suspend fun trackPlayUrl(trackId: Long): String {
        val ts = System.currentTimeMillis() / 1000
        return ListenPlayUrl.parse(
            get("$PLAY_BASE/mobile-playpage/track/v3/baseInfo/$ts?device=web&trackId=$trackId"),
        )
    }

    private suspend fun get(
        url: String,
        extraHeaders: Map<String, String> = emptyMap(),
        withXimalayaCookie: Boolean = true,
    ): String = withContext(Dispatchers.IO) {
        val builder = Request.Builder()
            .url(url)
            .header("User-Agent", UA)
            .header("Accept", "application/json, text/plain, */*")
        extraHeaders.forEach { (name, value) -> builder.header(name, value) }
        if (withXimalayaCookie) {
            val cookie = XimalayaStore.webCookie()
            if (cookie.isNotBlank()) builder.header("Cookie", cookie)
        }
        val response = try {
            client.newCall(builder.get().build()).execute()
        } catch (e: IOException) {
            throw ListenApiException("连接服务失败：${e.message ?: "请检查网络"}")
        }
        response.use { resp ->
            val body = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                throw ListenApiException("请求失败（HTTP ${resp.code}）")
            }
            if (body.isBlank()) throw ListenApiException("服务返回空内容")
            body
        }
    }

    companion object {
        private const val WWW_BASE = "https://www.ximalaya.com"
        private const val API_BASE = "https://api.ximalaya.com"
        private const val M_BASE = "https://m.ximalaya.com"
        private const val PLAY_BASE = "https://mobile.ximalaya.com"
        private const val RANK_TABS_TTL_MS = 10 * 60_000L
        @Volatile private var rankTabsCache: Pair<Long, List<ListenRankTabGroup>>? = null
        private const val UA =
            "Mozilla/5.0 (iPhone; CPU iPhone OS 16_6 like Mac OS X) AppleWebKit/605.1.15 " +
                "(KHTML, like Gecko) Version/16.6 Mobile/15E148 Safari/604.1"
        private const val DESKTOP_UA =
            "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_11_6) AppleWebKit/537.36 " +
                "(KHTML, like Gecko) Chrome/103.0.0.0 Safari/537.36"

        private fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .writeTimeout(20, TimeUnit.SECONDS)
            .build()
    }
}
