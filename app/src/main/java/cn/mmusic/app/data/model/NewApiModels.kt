package cn.mmusic.app.data.model

import kotlinx.serialization.Serializable

/**
 * 2026-12-07 版 API 文档新增接口的数据结构（实测字段见 REQUIREMENTS.md「API 文档更新」）。
 */

@Serializable
data class BannerV3Response(val code: Int = 0, val banners: List<BannerV3> = emptyList())

/** /banner/v3 的字段名和旧 /banner 不同：图片叫 pic，且没有 title */
@Serializable
data class BannerV3(
    val pic: String? = null,
    val typeTitle: String? = null,
    val url: String? = null,
    val targetId: Long = 0,
    val targetType: Int = 0,
) {
    fun toBannerItem(): BannerItem = BannerItem(
        imageUrl = pic,
        typeTitle = typeTitle,
        url = url,
        targetId = targetId,
        targetType = targetType,
    )
}

@Serializable
data class DailySongsResponse(val code: Int = 0, val data: DailySongsData? = null)

@Serializable
data class DailySongsData(val dailySongs: List<Track> = emptyList())

@Serializable
data class SuggestResponse(val code: Int = 0, val data: SuggestData = SuggestData())

@Serializable
data class SuggestData(
    val recTitle: String? = null,
    val suggests: List<SuggestItem> = emptyList(),
)

@Serializable
data class SuggestItem(val keyword: String = "")

@Serializable
data class LyricSearchResponse(val code: Int = 0, val data: LyricSearchData = LyricSearchData())

@Serializable
data class LyricSearchData(
    val resources: List<LyricResource> = emptyList(),
    val totalCount: Int = 0,
)

@Serializable
data class LyricResource(
    val song: LyricSong? = null,
    val matchedLyric: String? = null,
    val highlightText: String? = null,
)

/** /search/lyric 里的 song 用的是 ar/al/dt（和 Track 一致），跟 /search 的 artists/album 不同 */
@Serializable
data class LyricSong(
    val id: Long = 0,
    val name: String = "",
    val ar: List<ArtistRef> = emptyList(),
    val al: AlbumRef? = null,
    val dt: Long = 0,
) {
    fun toSearchSong(): SearchSong = SearchSong(
        id = id,
        name = name,
        artists = ar,
        album = al,
        duration = dt,
    )
}

@Serializable
data class SongSearchPageResponse(val code: Int = 0, val data: SongSearchPageData = SongSearchPageData())

/** /search/song/list/page：resources[].baseInfo.simpleSongData 就是标准歌曲对象（带 picUrl） */
@Serializable
data class SongSearchPageData(
    val resources: List<SongSearchResource> = emptyList(),
    val totalCount: Int = 0,
    val hasMore: Boolean = false,
)

@Serializable
data class SongSearchResource(val baseInfo: SongSearchBaseInfo = SongSearchBaseInfo())

@Serializable
data class SongSearchBaseInfo(val simpleSongData: Track? = null)
