package cn.mmusic.app.data.model

import kotlinx.serialization.Serializable

@Serializable
data class SearchResponse(val code: Int = 0, val result: SearchResult? = null)

@Serializable
data class SearchResult(
    val songs: List<SearchSong> = emptyList(),
    val songCount: Int = 0,
    val hasMore: Boolean = false,
)

/** 注意：/search 返回的是旧字段名 artists / album / duration，不是 ar / al / dt */
@Serializable
data class SearchSong(
    val id: Long = 0,
    val name: String = "",
    val artists: List<ArtistRef> = emptyList(),
    val album: AlbumRef? = null,
    val duration: Long = 0,
    val mvid: Long = 0,
)

fun cn.mmusic.app.data.model.Track.toSearchSong(): SearchSong = SearchSong(
    id = id,
    name = name,
    artists = ar,
    album = al,
    duration = dt,
)

fun SearchSong.toTrack(): Track = Track(
    id = id,
    name = name,
    ar = artists,
    al = album,
    dt = duration,
)
