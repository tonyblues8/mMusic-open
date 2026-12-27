package cn.mmusic.app.data.zjia

import android.content.Context
import android.content.SharedPreferences
import cn.mmusic.app.data.model.MvItem
import cn.mmusic.app.data.model.Track
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * R-591：Z家 音频/视频条目本机收藏。
 * 与播放历史分开存；收藏不记播放进度，点击收藏列表走统一续播入口从头播放。
 */
@Serializable
data class ZJiaFavoriteEntry(
    val kind: ZJiaHistoryKind = ZJiaHistoryKind.AUDIO,
    val url: String = "",
    val title: String = "",
    val coverUrl: String? = null,
    val folder: String? = null,
    val directory: String? = null,
    val mimeType: String? = null,
    val addedAt: Long = 0L,
) {
    val isVideo: Boolean get() = kind == ZJiaHistoryKind.VIDEO

    /** 复用历史播放入口：从收藏点进从头播，并尽量恢复同目录队列（R-580）。 */
    fun toHistoryEntry(): ZJiaHistoryEntry = ZJiaHistoryEntry(
        kind = kind,
        url = url,
        title = title,
        coverUrl = coverUrl,
        folder = folder,
        directory = directory,
        mimeType = mimeType,
        positionMs = 0L,
        durationMs = 0L,
        updatedAt = addedAt,
    )

    companion object {
        fun fromAudio(track: Track): ZJiaFavoriteEntry? =
            ZJiaHistoryEntry.fromAudio(track, 0L, 0L)?.let { fromHistoryEntry(it) }

        fun fromVideo(item: MvItem): ZJiaFavoriteEntry? =
            ZJiaHistoryEntry.fromVideo(item, 0L, 0L)?.let { fromHistoryEntry(it) }

        fun fromHistoryEntry(entry: ZJiaHistoryEntry): ZJiaFavoriteEntry = ZJiaFavoriteEntry(
            kind = entry.kind,
            url = entry.url,
            title = entry.title,
            coverUrl = entry.coverUrl,
            folder = entry.folder,
            directory = entry.directory,
            mimeType = entry.mimeType,
        )
    }
}

/** Z家 收藏本机存储（SharedPreferences + JSON）；最多 200 条，按收藏时间倒序。 */
object ZJiaFavoriteStore {
    private const val PREF = "mmusic_zjia_favorites"
    private const val KEY = "entries_v1"
    const val MAX = 200

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val _favorites = MutableStateFlow<List<ZJiaFavoriteEntry>>(emptyList())
    val favorites: StateFlow<List<ZJiaFavoriteEntry>> = _favorites

    private fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREF, Context.MODE_PRIVATE)

    fun init(context: Context) {
        _favorites.value = load(context)
    }

    fun load(context: Context): List<ZJiaFavoriteEntry> {
        val raw = prefs(context).getString(KEY, null) ?: return emptyList()
        return runCatching { json.decodeFromString<List<ZJiaFavoriteEntry>>(raw) }
            .getOrDefault(emptyList())
            .sortedByDescending { it.addedAt }
    }

    fun isFavorite(context: Context, entry: ZJiaFavoriteEntry): Boolean =
        load(context).any { it.kind == entry.kind && it.url == entry.url }

    /** @return true = 已收藏，false = 已取消收藏 */
    fun toggle(
        context: Context,
        entry: ZJiaFavoriteEntry,
        now: Long = System.currentTimeMillis(),
    ): Boolean {
        if (entry.url.isBlank()) return false
        val (next, added) = toggleList(load(context), entry, MAX, now)
        save(context, next)
        return added
    }

    fun remove(context: Context, entry: ZJiaFavoriteEntry) {
        val next = load(context).filterNot { it.kind == entry.kind && it.url == entry.url }
        save(context, next)
    }

    private fun save(context: Context, entries: List<ZJiaFavoriteEntry>) {
        prefs(context).edit().putString(KEY, json.encodeToString(entries)).apply()
        _favorites.value = entries
    }

    /** 纯逻辑：同 kind+url 再去重熄灭，否则置顶并设收藏时间；最多 MAX 条。 */
    internal fun toggleList(
        current: List<ZJiaFavoriteEntry>,
        entry: ZJiaFavoriteEntry,
        max: Int = MAX,
        now: Long = entry.addedAt,
    ): Pair<List<ZJiaFavoriteEntry>, Boolean> {
        val rest = current.filterNot { it.kind == entry.kind && it.url == entry.url }
        if (rest.size != current.size) return rest to false
        val next = (listOf(entry.copy(addedAt = now)) + rest).take(max.coerceAtLeast(0))
        return next to true
    }
}
