package cn.mmusic.app.ui

/** 全局路由。底部 5 个 Tab 是根路由，其余是二级页。 */
sealed interface Route {
    data object Home : Route
    data object Mv : Route
    data object Listen : Route
    data class ListenAlbum(val id: Long) : Route
    data class ListenChannelAlbums(val metadataValueId: Int, val name: String) : Route
    data object ListenCategory : Route
    data class ListenCategoryAt(val categoryId: Int = 0, val categoryCode: String = "") : Route
    data object ListenNewAlbums : Route
    data object ListenChannels : Route
    data object ListenSearch : Route
    data object ListenRank : Route
    data object ListenLibrary : Route
    data class ListenComments(val trackId: Long) : Route
    data class ListenAnchor(val uid: Long, val name: String) : Route
    data object GlobalRadio : Route
    data object GlobalRadioSearch : Route
    data object GlobalRadioFavorites : Route
    data object GlobalRadioHistory : Route
    data object GlobalRadioSettings : Route
    data class GlobalRadioStation(val station: cn.mmusic.app.data.radio.RadioStation) : Route
    data object Discover : Route
    /** Z家目录内媒体页；autoPlay=true 时加载后直接播放首条（R-552）。 */
    data class ZJiaAlbum(
        val path: String,
        val title: String = path.substringAfterLast('/'),
        val count: Int = 0,
        val autoPlay: Boolean = false,
    ) : Route
    data object ZJiaSearch : Route
    data object ZJiaTree : Route
    data object ZJiaHistory : Route
    data object ZJiaFavorites : Route
    data class ZJiaComments(val mediaKey: String) : Route
    data object Search : Route
    data object Movie : Route
    data class MoviePlayer(
        val item: cn.mmusic.app.data.movie.MovieItem,
        val startEpisode: Int = 0,
        val startPositionMs: Long = -1L,
        /** R-581：非空时用影视播放器承载 Z家目录视频（不查 Maccms 详情/收藏/弹幕）。 */
        val zjia: cn.mmusic.app.data.zjia.ZJiaMovieSeed? = null,
    ) : Route
    data object MovieHistory : Route
    data class MovieComments(val vodId: Long) : Route
    data class MovieCategory(val parentId: Int) : Route
    data object MovieSearch : Route
    data class MovieActor(val name: String) : Route
    data object MovieFavorites : Route
    data object MovieActors : Route
    data object Mine : Route

    data class Playlist(val id: Long) : Route
    data object Player : Route
    data object ArtistList : Route
    data class Artist(val id: Long) : Route
    data object GenreList : Route
    data class GenrePlaylists(val cat: String, val title: String) : Route
    data object HighQuality : Route
    data object PlaylistCategory : Route
    data object Toplist : Route
    data class Comments(val id: Long, val type: Int = 0) : Route
    data object FreeListen : Route
    data object LocalMedia : Route
    data object Downloads : Route
    data object Radio : Route
    data class RadioDetail(val rid: Long) : Route
    data class RadioCategory(val cateId: Int, val title: String) : Route
    data object RadioRanking : Route
    data class RadioSubscribers(val rid: Long) : Route
    data class RadioUser(val uid: Long, val name: String) : Route
    data class WebView(val url: String, val title: String = "") : Route
    data object Podcast : Route
    data class PodcastCategory(val id: Long, val name: String) : Route
    data object History : Route
    data object Liked : Route
    data object NewSongs : Route
    data class Wiki(val songId: Long, val title: String? = null) : Route
    data class SheetPreview(val sheetId: Long, val title: String? = null) : Route
    // 独家放送（R-170）
    data object PrivateContent : Route
    // API 服务器配置（R-184）
    data object ApiConfig : Route
    data object PlaybackConfig : Route
    // 首页「甄选歌单 → 更多」（R-190）
    data object DiscoverPlaylists : Route
    data class VideoPlay(val id: Long, val title: String, val coverUrl: String? = null) : Route
    // 专辑（R-171）；autoPlay=true 时进页面直接播整张专辑
    data class Album(val id: Long, val autoPlay: Boolean = false) : Route
    // 歌手 MV（抖音式竖滑）：起始位置 = 列表下标（R-172）
    data class ArtistMv(val artistId: Long, val startIndex: Int = 0) : Route
    data class UserProfile(val uid: Long) : Route
    data class Collection(val kind: String, val title: String) : Route
    data class Extras(val kind: String, val title: String) : Route
    data object MvAll : Route
    // R-219：首页「相关推荐 → 更多」
    data object Recommend : Route
    // R-220：排行榜新增 MV 排行 / 歌手榜
    data object MvToplist : Route
    data object ArtistToplist : Route
    data class DigitalAlbum(val id: Long, val title: String) : Route
    data class VideoGroup(val id: Long, val title: String) : Route
    data class MvDetail(
        val id: Long,
        val name: String,
        val cover: String?,
        val artist: String?,
        val items: List<cn.mmusic.app.data.model.MvItem> = emptyList(),
        val index: Int = 0,
        /** Z家视频续播（R-557）；0 = 从头播放。 */
        val startPositionMs: Long = 0L,
    ) : Route
}

/** 页面所属模块（R-434）：模块隔离的单一判据。 */
enum class AppModule { MUSIC, MOVIE, MINE, ZJIA, OTHER }

/**
 * R-434：每个页面属于哪个模块。常驻 UI（音乐迷你播放条等）只能出现在其所属模块的页面里。
 *
 * 这里用穷尽的 when（Route 是 sealed，新增路由不写模块会编译失败），
 * 不再用「isMovieModule」这种只排一个模块的临时布尔——「我的」就是因此被漏掉的。
 * 页面内容归模块：我的里的本地音乐/播放记录/歌单等音乐内容页仍是 MUSIC；
 * 我的主页、设置、账号页是 MINE。
 */
val Route.module: AppModule
    get() = when (this) {
        is Route.Movie, is Route.MoviePlayer, is Route.MovieHistory, is Route.MovieComments, is Route.MovieCategory,
        is Route.MovieSearch, is Route.MovieActor, is Route.MovieFavorites, is Route.MovieActors -> AppModule.MOVIE
        is Route.Mine, is Route.PlaybackConfig, is Route.ApiConfig -> AppModule.MINE
        is Route.Listen, is Route.ListenAlbum, is Route.ListenChannelAlbums, is Route.ListenCategory,
        is Route.ListenCategoryAt, is Route.ListenNewAlbums,
        is Route.ListenChannels, is Route.ListenSearch, is Route.ListenRank, is Route.ListenLibrary,
        is Route.ListenComments, is Route.ListenAnchor,
        is Route.GlobalRadio, is Route.GlobalRadioSearch, is Route.GlobalRadioFavorites,
        is Route.GlobalRadioHistory, is Route.GlobalRadioSettings, is Route.GlobalRadioStation -> AppModule.OTHER
        is Route.Discover, is Route.ZJiaSearch, is Route.ZJiaTree, is Route.ZJiaAlbum, is Route.ZJiaHistory,
        is Route.ZJiaFavorites, is Route.ZJiaComments -> AppModule.ZJIA
        is Route.Home, is Route.Mv, is Route.Search, is Route.Playlist, is Route.Player,
        is Route.ArtistList, is Route.Artist, is Route.GenreList, is Route.GenrePlaylists,
        is Route.HighQuality, is Route.PlaylistCategory, is Route.Toplist, is Route.Comments,
        is Route.FreeListen, is Route.LocalMedia, is Route.Downloads, is Route.Radio,
        is Route.RadioDetail, is Route.RadioCategory, is Route.RadioRanking, is Route.RadioSubscribers,
        is Route.RadioUser, is Route.WebView, is Route.Podcast, is Route.PodcastCategory,
        is Route.History, is Route.Liked, is Route.NewSongs, is Route.Wiki, is Route.SheetPreview,
        is Route.PrivateContent, is Route.DiscoverPlaylists, is Route.VideoPlay, is Route.Album,
        is Route.ArtistMv, is Route.UserProfile, is Route.Collection, is Route.Extras, is Route.MvAll,
        is Route.Recommend, is Route.MvToplist, is Route.ArtistToplist, is Route.DigitalAlbum,
        is Route.VideoGroup, is Route.MvDetail -> AppModule.MUSIC
    }

/** 是否是一级 Tab（决定是否显示底栏） */
fun Route.isTab(): Boolean = this is Route.Home || this is Route.Listen ||
    this is Route.Discover || this is Route.Movie || this is Route.Mine

/** 听书模块页面（含听书播放页、搜索/排行/频道/专辑）；用于听书迷你条的模块隔离。 */
val Route.isListenScreen: Boolean
    get() = this is Route.Listen || this is Route.ListenAlbum ||
        this is Route.ListenChannelAlbums || this is Route.ListenCategory ||
        this is Route.ListenCategoryAt || this is Route.ListenNewAlbums ||
        this is Route.ListenChannels || this is Route.ListenSearch ||
        this is Route.ListenRank || this is Route.ListenLibrary || this is Route.ListenComments ||
        this is Route.ListenAnchor || this is Route.GlobalRadio || this is Route.GlobalRadioSearch ||
        this is Route.GlobalRadioFavorites || this is Route.GlobalRadioHistory ||
        this is Route.GlobalRadioSettings || this is Route.GlobalRadioStation

/** 所有 MV/视频播放页：统一走 MvPagerScreen，统一隐藏底部小播放条/底栏。 */
val Route.isImmersiveMvPlayer: Boolean
    get() = this is Route.Mv || this is Route.MvDetail ||
        this is Route.VideoPlay || this is Route.ArtistMv || this is Route.MoviePlayer
