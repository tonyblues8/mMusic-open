package cn.mmusic.app.data.resume

import android.content.Context
import cn.mmusic.app.data.PlaylistResume
import cn.mmusic.app.data.movie.MovieHistory
import cn.mmusic.app.data.movie.MovieHistoryStore
import cn.mmusic.app.data.movie.MovieItem
import cn.mmusic.app.data.zjia.ZJiaHistoryEntry
import cn.mmusic.app.data.zjia.ZJiaHistoryStore
import kotlinx.coroutines.flow.StateFlow

/**
 * 统一进度/续播存储接口（R-429 / 公共抽象下一轮）。
 *
 * 所有模块的「上次播放位置 / 续播条目」都从这一个入口读写，播放页和列表页不再各自直连模块存储；
 * 以后加听书等模块只加一组方法（或换成按模块的 store）。
 *
 * 兼容优先：底层仍复用现有存储（音乐列表/快照在 PlaylistResume 的 SQLite，影视在 MovieHistoryStore 的 prefs），
 * 键名/数据格式不变，旧数据直接可用；本层只统一入口与命名，不搬迁数据。
 */
interface ResumeStore {
    // ---------- 音乐：歌单/专辑/电台/本地列表续播（键用 PlaylistResume.keyXxx） ----------
    fun music(key: String): PlaylistResume.Entry?
    fun saveMusic(key: String, trackId: Long, index: Int, position: Long, label: String = "")
    fun clearMusic(key: String)

    // ---------- 音乐：冷启动播放快照（整条队列，单条） ----------
    fun snapshot(): PlaylistResume.SnapshotRow?
    fun saveSnapshot(
        tracksJson: String,
        index: Int,
        position: Long,
        playing: Boolean,
        repeatOne: Boolean,
        contextKey: String?,
        title: String,
    )
    fun updateSnapshot(position: Long, playing: Boolean)
    fun clearSnapshot()

    // ---------- 影视：续播/观看历史 ----------
    fun movie(context: Context): MovieHistory?
    fun movies(context: Context): List<MovieHistory>
    fun saveMovie(context: Context, item: MovieItem, sourceIndex: Int, episodeIndex: Int, positionMs: Long, durationMs: Long)

    // ---------- Z家：直链音频/视频播放历史（R-557） ----------
    fun zJiaHistory(context: Context): List<ZJiaHistoryEntry>
    fun saveZJiaHistory(context: Context, entry: ZJiaHistoryEntry)
    fun clearZJiaHistory(context: Context)
    /** 历史写入后的版本号，首页/历史页据此刷新；仅用于观察，不直接读写存储。 */
    val zJiaHistoryRevision: StateFlow<Long>

    /** 清除「进度类」缓存：音乐列表续播 + 冷启动快照（不动影视观看历史 / 收藏 / 播放历史） */
    fun clearMusicProgress(context: Context? = null)
}

/** 默认实现：分发到现有模块存储（可替换；以后换底层存储只改这里） */
object ResumeRepository : ResumeStore {
    override fun music(key: String): PlaylistResume.Entry? = PlaylistResume.get(key)

    override fun saveMusic(key: String, trackId: Long, index: Int, position: Long, label: String) =
        PlaylistResume.save(key, trackId, index, position, label)

    override fun clearMusic(key: String) = PlaylistResume.clear(key)

    override fun snapshot(): PlaylistResume.SnapshotRow? = PlaylistResume.loadSnapshot()

    override fun saveSnapshot(
        tracksJson: String,
        index: Int,
        position: Long,
        playing: Boolean,
        repeatOne: Boolean,
        contextKey: String?,
        title: String,
    ) = PlaylistResume.saveSnapshot(tracksJson, index, position, playing, repeatOne, contextKey, title)

    override fun updateSnapshot(position: Long, playing: Boolean) =
        PlaylistResume.updateSnapshot(position, playing)

    override fun clearSnapshot() = PlaylistResume.clearSnapshot()

    override fun movie(context: Context): MovieHistory? = MovieHistoryStore.load(context)

    override fun movies(context: Context): List<MovieHistory> = MovieHistoryStore.loadAll(context)

    override fun saveMovie(context: Context, item: MovieItem, sourceIndex: Int, episodeIndex: Int, positionMs: Long, durationMs: Long) =
        MovieHistoryStore.save(context, item, sourceIndex, episodeIndex, positionMs)

    override fun zJiaHistory(context: Context): List<ZJiaHistoryEntry> =
        ZJiaHistoryStore.load(context)

    override fun saveZJiaHistory(context: Context, entry: ZJiaHistoryEntry) =
        ZJiaHistoryStore.save(context, entry)

    override fun clearZJiaHistory(context: Context) = ZJiaHistoryStore.clear(context)

    override val zJiaHistoryRevision: StateFlow<Long>
        get() = ZJiaHistoryStore.revision

    override fun clearMusicProgress(context: Context?) = PlaylistResume.clearAll(context)
}
