package cn.mmusic.app.data.ximalaya.listen

import android.content.Context
import android.content.SharedPreferences
import cn.mmusic.app.data.model.Track
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * 听书收藏（R-464）：按旧 web2app「收藏夹」的粒度收藏专辑，本地保存、不依赖服务器。
 * 写入 SharedPreferences；与网易喜欢/歌单完全独立。
 */
object ListenFavoritesStore {
    private const val PREFS = "mmusic_listen_favorites"
    private const val KEY = "albums"
    private var prefs: SharedPreferences? = null
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val _albums = MutableStateFlow<List<ListenAlbum>>(emptyList())
    val albums: StateFlow<List<ListenAlbum>> = _albums

    fun init(context: Context) {
        if (prefs != null) return
        val p = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        prefs = p
        _albums.value = decode(p.getString(KEY, null))
    }

    /** 返回 true 表示现在已收藏，false 表示已取消。 */
    fun toggle(context: Context, album: ListenAlbum): Boolean {
        init(context)
        if (album.id <= 0) return false
        val current = _albums.value
        val exists = current.any { it.id == album.id }
        val updated = if (exists) {
            current.filterNot { it.id == album.id }
        } else {
            listOf(album) + current.filterNot { it.id == album.id }
        }
        _albums.value = updated
        prefs?.edit()?.putString(KEY, json.encodeToString(updated))?.apply()
        return !exists
    }

    fun isFavorite(albumId: Long): Boolean = _albums.value.any { it.id == albumId }

    fun clear(context: Context) {
        init(context)
        _albums.value = emptyList()
        prefs?.edit()?.remove(KEY)?.apply()
    }

    private fun decode(raw: String?): List<ListenAlbum> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            json.decodeFromString<List<ListenAlbum>>(raw)
        }.getOrDefault(emptyList()).filter { it.id > 0 }.distinctBy { it.id }
    }
}

/** 专辑详情 → 收藏项（只保留收藏列表/卡片需要的字段）。 */
fun ListenAlbumDetail.toListenAlbum(): ListenAlbum = ListenAlbum(
    id = id,
    title = title,
    cover = cover,
    anchorName = anchorName,
    anchorId = anchorId,
    playCount = playCount,
    trackCount = trackCount,
    isPaid = isPaid,
    isFinished = isFinished,
    intro = intro,
    categoryName = categoryName,
    tags = tags,
)

/** 当前播放的听书章节 → 所属专辑收藏项。 */
fun Track.toListenFavoriteAlbum(): ListenAlbum? {
    val albumId = al?.id ?: 0L
    if (albumId <= 0) return null
    return ListenAlbum(
        id = albumId,
        title = al?.name.orEmpty(),
        cover = al?.picUrl.orEmpty(),
        anchorName = artistsText,
    )
}
