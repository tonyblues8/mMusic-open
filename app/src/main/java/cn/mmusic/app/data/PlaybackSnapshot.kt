package cn.mmusic.app.data

import android.content.Context
import cn.mmusic.app.data.model.Track
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * 正在播放列表的冷启动快照（ST-05）。
 *
 * 存在 `mmusic_resume.db` 的 snapshot 表里（和每个列表的续播记录同库），长期有效。
 * 只保留「当前这一次正在播放的列表」；切歌/暂停/拖动/播放中每 5s 更新位置。
 * 冷启动时恢复队列/曲目/进度/播放模式，但**不自动播放**，等用户点播放。
 * 只覆盖在线歌曲队列；切到本地/视频时会清空，避免恢复出过期的在线队列。
 */
object PlaybackSnapshot {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    @Serializable
    private data class Payload(val tracks: List<Track> = emptyList())

    data class Snapshot(
        val tracks: List<Track>,
        val index: Int,
        val positionMs: Long,
        val playing: Boolean,
        val repeatOne: Boolean,
        val contextKey: String?,
        val title: String,
        val updatedAt: Long,
    )

    fun saveQueue(
        context: Context,
        tracks: List<Track>,
        index: Int,
        positionMs: Long,
        playing: Boolean,
        repeatOne: Boolean,
        contextKey: String?,
        title: String,
    ) {
        if (tracks.isEmpty()) return
        PlaylistResume.init(context)
        val encoded = runCatching { json.encodeToString(Payload.serializer(), Payload(tracks)) }.getOrNull() ?: return
        cn.mmusic.app.data.resume.ResumeRepository.saveSnapshot(
            encoded, index, positionMs.coerceAtLeast(0), playing, repeatOne, contextKey, title,
        )
    }

    /** 播放中高频更新：只写进度/播放态，不重复序列化大列表。 */
    fun savePosition(context: Context, positionMs: Long, playing: Boolean) {
        PlaylistResume.init(context)
        cn.mmusic.app.data.resume.ResumeRepository.updateSnapshot(positionMs.coerceAtLeast(0), playing)
    }

    fun load(context: Context): Snapshot? {
        PlaylistResume.init(context)
        val row = cn.mmusic.app.data.resume.ResumeRepository.snapshot() ?: return null
        val payload = runCatching { json.decodeFromString(Payload.serializer(), row.tracksJson) }.getOrNull() ?: return null
        if (payload.tracks.isEmpty()) return null
        return Snapshot(
            tracks = payload.tracks,
            index = row.index.coerceIn(0, payload.tracks.lastIndex),
            positionMs = row.position,
            playing = row.playing,
            repeatOne = row.repeatOne,
            contextKey = row.contextKey,
            title = row.title,
            updatedAt = row.updatedAt,
        )
    }

    fun clear(context: Context? = null) {
        if (context != null) PlaylistResume.init(context)
        cn.mmusic.app.data.resume.ResumeRepository.clearSnapshot()
    }
}
