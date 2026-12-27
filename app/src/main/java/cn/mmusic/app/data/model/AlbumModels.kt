package cn.mmusic.app.data.model

import kotlinx.serialization.Serializable

/** 歌手 MV（/artist/mv） */
@Serializable
data class ArtistMvItem(
    val id: Long = 0,
    val name: String = "",
    val imgurl16v9: String = "",
    val imgurl: String = "",
    val playCount: Long = 0,
    val duration: Long = 0,
)

@Serializable
data class ArtistMvResponse(
    val code: Int = 0,
    val mvs: List<ArtistMvItem> = emptyList(),
    val hasMore: Boolean = false,
)

/** 歌手专辑（/artist/album） */
@Serializable
data class ArtistAlbumItem(
    val id: Long = 0,
    val name: String = "",
    val picUrl: String = "",
    val publishTime: Long = 0,
    val size: Int = 0,
)

@Serializable
data class ArtistAlbumResponse(
    val code: Int = 0,
    val hotAlbums: List<ArtistAlbumItem> = emptyList(),
    val more: Boolean = false,
)

/** 专辑详情（/album） */
@Serializable
data class AlbumDetail(
    val id: Long = 0,
    val name: String = "",
    val picUrl: String = "",
    val artist: ArtistRef? = null,
    val publishTime: Long = 0,
    val description: String = "",
    val size: Int = 0,
    val company: String? = null,
)

@Serializable
data class AlbumDetailResponse(
    val code: Int = 0,
    val album: AlbumDetail? = null,
    val songs: List<Track> = emptyList(),
)
