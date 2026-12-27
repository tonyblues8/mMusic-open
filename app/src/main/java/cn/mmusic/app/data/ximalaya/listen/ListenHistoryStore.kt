package cn.mmusic.app.data.ximalaya.listen

import android.content.Context
import android.content.SharedPreferences
import cn.mmusic.app.data.model.Track
import cn.mmusic.app.data.model.isXimalaya
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
data class ListenHistoryEntry(
    val trackId: Long,
    val trackIndex: Int = 0,
    val title: String = "",
    val albumId: Long = 0,
    val albumTitle: String = "",
    val cover: String = "",
    val anchorName: String = "",
    val positionMs: Long = 0,
    val durationMs: Long = 0,
    val updatedAt: Long = 0,
)

/**
 * 听书历史/续播（R-464）：只保存本地，最多 100 条章节。
 * - recordStart：章节开始播放（换章）时把章节置顶，保留该章上次进度；
 * - savePosition：播放中/暂停时写进度（复用音乐 5 秒快照节拍）；
 * - resumePosition：距结尾 5 秒内视为已听完，下次从 0 开始。
 * 与音乐 PlayHistory / PlaybackSnapshot 完全分离。
 */
object ListenHistoryStore {
    private const val PREFS = "mmusic_listen_history"
    private const val KEY = "entries"
    private const val MAX = 100
    private var prefs: SharedPreferences? = null
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val _entries = MutableStateFlow<List<ListenHistoryEntry>>(emptyList())
    val entries: StateFlow<List<ListenHistoryEntry>> = _entries

    fun init(context: Context) {
        if (prefs != null) return
        val p = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        prefs = p
        _entries.value = decode(p.getString(KEY, null))
    }

    fun recordStart(track: Track) {
        if (!track.isXimalaya || track.id <= 0) return
        val current = _entries.value
        val existing = current.firstOrNull { it.trackId == track.id }
        val entry = ListenHistoryEntry(
            trackId = track.id,
            trackIndex = track.listenIndex.takeIf { it > 0 } ?: existing?.trackIndex ?: 0,
            title = track.name.ifBlank { existing?.title.orEmpty() },
            albumId = track.al?.id?.takeIf { it > 0 } ?: existing?.albumId ?: 0,
            albumTitle = track.al?.name?.takeIf { it.isNotBlank() } ?: existing?.albumTitle.orEmpty(),
            cover = track.al?.picUrl?.takeIf { it.isNotBlank() } ?: existing?.cover.orEmpty(),
            anchorName = track.artistsText.takeIf { it.isNotBlank() } ?: existing?.anchorName.orEmpty(),
            positionMs = existing?.positionMs ?: 0L,
            durationMs = if (track.dt > 0) track.dt else existing?.durationMs ?: 0L,
            updatedAt = System.currentTimeMillis(),
        )
        update(listOf(entry) + current.filterNot { it.trackId == track.id })
    }

    fun savePosition(track: Track, positionMs: Long, durationMs: Long = track.dt) {
        if (!track.isXimalaya || track.id <= 0) return
        val current = _entries.value
        val existing = current.firstOrNull { it.trackId == track.id }
        val entry = ListenHistoryEntry(
            trackId = track.id,
            trackIndex = track.listenIndex.takeIf { it > 0 } ?: existing?.trackIndex ?: 0,
            title = track.name.ifBlank { existing?.title.orEmpty() },
            albumId = track.al?.id?.takeIf { it > 0 } ?: existing?.albumId ?: 0,
            albumTitle = track.al?.name?.takeIf { it.isNotBlank() } ?: existing?.albumTitle.orEmpty(),
            cover = track.al?.picUrl?.takeIf { it.isNotBlank() } ?: existing?.cover.orEmpty(),
            anchorName = track.artistsText.takeIf { it.isNotBlank() } ?: existing?.anchorName.orEmpty(),
            positionMs = positionMs.coerceAtLeast(0),
            durationMs = if (durationMs > 0) durationMs else existing?.durationMs ?: track.dt,
            updatedAt = System.currentTimeMillis(),
        )
        update(listOf(entry) + current.filterNot { it.trackId == track.id })
    }

    fun resumePosition(trackId: Long, durationMs: Long = 0): Long {
        val entry = _entries.value.firstOrNull { it.trackId == trackId } ?: return 0
        val duration = if (durationMs > 0) durationMs else entry.durationMs
        val position = entry.positionMs
        return if (position >= 5_000 && (duration <= 0 || position < duration - 5_000)) position else 0
    }

    fun entryFor(trackId: Long): ListenHistoryEntry? = _entries.value.firstOrNull { it.trackId == trackId }

    fun clear(context: Context) {
        init(context)
        _entries.value = emptyList()
        prefs?.edit()?.remove(KEY)?.apply()
    }

    private fun update(list: List<ListenHistoryEntry>) {
        val safe = list.filter { it.trackId > 0 }.distinctBy { it.trackId }.take(MAX)
        _entries.value = safe
        prefs?.edit()?.putString(KEY, json.encodeToString(safe))?.apply()
    }

    private fun decode(raw: String?): List<ListenHistoryEntry> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            json.decodeFromString<List<ListenHistoryEntry>>(raw)
        }.getOrDefault(emptyList()).filter { it.trackId > 0 }.distinctBy { it.trackId }
    }
}
