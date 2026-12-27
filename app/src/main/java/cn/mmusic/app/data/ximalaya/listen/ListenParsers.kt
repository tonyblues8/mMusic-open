package cn.mmusic.app.data.ximalaya.listen

import cn.mmusic.app.data.model.CommentItem
import cn.mmusic.app.data.model.CommentResponse
import cn.mmusic.app.data.model.CommentUser
import cn.mmusic.app.data.model.RepliedComment
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * 喜马拉雅听书接口的 JSON 解析（纯 Kotlin，无 Android 依赖，方便 JVM 单测）。
 * 字段名来自旧 web2app Audio.php / 前端 zplayer.js，但接口是原生直连喜马拉雅。
 */
internal object ListenParsers {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true; coerceInputValues = true }

    fun parseCategories(body: String): List<ListenCategory> {
        val root = rootObject(body)
        val data = root["data"] as? JsonArray ?: return emptyList()
        return data.mapNotNull { it as? JsonObject }.flatMap { group ->
            val groupName = group.text("name")
            group.objects("categories")
                .filter { (it["displayStatus"]?.int() ?: 1) == 1 }
                .mapNotNull { cat ->
                    val id = cat.long("id").toInt()
                    if (id <= 0) return@mapNotNull null
                    val name = cat.text("displayName").ifBlank { cat.text("name") }
                    if (name.isBlank()) return@mapNotNull null
                    ListenCategory(
                        id = id,
                        name = name,
                        groupName = groupName,
                        code = cat.text("pinyin").ifBlank { cat.text("name") },
                        order = cat.int("position", 0),
                    )
                }
        }.distinctBy { it.id }
    }

    /** 分类页元数据筛选组：是否付费（132）/ 会员畅听（249）等。 */
    fun parseCategoryMetaGroups(body: String): List<ListenCategoryMetaGroup> {
        val data = rootObject(body).obj("data") ?: return emptyList()
        return data.objects("categoryMetaDatas").mapNotNull { group ->
            val id = group.long("id").toInt()
            val values = group.objects("metaValues").mapNotNull { value ->
                val valueId = value.long("id").toInt()
                val displayName = value.text("displayName").ifBlank { value.text("name") }
                if (valueId <= 0 || displayName.isBlank()) null else ListenCategoryMetaValue(
                    id = valueId,
                    name = value.text("name"),
                    displayName = displayName,
                )
            }.distinctBy { it.id }
            if (id <= 0 || values.isEmpty()) null else ListenCategoryMetaGroup(
                id = id,
                name = group.text("name"),
                displayName = group.text("displayName"),
                values = values,
            )
        }.distinctBy { it.id }
    }

    /** 新分类页（queryCategoryAlbumsByPage）的 albumBriefDetailInfos 嵌套结构。 */
    fun parseCategoryPageAlbums(body: String): ListenAlbumPage {
        val data = rootObject(body).obj("data") ?: return ListenAlbumPage(emptyList(), false)
        val albums = data.objects("albumBriefDetailInfos").mapNotNull { item ->
            val info = item.obj("albumInfo") ?: return@mapNotNull null
            val id = info.long("id").ifZero(item.long("id"))
            if (id <= 0) return@mapNotNull null
            val stats = item.obj("statCountInfo")
            val anchor = item.obj("anchorInfo")
            val page = item.obj("pageUriInfo")
            ListenAlbum(
                id = id,
                title = stripHtml(info.text("title").ifBlank { info.text("customTitle") }),
                cover = listenImageUrl(info.text("cover")),
                anchorName = anchor?.text("nickname").orEmpty(),
                anchorId = anchor?.long("id") ?: 0L,
                playCount = stats?.long("playCount") ?: 0L,
                trackCount = stats?.long("trackCount")?.toInt() ?: 0,
                isPaid = info.int("albumPayType", 0) != 0,
                isFinished = info.int("albumFinishTag", 0) == 2,
                intro = stripHtml(info.text("shortIntro")),
                categoryName = page?.text("categoryName").orEmpty(),
            )
        }.filter { it.id > 0 }.distinctBy { it.id }
        val total = data.long("totalCount").toInt()
        val page = data.int("page", 1)
        val pageSize = data.int("pageSize", albums.size)
        val hasMore = albums.isNotEmpty() && page * pageSize < total
        return ListenAlbumPage(albums = albums, hasMore = hasMore, total = total)
    }

    private fun Long.ifZero(other: Long): Long = if (this == 0L) other else this

    /** 当前分类页使用的新分类树（/revision/category/v2/allCategory）。 */
    fun parseActiveCategories(body: String): List<ListenCategory> {
        val cats = rootObject(body).obj("data")?.objects("categories") ?: return emptyList()
        return cats.mapNotNull { cat ->
            if (!cat.bool("isDisplay", true)) return@mapNotNull null
            val id = cat.long("id").toInt()
            val name = cat.text("title").ifBlank { cat.text("displayName") }
            if (id <= 0 || name.isBlank()) return@mapNotNull null
            ListenCategory(
                id = id,
                name = name,
                code = cat.text("name"),
                order = cat.int("orderNum", 0),
            )
        }.distinctBy { it.id }
    }

    /**
     * 合并当前分类树与首页/榜单仍引用的旧分类：
     * - 首页卡片顺序优先（含「头条」等首页专属分类）；
     * - 当前分类树其余项按 orderNum；
     * - 榜单引用的旧分类（如 情感/人文/IT科技）保留，内容改用 indexModuleKey。
     */
    fun mergeCategories(
        active: List<ListenCategory>,
        legacy: List<ListenCategory>,
        homeCards: List<ListenHomeCard>,
        homeSections: List<ListenHomeSection>,
    ): List<ListenCategory> {
        val legacyById = legacy.associateBy { it.id }
        val legacyByCode = legacy.filter { it.code.isNotBlank() }.associateBy { it.code.lowercase() }
        val enriched = active.map { cat ->
            val old = legacyById[cat.id]
            if (old == null) cat else cat.copy(
                code = old.code.ifBlank { cat.code },
                groupName = cat.groupName.ifBlank { old.groupName },
            )
        }
        val activeById = enriched.associateBy { it.id }
        val activeByCode = enriched.filter { it.code.isNotBlank() }.associateBy { it.code.lowercase() }
        val result = linkedMapOf<Int, ListenCategory>()
        homeCards.forEach { card ->
            val activeMatch = activeById[card.categoryId] ?: activeByCode[card.categoryCode.lowercase()]
            val legacyMatch = legacyById[card.categoryId] ?: legacyByCode[card.categoryCode.lowercase()]
            val chosen = activeMatch ?: legacyMatch?.copy(indexModuleKey = legacyMatch.code)
            if (chosen != null) result.putIfAbsent(chosen.id, chosen)
        }
        enriched.sortedBy { it.order }.forEach { result.putIfAbsent(it.id, it) }
        homeSections.forEach { section ->
            val code = section.categoryCode.lowercase()
            if (code.isNotBlank() && code !in activeByCode && result.values.none { it.code.equals(code, true) }) {
                legacyByCode[code]?.let { old ->
                    result.putIfAbsent(old.id, old.copy(indexModuleKey = old.code))
                }
            }
        }
        return result.values.toList()
    }

    fun parseCategoryAlbums(body: String): ListenAlbumPage {
        val data = rootObject(body).obj("data") ?: return ListenAlbumPage(emptyList(), false)
        val albums = data.objects("albums").map { albumFromCategoryJson(it) }.distinctBy { it.id }
        val total = data.long("total").toInt()
        val page = data.int("pageNum", 1)
        val pageSize = data.int("pageSize", albums.size)
        val hasMore = albums.isNotEmpty() && page * pageSize < total
        return ListenAlbumPage(albums = albums, hasMore = hasMore, total = total)
    }

    fun parseSearchAlbums(body: String): ListenAlbumPage {
        val response = rootObject(body).obj("data")?.obj("result")?.obj("response")
            ?: return ListenAlbumPage(emptyList(), false)
        val docs = response.objects("docs")
        val albums = docs.map { albumFromSearchJson(it) }.distinctBy { it.id }
        val total = response.long("total").toInt().takeIf { it > 0 }
            ?: response.long("numFound").toInt()
        val page = response.int("currentPage", 1)
        val pageSize = response.int("pageSize", albums.size)
        val hasMore = albums.isNotEmpty() && (page * pageSize < total || page < response.int("totalPage", 0))
        return ListenAlbumPage(albums = albums, hasMore = hasMore, total = total)
    }

    /** 起始页轮播：mbanner 的 data[].data[]，url 只接受 /album/<id> 或 http(s) 外链。 */
    fun parseHomeBanners(body: String): List<ListenHomeBanner> {
        val root = rootObject(body)
        val groups = (root["data"] as? JsonArray)?.mapNotNull { it as? JsonObject }.orEmpty()
        return groups.flatMap { it.objects("data") }.mapNotNull { item ->
            val image = listenImageUrl(item.text("coverPath"))
            if (image.isBlank()) return@mapNotNull null
            val url = item.text("url").trim()
            val albumId = Regex("^/album/(\\d+)").find(url)?.groupValues?.getOrNull(1)?.toLongOrNull() ?: 0L
            val external = if (url.startsWith("http://") || url.startsWith("https://")) url else ""
            if (albumId <= 0 && external.isBlank()) return@mapNotNull null
            ListenHomeBanner(
                title = stripHtml(item.text("longTitle").ifBlank { item.text("title") }),
                image = image,
                albumId = albumId,
                externalUrl = external,
            )
        }.distinctBy { it.image to it.title }
    }

    /** 起始页推荐卡片：getRecommend 的 data.cards[]，专辑字段与分类专辑接口一致。 */
    fun parseHomeRecommendCards(body: String): List<ListenHomeCard> {
        val cards = rootObject(body).obj("data")?.objects("cards") ?: return emptyList()
        return cards.mapNotNull { card ->
            val albums = card.objects("albumList")
                .map { albumFromCategoryJson(it) }
                .filter { it.id > 0 }
                .distinctBy { it.id }
            if (albums.isEmpty()) return@mapNotNull null
            val moreUrl = card.text("moreUrl")
            ListenHomeCard(
                title = stripHtml(card.text("title")),
                albums = albums,
                moreUrl = moreUrl,
                categoryId = card.int("categoryId", 0),
                categoryCode = card.text("name").ifBlank { moreUrl.trim('/').substringBefore('/') },
            )
        }
    }

    /**
     * 起始页分类榜：queryIndexTabContent?moduleKey=tuijian 的
     * moduleRankDatas[]。专辑信息嵌套在 albumInfo/statCountInfo/anchorInfo 中。
     */
    fun parseHomeRankSections(body: String): List<ListenHomeSection> {
        val modules = rootObject(body).obj("data")?.obj("moduleContent")
            ?.objects("moduleRankDatas") ?: return emptyList()
        return modules.mapNotNull { module ->
            val rankList = module.obj("rankingContentInfoList")
            val title = stripHtml(rankList?.text("title").orEmpty())
                .ifBlank { stripHtml(module.text("title")) }
            val moreLink = module.text("moreLink")
            val categoryCode = rankList?.text("categoryCode").orEmpty()
                .ifBlank { moreLink.trim('/').substringBefore('/') }
            val items = rankList?.objects("rankModuleInfoList").orEmpty()
            val albums = items.mapNotNull { item ->
                val info = item.obj("albumInfo") ?: return@mapNotNull null
                val id = info.long("id")
                if (id <= 0) return@mapNotNull null
                val stats = item.obj("statCountInfo")
                val anchor = item.obj("anchorInfo")
                val page = item.obj("pageUriInfo")
                ListenAlbum(
                    id = id,
                    title = stripHtml(info.text("title")),
                    cover = listenImageUrl(info.text("cover")),
                    anchorName = anchor?.text("nickname").orEmpty(),
                    anchorId = anchor?.long("id") ?: 0L,
                    playCount = stats?.long("playCount") ?: 0L,
                    trackCount = stats?.long("trackCount")?.toInt() ?: 0,
                    isPaid = (info.text("price").toDoubleOrNull() ?: 0.0) > 0,
                    intro = stripHtml(info.text("shortIntro")),
                    categoryName = page?.text("categoryName").orEmpty(),
                )
            }.filter { it.id > 0 }.distinctBy { it.id }
            if (albums.isEmpty()) null else ListenHomeSection(
                title = title,
                albums = albums,
                categoryCode = categoryCode,
                moreLink = moreLink,
            )
        }
    }

    /**
     * 排行榜一级菜单：官方 top 页（www/m.ximalaya.com/top/）实际调用的 rankTabs 接口。
     * data.tabLists 是 19 个分组（全站/小说/相声评书/...），每个 tabWraps 是榜单项
     * （热播/完结/... + rankingId）。不再使用旧 xm_ph 的硬编码 183 列表。
     */
    fun parseRankTabs(body: String): List<ListenRankTabGroup> {
        val tabs = rootObject(body).obj("data")?.objects("tabLists") ?: return emptyList()
        return tabs.mapNotNull { group ->
            val groupId = group.long("id").toInt()
            val groupName = stripHtml(group.text("name"))
            if (groupId <= 0 || groupName.isBlank()) return@mapNotNull null
            val items = group.objects("tabWraps").mapNotNull { item ->
                val rankingId = item.long("rankingId").toInt()
                val itemName = stripHtml(item.text("name"))
                if (rankingId <= 0 || itemName.isBlank()) return@mapNotNull null
                ListenRankTabItem(
                    id = item.long("id").toInt(),
                    name = itemName,
                    rankingId = rankingId,
                )
            }
            if (items.isEmpty()) null else ListenRankTabGroup(groupId, groupName, items)
        }
    }

    /** 排行榜二级：rank/v4/element 的 data.rankList；保留官方榜单标题/副标题并摊平专辑。 */
    fun parseRankAlbumsElement(body: String): ListenRankAlbums {
        val data = rootObject(body).obj("data") ?: return ListenRankAlbums()
        val rankList = data.objects("rankList")
        val albums = rankList
            .flatMap { it.objects("albums") }
            .map { albumFromRankJson(it) }
            .filter { it.id > 0 }
            .distinctBy { it.id }
        return ListenRankAlbums(
            title = stripHtml(rankList.firstOrNull()?.text("title").orEmpty()),
            subtitle = stripHtml(rankList.firstOrNull()?.text("subtitle").orEmpty()),
            albums = albums,
        )
    }

    /** 频道一级：旧 JS getChannel() 直接请求 group/all，得到 top 级频道组。 */
    fun parseChannelGroups(body: String): List<ListenChannelGroup> {
        val groups = rootObject(body).obj("data")?.objects("groups") ?: emptyList()
        return groups.mapNotNull { group ->
            val id = group.long("id").toInt()
            val name = stripHtml(group.text("name"))
            if (id <= 0 || name.isBlank()) return@mapNotNull null
            ListenChannelGroup(
                id = id,
                name = name,
                channelCount = group.long("channelCount").toInt(),
            )
        }
    }

    /** 频道二级：旧 JS getListCBofangren() 对应 group/channels?groupId=。 */
    fun parseGroupChannels(body: String): List<ListenChannel> {
        val channels = rootObject(body).obj("data")?.objects("channels") ?: emptyList()
        return channels.mapNotNull { channel ->
            val id = channel.long("channelId").toInt()
            val metadataValueId = channel.long("relationMetadataValueId").toInt()
            val name = stripHtml(channel.text("channelName"))
            if (id <= 0 || metadataValueId <= 0 || name.isBlank()) return@mapNotNull null
            ListenChannel(
                id = id,
                name = name,
                metadataValueId = metadataValueId,
                cover = listenImageUrl(channel.text("coverPath")),
                trackCount = channel.long("trackCount"),
            )
        }
    }

    fun parseAlbumDetail(body: String): ListenAlbumDetail {
        val data = rootObject(body).obj("data") ?: return ListenAlbumDetail(0, "")
        val info = data.obj("albumPageMainInfo") ?: return ListenAlbumDetail(0, "")
        val intro = info.text("detailRichIntro")
            .ifBlank { info.text("richIntro") }
            .ifBlank { info.text("shortIntro") }
            .ifBlank { info.text("personalDescription") }
        return ListenAlbumDetail(
            id = data.long("albumId").let { if (it > 0) it else info.long("albumId") },
            title = info.text("albumTitle"),
            cover = listenImageUrl(info.text("cover")),
            anchorId = info.long("anchorUid"),
            anchorName = info.text("anchorName"),
            categoryName = info.text("categoryTitle"),
            intro = stripHtml(intro),
            tags = info.textList("tags"),
            playCount = info.long("playCount"),
            subscribeCount = info.long("subscribeCount"),
            trackCount = info.int("trackCount", 0),
            isPaid = info.bool("isPaid"),
            isFinished = info.bool("isFinished"),
            updateDate = info.text("updateDate"),
        )
    }

    fun parseAlbumTracks(body: String): ListenTrackPage {
        val data = rootObject(body).obj("data") ?: return ListenTrackPage(emptyList(), false)
        val tracks = data.objects("tracks").map { trackFromJson(it) }
        val total = data.long("trackTotalCount").toInt()
        val page = data.int("pageNum", 1)
        val pageSize = data.int("pageSize", tracks.size)
        val hasMore = tracks.isNotEmpty() && page * pageSize < total
        return ListenTrackPage(tracks = tracks, hasMore = hasMore, total = total)
    }

    private fun albumFromCategoryJson(obj: JsonObject): ListenAlbum = ListenAlbum(
        id = obj.long("albumId"),
        title = obj.text("albumTitle"),
        cover = listenImageUrl(obj.text("albumCoverPath")),
        anchorName = obj.text("albumUserNickName"),
        anchorId = obj.long("anchorId"),
        playCount = obj.long("albumPlayCount"),
        trackCount = obj.long("albumTrackCount").toInt(),
        isPaid = obj.bool("isPaid"),
        isFinished = obj.bool("isFinished"),
        intro = obj.text("intro"),
    )

    private fun albumFromSearchJson(obj: JsonObject): ListenAlbum = ListenAlbum(
        id = obj.long("id"),
        title = obj.text("title").ifBlank { obj.text("custom_title") },
        cover = listenImageUrl(obj.text("cover_path")),
        anchorName = obj.text("nickname"),
        anchorId = obj.long("uid"),
        playCount = obj.long("play"),
        trackCount = obj.long("tracks").toInt(),
        isPaid = obj.bool("is_paid"),
        isFinished = obj.bool("is_finished"),
        intro = stripHtml(obj.text("intro")),
        categoryName = obj.text("category_title"),
        tags = obj.text("tags"),
    )

    private fun albumFromRankJson(obj: JsonObject): ListenAlbum = ListenAlbum(
        id = obj.long("id"),
        title = obj.text("albumTitle"),
        cover = listenImageUrl(obj.text("cover")),
        anchorName = obj.text("anchorName"),
        playCount = obj.long("playCount"),
        trackCount = obj.long("trackCount").toInt(),
        isPaid = obj.bool("isPaid"),
        intro = stripHtml(obj.text("description")),
        categoryName = obj.text("categoryTitle"),
        tags = obj.text("tagStr"),
    )


    fun parseAnchorAlbums(body: String, pageSize: Int): ListenAlbumPage {
        val data = rootObject(body).obj("data") ?: return ListenAlbumPage(emptyList(), false)
        val albums = data.objects("albumList").mapNotNull { item ->
            val id = item.long("id")
            if (id <= 0) return@mapNotNull null
            ListenAlbum(
                id = id,
                title = item.text("title"),
                cover = listenImageUrl(item.text("coverPath")),
                anchorName = item.text("anchorNickName"),
                anchorId = item.long("anchorUid"),
                playCount = item.long("playCount"),
                trackCount = item.int("trackCount", 0),
                isPaid = item.bool("isPaid"),
                isFinished = item.bool("isFinished"),
                intro = stripHtml(item.text("description")),
            )
        }.distinctBy { it.id }
        return ListenAlbumPage(
            albums = albums,
            hasMore = pageSize > 0 && albums.size >= pageSize,
            total = 0,
        )
    }

    fun parseHotWordAlbums(body: String): List<ListenAlbum> {
        val data = rootObject(body).obj("data") ?: return emptyList()
        return data.objects("hotWordAlbums").mapNotNull { item ->
            val id = item.long("id")
            if (id <= 0) return@mapNotNull null
            ListenAlbum(
                id = id,
                title = item.text("title"),
                cover = listenImageUrl(item.text("coverPath")),
                anchorName = item.text("nickname"),
                playCount = item.long("playCount"),
                trackCount = item.int("trackCount", 0),
                isPaid = item.bool("isPaid"),
                intro = stripHtml(item.text("intro")),
            )
        }.distinctBy { it.id }
    }

    /**
     * 喜马拉雅评论（`api.ximalaya.com/comments/track_comments`，参数/标准化参考 common.php）。
     * PHP `normalizeComment` 的图片 HTTPS、时间、嵌套 replies、主播回复在这里落到统一 CommentItem；
     * 旧的独立回复接口先不接，列表自带前几条回复即可展示。
     */
    /**
     * baseInfo 单个章节元数据（R-483）：trackInfo.title/nickname/coverLarge、albumInfo.title/albumId/coverLarge。
     * 听书没有歌词字段；本地文件补齐只用这些字段。
     */
    fun parseTrackMeta(body: String): ListenTrackMeta {
        val root = rootObject(body)
        val ti = root.obj("trackInfo")
            ?: error("喜马拉雅缺少 trackInfo")
        val ai = root.obj("albumInfo")
        val cover = sequenceOf(
            ti.text("coverLarge"),
            ti.text("coverMiddle"),
            ti.text("coverSmall"),
            ai?.text("coverLarge").orEmpty(),
        ).firstOrNull { it.isNotBlank() }.orEmpty()
        return ListenTrackMeta(
            id = ti.long("trackId").let { if (it > 0) it else ti.long("id") },
            title = ti.text("title"),
            artist = ti.text("nickname"),
            album = ai?.text("title").orEmpty(),
            albumId = ai?.long("albumId") ?: 0L,
            cover = listenImageUrl(cover),
        )
    }

    fun parseTrackComments(body: String): CommentResponse {
        val root = rootObject(body)
        val total = root.long("total_count").toInt()
        val comments = root.objects("comments").mapNotNull { comment ->
            val id = comment.long("id")
            if (id <= 0) return@mapNotNull null
            val replies = comment.objects("replies").mapNotNull { reply ->
                val rid = reply.long("id")
                if (rid <= 0) return@mapNotNull null
                RepliedComment(
                    content = decodeCommentHtml(reply.text("comment_content").ifBlank { reply.text("content") }),
                    user = CommentUser(
                        userId = reply.long("uid"),
                        nickname = reply.text("nickname"),
                        avatarUrl = listenImageUrl(reply.text("avatar_url").ifBlank { reply.text("smallHeader") }),
                    ),
                    beRepliedCommentId = id,
                    replyId = rid,
                )
            }
            val announcer = comment.text("announcer_reply_content").ifBlank {
                comment.text("announcerReplyContent")
            }
            val mergedReplies = if (announcer.isBlank()) replies else {
                replies + RepliedComment(
                    content = announcer,
                    user = CommentUser(nickname = "主播"),
                    beRepliedCommentId = id,
                )
            }
            CommentItem(
                commentId = id,
                content = decodeCommentHtml(comment.text("comment_content").ifBlank { comment.text("content") }),
                time = comment.long("comment_at"),
                likedCount = comment.long("favorite_count").toInt(),
                user = CommentUser(
                    userId = comment.long("uid"),
                    nickname = comment.text("nickname"),
                    avatarUrl = listenImageUrl(comment.text("avatar_url").ifBlank { comment.text("smallHeader") }),
                ),
                inlineReplies = mergedReplies.distinctBy { it.user?.nickname to it.content },
            )
        }
        return CommentResponse(
            code = 200,
            total = total,
            more = total > comments.size,
            comments = comments,
        )
    }

    fun parseTrackCommentTotal(body: String): Int =
        rootObject(body).long("total_count").toInt()

    private fun trackFromJson(obj: JsonObject): ListenTrack = ListenTrack(
        id = obj.long("trackId").let { if (it > 0) it else obj.long("id") },
        index = obj.int("index", 0),
        title = obj.text("title"),
        cover = listenImageUrl(obj.text("albumCoverPath")),
        durationSeconds = obj.long("duration").let { if (it > 0) it else obj.long("length") }.toInt(),
        playCount = obj.long("playCount"),
        isPaid = obj.bool("isPaid"),
        albumId = obj.long("albumId"),
        albumTitle = obj.text("albumTitle"),
        anchorName = obj.text("anchorName"),
        createdAt = obj.text("createDateFormat"),
        isVideo = obj.bool("isVideo"),
    )

    private fun decodeCommentHtml(raw: String): String {
        if (raw.isBlank() || !raw.contains('&')) return raw
        var text = raw
            .replace("&nbsp;", " ")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&amp;", "&")
        text = Regex("&#(\\d+);").replace(text) { m ->
            val code = m.groupValues[1].toIntOrNull()
            if (code != null && Character.isValidCodePoint(code)) String(Character.toChars(code)) else m.value
        }
        text = Regex("&#x([0-9a-fA-F]+);").replace(text) { m ->
            val code = m.groupValues[1].toIntOrNull(16)
            if (code != null && Character.isValidCodePoint(code)) String(Character.toChars(code)) else m.value
        }
        return text
    }

    private fun rootObject(body: String): JsonObject {
        val obj = json.parseToJsonElement(body) as? JsonObject
            ?: error("喜马拉雅返回格式异常")
        val ret = obj["ret"].str().toIntOrNull()
        if (ret != null && ret != 200 && ret != 0) {
            error(obj["msg"].str().ifBlank { "喜马拉雅接口失败（ret=$ret）" })
        }
        return obj
    }

    private fun JsonObject.obj(name: String): JsonObject? = this[name] as? JsonObject

    private fun JsonObject.objects(name: String): List<JsonObject> =
        (this[name] as? JsonArray)?.mapNotNull { it as? JsonObject } ?: emptyList()

    private fun JsonObject.text(name: String): String = this[name].str()

    private fun JsonObject.long(name: String): Long = this[name].long()

    private fun JsonObject.textList(name: String): String {
        val arr = this[name] as? JsonArray ?: return this[name].str()
        return arr.mapNotNull { it.str().takeIf { value -> value.isNotBlank() } }.joinToString(" / ")
    }

    private fun JsonElement?.str(): String {
        val p = this as? JsonPrimitive ?: return ""
        if (p is JsonNull) return ""
        return runCatching { p.content }.getOrNull().orEmpty()
    }

    private fun JsonElement?.long(): Long = str().let { value ->
        value.toLongOrNull() ?: value.toDoubleOrNull()?.toLong() ?: 0L
    }

    private fun JsonElement?.int(): Int = long().toInt()

    private fun JsonObject.int(name: String, default: Int): Int =
        this[name]?.str()?.toIntOrNull() ?: default

    private fun JsonObject.bool(name: String, default: Boolean = false): Boolean {
        val value = this[name]?.str()?.lowercase() ?: return default
        return when (value) {
            "true", "1" -> true
            "false", "0" -> false
            else -> default
        }
    }

    private fun stripHtml(raw: String): String {
        if (raw.isBlank()) return ""
        return raw.replace(Regex("<[^>]*>"), "")
            .replace("&nbsp;", " ")
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace(Regex("\\s+"), " ")
            .trim()
    }
}
