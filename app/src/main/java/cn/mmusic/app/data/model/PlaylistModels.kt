package cn.mmusic.app.data.model

import cn.mmusic.app.data.radio.RadioStation
import kotlinx.serialization.Serializable

@Serializable
data class PlaylistDetailResponse(val code: Int = 0, val playlist: PlaylistDetail? = null)

@Serializable
data class PlaylistDetail(
    val id: Long = 0,
    val name: String = "",
    val coverImgUrl: String? = null,
    val description: String? = null,
    val trackCount: Int = 0,
    val playCount: Long = 0,
    val commentCount: Int = 0,
    val subscribed: Boolean = false,
    val creator: Creator? = null,
)

@Serializable
data class Creator(val nickname: String? = null, val avatarUrl: String? = null)

@Serializable
data class TrackPageResponse(val code: Int = 0, val songs: List<Track> = emptyList())

@Serializable
data class Track(
    val id: Long = 0,
    val name: String = "",
    // 老接口（新歌速递/私人FM 等）用 artists/album/duration，新接口用 ar/al/dt
    @kotlinx.serialization.json.JsonNames("artists")
    val ar: List<ArtistRef> = emptyList(),
    @kotlinx.serialization.json.JsonNames("album")
    val al: AlbumRef? = null,
    @kotlinx.serialization.json.JsonNames("duration")
    val dt: Long = 0,
    val fee: Int = 0,
    /** 歌曲关联的 MV id；0 表示没有 MV */
    val mv: Long = 0,
    /** 本地文件 uri（在线歌曲为 null），播放队列等界面据此读文件内嵌封面（R-236） */
    val localUri: String? = null,
    /** FG-02：历史里的本地视频；点击最近播放时进入视频页 */
    val localVideo: Boolean = false,
    /** FG-02：本地视频文件名解析出的 id；只用于本地视频历史恢复 */
    val localVideoId: String? = null,
    /** 播放来源：网易（默认）或喜马拉雅听书（R-463）。旧历史/快照没有该字段时按网易处理。 */
    val source: String = SOURCE_NETEASE,
    /** 听书章节在专辑内的 1-based 序号（R-464：历史续播按页定位）；音乐为 0。 */
    val listenIndex: Int = 0,
    /** 全球电台（R-514）：仅 source=radio 时有值；不参与网易/听书解析与历史。 */
    val radioStation: RadioStation? = null,
    /** Z家（R-552）：仅 source=direct 时有值；播放核心直接使用该 URL，不查网易/听书接口。 */
    val directUrl: String? = null,
    /** 直链对应 MIME（可选，Media3 也可按后缀推断） */
    val mimeType: String? = null,
    /** Z家（R-580）：完整目录路径；续播时按同目录音频恢复队列。 */
    val directDirectory: String? = null,
) {
    val artistsText: String get() = ar.mapNotNull { it.name }.joinToString("/")
    val durationText: String
        get() {
            val totalSeconds = dt / 1000
            return "%d:%02d".format(totalSeconds / 60, totalSeconds % 60)
        }

    companion object {
        const val SOURCE_NETEASE = "netease"
        const val SOURCE_XIMALAYA = "ximalaya"
        const val SOURCE_RADIO = "radio"
        const val SOURCE_DIRECT = "direct"
    }
}

/** 喜马拉雅听书章节；播放核心用 source 区分，不能把它的数字 id 当网易 songId 解析。 */
val Track.isXimalaya: Boolean get() = source == Track.SOURCE_XIMALAYA

/** 网易音乐来源；音乐列表的「正在播放」指示/续播只能用这个来源的 id。 */
val Track.isNetease: Boolean get() = source == Track.SOURCE_NETEASE

/** 全球电台来源：播放地址/展示字段都在 radioStation，绝不当网易歌曲 id。 */
val Track.isRadio: Boolean get() = source == Track.SOURCE_RADIO && radioStation != null

/** Z家直链来源：地址在 directUrl，绝不当网易歌曲 id；id 只为队列对齐。 */
val Track.isDirect: Boolean get() = source == Track.SOURCE_DIRECT && !directUrl.isNullOrBlank()

@Serializable
data class AlbumRef(
    val id: Long = 0,
    val name: String? = null,
    @kotlinx.serialization.json.JsonNames("picUrl", "blurPicUrl")
    val picUrl: String? = null,
)
