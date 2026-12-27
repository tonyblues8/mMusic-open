package cn.mmusic.app.data

import cn.mmusic.app.data.api.apiRunCatching

import android.content.Context
import android.content.SharedPreferences
import cn.mmusic.app.data.model.Track
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** 听歌历史：本地保存最近 200 首，去重（同一首只留最新一条）。 */
object PlayHistory {
    private const val PREF = "mmusic_history"
    private const val KEY = "tracks"
    private const val MAX = 200

    private var prefs: SharedPreferences? = null
    private val json = Json { ignoreUnknownKeys = true }

    fun init(context: Context) {
        if (prefs == null) {
            prefs = context.applicationContext.getSharedPreferences(PREF, Context.MODE_PRIVATE)
        }
    }

    fun load(): List<Track> {
        val raw = prefs?.getString(KEY, null) ?: return emptyList()
        return apiRunCatching { json.decodeFromString<List<Track>>(raw) }.getOrDefault(emptyList())
    }

    private fun save(tracks: List<Track>) {
        prefs?.edit()?.putString(KEY, json.encodeToString<List<Track>>(tracks))?.apply()
    }

    fun record(track: Track) {
        save(mergeRecent(load(), track, MAX))
    }

    /** FG-02：纯逻辑，便于 JVM 校验本地 URI 去重/在线 id 去重/上限。 */
    internal fun mergeRecent(current: List<Track>, track: Track, max: Int): List<Track> {
        val out = current.toMutableList()
        // 本地文件按 URI 去重；不同文件夹的负 id 可能相同
        val local = track.localUri
        if (local != null) {
            out.removeAll { it.localUri == local }
        } else {
            out.removeAll { it.localUri == null && it.id == track.id }
        }
        out.add(0, track)
        return out.take(max.coerceAtLeast(0))
    }

    fun clear() = save(emptyList())
}
