package cn.mmusic.app.data.zjia

import android.content.Context
import android.content.SharedPreferences
import cn.mmusic.app.data.model.AlbumRef
import cn.mmusic.app.data.model.ArtistRef
import cn.mmusic.app.data.model.MvItem
import cn.mmusic.app.data.model.Track
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
enum class ZJiaHistoryKind { AUDIO, VIDEO }

/**
 * R-557：Z家 直链音频/视频的播放历史与进度。
 * 直接保存 url/title/cover，不依赖 9443 目录接口即可从历史续播；url 是唯一键。
 */
@Serializable
data class ZJiaHistoryEntry(
    val kind: ZJiaHistoryKind = ZJiaHistoryKind.AUDIO,
    val url: String = "",
    val title: String = "",
    val coverUrl: String? = null,
    /** 目录名/演员名，用于播放页/历史页副标题 */
    val folder: String? = null,
    /** R-580：完整目录路径（新条目写入；旧条目为空，续播时按 folder+url 反查） */
    val directory: String? = null,
    val mimeType: String? = null,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val updatedAt: Long = 0L,
) {
    val isVideo: Boolean get() = kind == ZJiaHistoryKind.VIDEO

    /** 真正的续播位置：开头 1 秒内或已到结尾（短视频 5 秒、音频 3 秒）从头播放。 */
    val resumeMs: Long
        get() {
            if (positionMs <= 1_000L) return 0L
            if (isVideo) return cn.mmusic.app.data.resume.VideoResumePolicy.resumeMs(positionMs, durationMs)
            val tailMs = 3_000L
            if (durationMs > 0L && positionMs >= durationMs - tailMs) return 0L
            return positionMs
        }

    fun toTrack(): Track? {
        if (isVideo || url.isBlank()) return null
        return Track(
            id = ZJiaMediaRules.stableId(url),
            name = title.ifBlank { "未命名音频" },
            ar = listOf(ArtistRef(name = folder?.takeIf { it.isNotBlank() } ?: "Z家")),
            al = AlbumRef(picUrl = coverUrl?.takeIf { it.isNotBlank() }),
            source = Track.SOURCE_DIRECT,
            directUrl = url,
            mimeType = mimeType,
            dt = durationMs.coerceAtLeast(0L),
            directDirectory = directory,
        )
    }

    fun toMvItem(): MvItem? {
        if (!isVideo || url.isBlank()) return null
        return MvItem(
            id = ZJiaMediaRules.stableId(url),
            name = title.ifBlank { "未命名视频" },
            cover = coverUrl?.takeIf { it.isNotBlank() },
            artistName = folder?.takeIf { it.isNotBlank() } ?: "Z家",
            isVideo = true,
            directUrl = url,
            directDirectory = directory,
        )
    }

    companion object {
        fun fromAudio(track: Track, positionMs: Long, durationMs: Long): ZJiaHistoryEntry? {
            val url = track.directUrl?.takeIf { it.isNotBlank() } ?: return null
            return ZJiaHistoryEntry(
                kind = ZJiaHistoryKind.AUDIO,
                url = url,
                title = track.name,
                coverUrl = track.al?.picUrl,
                folder = track.artistsText.takeIf { it.isNotBlank() },
                directory = track.directDirectory,
                mimeType = track.mimeType,
                positionMs = positionMs.coerceAtLeast(0L),
                durationMs = durationMs.coerceAtLeast(0L),
            )
        }

        fun fromVideo(item: MvItem, positionMs: Long, durationMs: Long): ZJiaHistoryEntry? {
            val url = item.directUrl?.takeIf { it.isNotBlank() } ?: return null
            return ZJiaHistoryEntry(
                kind = ZJiaHistoryKind.VIDEO,
                url = url,
                title = item.name,
                coverUrl = item.cover,
                folder = item.artistName,
                directory = item.directDirectory,
                positionMs = positionMs.coerceAtLeast(0L),
                durationMs = durationMs.coerceAtLeast(0L),
            )
        }
    }
}

/** Z家播放历史存储（SharedPreferences + JSON）；页面统一经 ResumeRepository 访问。 */
object ZJiaHistoryStore {
    private const val PREF = "mmusic_zjia_history"
    private const val KEY = "entries_v1"
    const val MAX = 200

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val _revision = MutableStateFlow(0L)
    val revision: StateFlow<Long> = _revision

    private fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREF, Context.MODE_PRIVATE)

    fun load(context: Context): List<ZJiaHistoryEntry> {
        val raw = prefs(context).getString(KEY, null) ?: return emptyList()
        return runCatching { json.decodeFromString<List<ZJiaHistoryEntry>>(raw) }
            .getOrDefault(emptyList())
            .sortedByDescending { it.updatedAt }
    }

    fun save(context: Context, entry: ZJiaHistoryEntry) {
        if (entry.url.isBlank()) return
        val stamped = entry.copy(updatedAt = System.currentTimeMillis())
        val all = merge(load(context), stamped, MAX, stamped.updatedAt)
        prefs(context).edit().putString(KEY, json.encodeToString(all)).apply()
        _revision.value = _revision.value + 1
    }

    fun clear(context: Context) {
        prefs(context).edit().remove(KEY).apply()
        _revision.value = _revision.value + 1
    }

    /** 纯逻辑：按 kind+url 去重、最新在前、最多 MAX。 */
    internal fun merge(
        current: List<ZJiaHistoryEntry>,
        entry: ZJiaHistoryEntry,
        max: Int = MAX,
        now: Long = entry.updatedAt,
    ): List<ZJiaHistoryEntry> {
        val previous = current.firstOrNull { it.kind == entry.kind && it.url == entry.url }
        val stamped = entry.copy(updatedAt = now)
        // R-587：播放开始时 exo.duration 可能还是 0；不能用未知时长覆盖已有已知时长。
        val withDuration = if (stamped.durationMs <= 0L && (previous?.durationMs ?: 0L) > 0L) {
            stamped.copy(durationMs = previous!!.durationMs)
        } else stamped
        val rest = current.filterNot { it.kind == withDuration.kind && it.url == withDuration.url }
        return (listOf(withDuration) + rest).take(max.coerceAtLeast(0))
    }
}
