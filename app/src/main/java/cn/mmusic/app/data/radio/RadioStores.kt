package cn.mmusic.app.data.radio

import android.content.Context
import android.content.SharedPreferences
import cn.mmusic.app.player.Playback
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
data class RadioHistoryEntry(
    val station: RadioStation,
    val timestamp: Long,
)

/** 全球电台收藏：只存本地，与网易喜欢/听书收藏/影视收藏完全独立（R-514）。 */
object RadioFavoritesStore {
    private const val PREFS = "mmusic_radio_favorites"
    private const val KEY = "stations"
    private const val MAX = 300
    private var prefs: SharedPreferences? = null
    private val json = Json { ignoreUnknownKeys = true; isLenient = true; coerceInputValues = true }
    private val _stations = MutableStateFlow<List<RadioStation>>(emptyList())
    val stations: StateFlow<List<RadioStation>> = _stations

    fun init(context: Context) {
        if (prefs != null) return
        val p = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        prefs = p
        _stations.value = decode(p.getString(KEY, null))
    }

    /** @return true = 已收藏，false = 已取消。 */
    fun toggle(context: Context, station: RadioStation): Boolean {
        init(context)
        val uuid = station.stationUuid
        if (uuid.isBlank()) return false
        val current = _stations.value
        val exists = current.any { it.stationUuid == uuid }
        val updated = if (exists) {
            current.filterNot { it.stationUuid == uuid }
        } else {
            (listOf(station) + current.filterNot { it.stationUuid == uuid }).take(MAX)
        }
        _stations.value = updated
        prefs?.edit()?.putString(KEY, json.encodeToString(updated))?.apply()
        return !exists
    }

    fun isFavorite(stationUuid: String): Boolean =
        stationUuid.isNotBlank() && _stations.value.any { it.stationUuid == stationUuid }

    fun clear(context: Context) {
        init(context)
        _stations.value = emptyList()
        prefs?.edit()?.remove(KEY)?.apply()
    }

    private fun decode(raw: String?): List<RadioStation> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            json.decodeFromString<List<RadioStation>>(raw)
        }.getOrDefault(emptyList()).filter { it.stationUuid.isNotBlank() }.distinctBy { it.stationUuid }
    }
}

/**
 * 全球电台播放历史（R-514）：最多 300 条，按时间倒序；5 分钟内连播同一个台只更新时间戳。
 * 由唯一 Playback 在起播电台时写入，和网易 PlayHistory 分开。
 */
object RadioHistoryStore {
    private const val PREFS = "mmusic_radio_history"
    private const val KEY = "entries"
    private const val MAX = 300
    private const val SAME_STATION_DEDUP_MS = 5 * 60 * 1000L
    private var prefs: SharedPreferences? = null
    private val json = Json { ignoreUnknownKeys = true; isLenient = true; coerceInputValues = true }
    private val _entries = MutableStateFlow<List<RadioHistoryEntry>>(emptyList())
    val entries: StateFlow<List<RadioHistoryEntry>> = _entries

    fun init(context: Context) {
        if (prefs != null) return
        val p = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        prefs = p
        _entries.value = decode(p.getString(KEY, null))
    }

    fun record(context: Context?, station: RadioStation) {
        val ctx = context ?: return
        init(ctx)
        val uuid = station.stationUuid
        if (uuid.isBlank()) return
        val now = System.currentTimeMillis()
        val current = _entries.value
        val recent = current.firstOrNull {
            it.station.stationUuid == uuid && now - it.timestamp < SAME_STATION_DEDUP_MS
        }
        val next = (listOf(RadioHistoryEntry(station, now)) +
            current.filterNot { recent != null && it.timestamp == recent.timestamp }).take(MAX)
        _entries.value = next
        prefs?.edit()?.putString(KEY, json.encodeToString(next))?.apply()
    }

    fun remove(context: Context, timestamp: Long) {
        init(context)
        val next = _entries.value.filterNot { it.timestamp == timestamp }
        _entries.value = next
        prefs?.edit()?.putString(KEY, json.encodeToString(next))?.apply()
    }

    fun clear(context: Context) {
        init(context)
        _entries.value = emptyList()
        prefs?.edit()?.remove(KEY)?.apply()
    }

    private fun decode(raw: String?): List<RadioHistoryEntry> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            json.decodeFromString<List<RadioHistoryEntry>>(raw)
        }.getOrDefault(emptyList()).filter { it.station.stationUuid.isNotBlank() }
    }
}

/** 搜索历史（只存在本机，最多 12 条）。 */
object RadioSearchHistoryStore {
    private const val PREFS = "mmusic_radio_search_history"
    private const val KEY = "queries"
    private const val MAX = 12
    private var prefs: SharedPreferences? = null
    private val _queries = MutableStateFlow<List<String>>(emptyList())
    val queries: StateFlow<List<String>> = _queries

    fun init(context: Context) {
        if (prefs != null) return
        val p = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        prefs = p
        _queries.value = decode(p.getString(KEY, null))
    }

    fun add(context: Context, query: String) {
        init(context)
        val q = query.trim()
        if (q.isBlank()) return
        val updated = (listOf(q) + _queries.value.filterNot { it.equals(q, ignoreCase = true) }).take(MAX)
        _queries.value = updated
        prefs?.edit()?.putString(KEY, joined(updated))?.apply()
    }

    fun clear(context: Context) {
        init(context)
        _queries.value = emptyList()
        prefs?.edit()?.remove(KEY)?.apply()
    }

    private fun joined(list: List<String>): String = list.joinToString("\u001f")

    private fun decode(raw: String?): List<String> =
        raw?.split('\u001f')?.map { it.trim() }?.filter { it.isNotEmpty() }?.distinct() ?: emptyList()
}

/** R-526 睡眠定时纯策略；协程计时使用它，便于单测。 */
internal object RadioSleepTimerPolicy {
    fun initialSeconds(minutes: Int): Long? =
        if (minutes <= 0) null else minutes.toLong() * 60L

    fun nextRemaining(currentSeconds: Long): Long = (currentSeconds - 1).coerceAtLeast(0)

    fun shouldPause(remainingSeconds: Long): Boolean = remainingSeconds <= 0
}

/** 电台睡眠定时器（R-514）：到点暂停公共播放器，不创建任何新播放器。 */
object RadioSleepTimer {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var job: Job? = null
    private val _remainingSeconds = MutableStateFlow<Long?>(null)
    val remainingSeconds: StateFlow<Long?> = _remainingSeconds

    fun set(minutes: Int) {
        val initial = RadioSleepTimerPolicy.initialSeconds(minutes) ?: return
        job?.cancel()
        _remainingSeconds.value = initial
        job = scope.launch {
            var remaining = initial
            while (remaining > 0) {
                delay(1000)
                remaining = RadioSleepTimerPolicy.nextRemaining(remaining)
                _remainingSeconds.value = remaining
            }
            if (RadioSleepTimerPolicy.shouldPause(remaining)) {
                runCatching { Playback.pauseForTabSwitch() }
                _remainingSeconds.value = null
            }
        }
    }

    fun cancel() {
        job?.cancel()
        job = null
        _remainingSeconds.value = null
    }
}
