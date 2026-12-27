package cn.mmusic.app.data.ximalaya.listen

import cn.mmusic.app.data.model.AlbumRef
import cn.mmusic.app.data.model.ArtistRef
import cn.mmusic.app.data.model.Track
import kotlinx.serialization.Serializable

data class ListenCategory(
    val id: Int,
    val name: String,
    val groupName: String = "",
    /** 喜马拉雅分类 code / pinyin（例如 youshengshu），用于首页「更多」定位分类。 */
    val code: String = "",
    /** 分类树排序；旧的推荐/榜单分类可能无此值。 */
    val order: Int = 0,
    /** 非空时该分类没有 category/albums 数据，改用 queryIndexTabContent 的模块内容。 */
    val indexModuleKey: String = "",
)

@Serializable
data class ListenAlbum(
    val id: Long,
    val title: String,
    val cover: String = "",
    val anchorName: String = "",
    val anchorId: Long = 0,
    val playCount: Long = 0,
    val trackCount: Int = 0,
    val isPaid: Boolean = false,
    val isFinished: Boolean = false,
    val intro: String = "",
    val categoryName: String = "",
    val tags: String = "",
)


/** 分类页元数据筛选组（是否付费/会员畅听等；m.ximalaya.com queryCategoryPage）。 */
data class ListenCategoryMetaGroup(
    val id: Int,
    val name: String = "",
    val displayName: String = "",
    val values: List<ListenCategoryMetaValue> = emptyList(),
)

data class ListenCategoryMetaValue(
    val id: Int,
    val name: String = "",
    val displayName: String = "",
)

/** 听书起始页轮播项（m.ximalaya.com 首页 mbanner）。 */
data class ListenHomeBanner(
    val title: String,
    val image: String,
    val albumId: Long = 0,
    val externalUrl: String = "",
)

/** 听书起始页推荐卡片：标题 + 横排专辑（m.ximalaya.com getRecommend）。 */
data class ListenHomeCard(
    val title: String,
    val albums: List<ListenAlbum> = emptyList(),
    val moreUrl: String = "",
    val categoryId: Int = 0,
    val categoryCode: String = "",
)

/** 听书起始页榜单/新人等区块（queryIndexTabContent / 分类专辑）。 */
data class ListenHomeSection(
    val title: String,
    val albums: List<ListenAlbum> = emptyList(),
    val categoryCode: String = "",
    val moreLink: String = "",
)

data class ListenAlbumPage(
    val albums: List<ListenAlbum>,
    val hasMore: Boolean,
    val total: Int = 0,
)

data class ListenTrack(
    val id: Long,
    val index: Int = 0,
    val title: String = "",
    val cover: String = "",
    val durationSeconds: Int = 0,
    val playCount: Long = 0,
    val isPaid: Boolean = false,
    val albumId: Long = 0,
    val albumTitle: String = "",
    val anchorName: String = "",
    val createdAt: String = "",
    val isVideo: Boolean = false,
)

/** 单个章节的基础元数据（本地听书文件缺失 tag/封面时按来源回写；R-483）。 */
data class ListenTrackMeta(
    val id: Long,
    val title: String = "",
    val artist: String = "",
    val album: String = "",
    val albumId: Long = 0,
    val cover: String = "",
)

data class ListenTrackPage(
    val tracks: List<ListenTrack>,
    val hasMore: Boolean,
    val total: Int = 0,
)

data class ListenAlbumDetail(
    val id: Long,
    val title: String,
    val cover: String = "",
    val anchorId: Long = 0,
    val anchorName: String = "",
    val categoryName: String = "",
    val intro: String = "",
    val tags: String = "",
    val playCount: Long = 0,
    val subscribeCount: Long = 0,
    val trackCount: Int = 0,
    val isPaid: Boolean = false,
    val isFinished: Boolean = false,
    val updateDate: String = "",
)

data class ListenRankTabGroup(
    val id: Int,
    val name: String,
    val items: List<ListenRankTabItem> = emptyList(),
)

data class ListenRankTabItem(
    val id: Int,
    val name: String,
    val rankingId: Int,
)

data class ListenRankAlbums(
    val title: String = "",
    val subtitle: String = "",
    val albums: List<ListenAlbum> = emptyList(),
)

data class ListenChannelGroup(
    val id: Int,
    val name: String,
    val channelCount: Int = 0,
)

data class ListenChannel(
    val id: Int,
    val name: String,
    val metadataValueId: Int,
    val cover: String = "",
    val trackCount: Long = 0,
)


/**
 * 把听书章节转成音频核心的 Track（R-463）。只填公共字段：id/名称/主播/专辑/封面/时长/来源；
 * 地址由 Playback 按 source= ximalaya 走 baseInfo 解析，不能复用网易 /song/url。
 */
fun ListenTrack.toPlayableTrack(
    albumId: Long = 0L,
    albumTitle: String = "",
    anchorName: String = "",
    cover: String = "",
): Track {
    val resolvedAlbumId = albumId.takeIf { it > 0 } ?: this.albumId
    val resolvedAlbumTitle = albumTitle.ifBlank { this.albumTitle }
    val resolvedAnchor = anchorName.ifBlank { this.anchorName }
    val resolvedCover = cover.ifBlank { this.cover }
    return Track(
        id = id,
        name = title.ifBlank { "第 ${index.coerceAtLeast(1)} 集" },
        ar = resolvedAnchor.takeIf { it.isNotBlank() }?.let { listOf(ArtistRef(name = it)) }.orEmpty(),
        al = AlbumRef(
            id = resolvedAlbumId,
            name = resolvedAlbumTitle.takeIf { it.isNotBlank() },
            picUrl = resolvedCover.takeIf { it.isNotBlank() },
        ),
        dt = durationSeconds.coerceAtLeast(0) * 1000L,
        source = Track.SOURCE_XIMALAYA,
        listenIndex = index,
    )
}

/** 喜马拉雅封面地址有时是协议相对 //、相对路径或无域名的 storages/...，统一补全。 */
fun listenImageUrl(raw: String?): String {
    val value = raw?.trim().orEmpty()
    if (value.isEmpty()) return ""
    val normalized = when {
        value.startsWith("http://", ignoreCase = true) -> "https://" + value.substring(7)
        value.startsWith("https://", ignoreCase = true) -> value
        value.startsWith("//") -> "https:$value"
        value.startsWith("/") -> "https://imagev2.xmcdn.com$value"
        else -> "https://imagev2.xmcdn.com/$value"
    }
    return normalized
}
