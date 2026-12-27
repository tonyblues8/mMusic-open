package cn.mmusic.app.data

import cn.mmusic.app.data.api.apiRunCatching
import cn.mmusic.app.data.model.Track

import android.content.Context
import android.content.SharedPreferences
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
data class DownloadItem(
    val songId: Long = 0,
    val name: String = "",
    val artist: String = "",
    val coverUrl: String? = null,
    val quality: String = "exhigh",
    val uri: String = "",
    val sizeBytes: Long = 0,
    val createdAt: Long = 0,
    /** audio=歌曲；video=MV/视频（R-205） */
    val kind: String = "audio",
    val vid: String? = null,
    val mvId: Long = 0,
    /** 视频原文件扩展名（mp4/flv/webm…），不强行改成 mp4（R-206） */
    val ext: String = "",
    /** R-465：netease / ximalaya；旧记录没有该字段默认网易 */
    val source: String = Track.SOURCE_NETEASE,
    /** 下载时用于写标签的专辑名（听书为所属专辑） */
    val album: String = "",
) {
    /** 唯一键：歌曲按 songId，视频按 vid/mvId（视频的 songId 恒为 0） */
    val key: String
        get() = if (kind == "video") {
            "v:" + (vid?.takeIf { it.isNotBlank() } ?: mvId.toString())
        } else if (source == Track.SOURCE_XIMALAYA) {
            "ax:$songId"
        } else {
            "a:$songId"
        }
}

/** 下载索引 + 下载任务（内存队列） */
object DownloadStore {
    private const val PREF = "mmusic_downloads"
    private const val KEY = "items"

    private var prefs: SharedPreferences? = null
    private val json = Json { ignoreUnknownKeys = true }

    private val _items = kotlinx.coroutines.flow.MutableStateFlow<List<DownloadItem>>(emptyList())
    val items: kotlinx.coroutines.flow.StateFlow<List<DownloadItem>> = _items

    fun init(context: Context) {
        if (prefs == null) {
            prefs = context.applicationContext.getSharedPreferences(PREF, Context.MODE_PRIVATE)
            _items.value = load()
        }
    }

    fun load(): List<DownloadItem> {
        val raw = prefs?.getString(KEY, null) ?: return emptyList()
        return apiRunCatching { json.decodeFromString<List<DownloadItem>>(raw) }.getOrDefault(emptyList())
    }

    private fun save(items: List<DownloadItem>) {
        prefs?.edit()?.putString(KEY, json.encodeToString(items))?.apply()
        _items.value = items
    }

    fun add(item: DownloadItem) {
        val current = load().filterNot { it.key == item.key }
        save(listOf(item) + current)
    }

    fun remove(songId: Long, source: String = Track.SOURCE_NETEASE) {
        val key = if (source == Track.SOURCE_XIMALAYA) "ax:$songId" else "a:$songId"
        save(load().filterNot { it.key == key })
    }

    fun removeByKey(key: String) {
        save(load().filterNot { it.key == key })
    }

    fun has(songId: Long, source: String = Track.SOURCE_NETEASE): Boolean =
        load().any { it.songId == songId && it.source == source }
}

/** 待下载任务（进程内，够用了） */
object DownloadQueue {
    data class Task(
        val songId: Long,
        val name: String,
        val artist: String,
        val coverUrl: String?,
        val quality: String,
        /** audio=歌曲；video=MV/视频（下载到 Music/mMusic/video） */
        val kind: String = "audio",
        /** 视频的 hex vid（/video/url 用）；MV 用 mvId */
        val vid: String? = null,
        val mvId: Long = 0,
        /** R-465：来源；喜马拉雅下载走 baseInfo+AES 而不是网易取流 */
        val source: String = Track.SOURCE_NETEASE,
        val album: String = "",
        /** R-607：由下载管理「重新下载」入口置 true，覆盖已存在文件（默认仍跳过） */
        val forceOverwrite: Boolean = false,
    )

    private val queue = ArrayDeque<Task>()

    @Synchronized
    fun push(task: Task) {
        queue.addLast(task)
    }

    @Synchronized
    fun poll(): Task? = queue.removeFirstOrNull()

    @Synchronized
    fun size(): Int = queue.size

    @Synchronized
    fun clear() = queue.clear()
}
