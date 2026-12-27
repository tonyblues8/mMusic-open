package cn.mmusic.app.ui.listen

import cn.mmusic.app.data.model.Track
import cn.mmusic.app.data.ximalaya.listen.ListenApi
import cn.mmusic.app.data.ximalaya.listen.ListenHistoryEntry
import cn.mmusic.app.data.ximalaya.listen.ListenHistoryStore
import cn.mmusic.app.data.ximalaya.listen.toPlayableTrack
import cn.mmusic.app.player.Playback

/**
 * 从听书历史/继续听卡片启动章节（R-464）。
 *
 * 历史只存章节；这里按 `trackIndex` 定位到专辑的对应 30 章分页，再启动
 * 与专辑页相同的「当前页 + 后续页 loader」队列，并带上该章节上次进度。
 * 找不到目标章节时返回 false，由调用方回退到专辑页让用户重选。
 */
internal suspend fun startListenHistory(api: ListenApi, entry: ListenHistoryEntry): Boolean {
    if (entry.albumId <= 0 || entry.trackId <= 0) return false
    val pageSize = 30
    val page = if (entry.trackIndex > 0) ((entry.trackIndex - 1) / pageSize) + 1 else 1
    val first = api.albumTracks(entry.albumId, page, pageSize, 0)
    if (first.tracks.isEmpty()) return false
    val tracks = first.tracks.map {
        it.toPlayableTrack(entry.albumId, entry.albumTitle, entry.anchorName, entry.cover)
    }
    val start = tracks.indexOfFirst { it.id == entry.trackId }
    if (start < 0) return false

    var nextPage = page + 1
    var moreAvailable = first.hasMore
    val loadMore: (suspend () -> List<Track>)? = if (first.hasMore) {
        {
            if (!moreAvailable) {
                emptyList()
            } else {
                val next = api.albumTracks(entry.albumId, nextPage, pageSize, 0)
                nextPage += 1
                moreAvailable = next.hasMore && next.tracks.isNotEmpty()
                next.tracks.map {
                    it.toPlayableTrack(entry.albumId, entry.albumTitle, entry.anchorName, entry.cover)
                }
            }
        }
    } else {
        null
    }
    val resume = ListenHistoryStore.resumePosition(entry.trackId, entry.durationMs)
    Playback.playListenQueue(tracks, start, loadMore, startPositionMs = resume)
    return true
}
