package cn.mmusic.app.data.model

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonNames

@Serializable
data class BannerResponse(val code: Int = 0, val banners: List<BannerItem> = emptyList())

@Serializable
data class BannerItem(
    val imageUrl: String? = null,
    val typeTitle: String? = null,
    val url: String? = null,
    val targetId: Long = 0,
    val targetType: Int = 0,
)

@Serializable
data class PersonalizedResponse(val code: Int = 0, val result: List<CardItem> = emptyList())

@Serializable
data class NewsongResponse(val code: Int = 0, val result: List<NewsongItem> = emptyList())

@Serializable
data class NewsongItem(val id: Long = 0, val name: String = "", val picUrl: String? = null, val song: Track? = null)

/** 歌单/电台等通用卡片 */
@Serializable
data class CardItem(
    val id: Long = 0,
    val name: String = "",
    @OptIn(ExperimentalSerializationApi::class)
    @JsonNames("coverImgUrl", "cover")
    val picUrl: String? = null,
    val playCount: Long = 0,
    val trackCount: Int = 0,
    val copywriter: String? = null,
)

// ---------- 歌星 ----------

@Serializable
data class ArtistListResponse(
    val code: Int = 0,
    val artists: List<ArtistSummary> = emptyList(),
    val more: Boolean = false,
)

@Serializable
data class ArtistSummary(
    val id: Long = 0,
    val name: String = "",
    val picUrl: String? = null,
    val albumSize: Int = 0,
    val musicSize: Int = 0,
)

@Serializable
data class ArtistDetailResponse(val code: Int = 0, val data: ArtistDetailData? = null)

@Serializable
data class ArtistDetailData(val artist: ArtistDetailInfo? = null)

@Serializable
data class ArtistDetailInfo(
    val id: Long = 0,
    val name: String = "",
    val cover: String? = null,
    val avatar: String? = null,
    val briefDesc: String? = null,
    val musicSize: Int = 0,
    val albumSize: Int = 0,
)

@Serializable
data class ArtistTopSongsResponse(val code: Int = 0, val songs: List<Track> = emptyList())

// ---------- 曲风 / 分类 ----------

@Serializable
data class CatListResponse(
    val code: Int = 0,
    val sub: List<CatItem> = emptyList(),
    val categories: Map<String, String> = emptyMap(),
)

@Serializable
data class CatItem(val name: String = "", val category: Int = 0, val resourceCount: Int = 0)

@Serializable
data class TopPlaylistResponse(
    val code: Int = 0,
    val playlists: List<CardItem> = emptyList(),
    val more: Boolean = false,
    val total: Int = 0,
    val lasttime: Long = 0,
    val cat: String? = null,
)

// ---------- MV ----------

@Serializable
data class MvListResponse(val code: Int = 0, val data: List<MvItem> = emptyList(), val hasMore: Boolean = false)

@Serializable
data class MvItem(
    val id: Long = 0,
    val name: String = "",
    val cover: String? = null,
    val artistName: String? = null,
    val playCount: Long = 0,
    val duration: Long = 0,
    /** 视频(video)播放：vid 为字符串，使用 /video/url 解析 */
    val vid: String? = null,
    val isVideo: Boolean = false,
    /** Z家（R-552）：视频直链来源；非空时播放核心不再查网易 MV。 */
    val directUrl: String? = null,
    /** Z家（R-580）：完整目录路径；续播时按同目录视频恢复队列。 */
    val directDirectory: String? = null,
)

// ---------- 评论 ----------

@Serializable
data class CommentResponse(
    val code: Int = 0,
    val total: Int = 0,
    val more: Boolean = false,
    val hotComments: List<CommentItem> = emptyList(),
    val comments: List<CommentItem> = emptyList(),
)

@Serializable
data class CommentItem(
    val commentId: Long = 0,
    val content: String? = null,
    val time: Long = 0,
    val likedCount: Int = 0,
    val user: CommentUser? = null,
    val beReplied: List<RepliedComment> = emptyList(),
    /** 随父评论内联返回的回复（喜马拉雅）；不参与网易的独立回复分组 */
    val inlineReplies: List<RepliedComment> = emptyList(),
    /** 语音评论：resourceType=1014 时 url 指向评论音频 */
    val contentResource: CommentResource? = null,
)

@Serializable
data class CommentResource(
    val resourceId: String? = null,
    val resourceType: Int = 0,
    val url: String? = null,
    val duration: Long = 0,
    val coverUrl: String? = null,
)

@Serializable
data class CommentUser(val userId: Long = 0, val nickname: String? = null, val avatarUrl: String? = null)

@Serializable
data class RepliedComment(
    val content: String? = null,
    val user: CommentUser? = null,
    /** 被回复评论的 id，用来把回复挂到父评论下面 */
    val beRepliedCommentId: Long = 0,
    /** 回复自身的 id（喜马拉雅长按删除回复用）；0 表示没有可删除的独立条目 */
    val replyId: Long = 0,
    val contentResource: CommentResource? = null,
)

// ---------- 免费听权益 ----------

@Serializable
data class CheckTokenResponse(val code: Int = 0, val token: String? = null)

@Serializable
data class AdResponse(val code: Int = 0, val message: String? = null, val extra: AdExtra? = null)

@Serializable
data class AdExtra(val reqId: String? = null)

@Serializable
data class RightsResponse(val code: Int = 0, val message: String? = null, val data: RightsData? = null)

@Serializable
data class RightsData(
    val title: String? = null,
    val vipInfoContent: String? = null,
    val status: String? = null,
    val rightsEndTime: Long = 0,
    val rightsCoverToday: Boolean = false,
    val rightsRemainingTime: Long = 0,
    val rightsUpperLimit: Boolean = false,
    /** 服务端给的"再领"卡片：金额/单位/按钮文案 */
    val cardContent: RightsCardContent? = null,
)

@Serializable
data class RightsCardContent(
    val amount: Int = 0,
    val unit: String? = null,
    val actionTitle: String? = null,
    val cardTopLeftTitle: String? = null,
    val cardTopRightDesc: String? = null,
)

@Serializable
data class SimpleCodeResponse(val code: Int = 0, val message: String? = null, val msg: String? = null)

/** 歌手详细介绍（/artist/desc） */
@kotlinx.serialization.Serializable
data class ArtistDescSection(val ti: String = "", val txt: String = "")

@kotlinx.serialization.Serializable
data class ArtistDescResponse(
    val code: Int = 0,
    val briefDesc: String = "",
    val introduction: List<ArtistDescSection> = emptyList(),
)

/** Z家直链视频：播放核心直接使用 directUrl，不把它当网易 MV id。 */
val MvItem.isDirect: Boolean get() = !directUrl.isNullOrBlank()
