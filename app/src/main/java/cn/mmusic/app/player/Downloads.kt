package cn.mmusic.app.player

import android.content.Context
import cn.mmusic.app.data.DownloadQueue
import cn.mmusic.app.data.DownloadStore
import cn.mmusic.app.data.DownloadItem
import cn.mmusic.app.data.model.Track

object Downloads {
    /** 删除某首歌/章节的下载文件和记录（按 source 区分同名数字 id） */
    fun remove(context: android.content.Context, songId: Long, source: String = Track.SOURCE_NETEASE) {
        val item = DownloadStore.load().firstOrNull {
            it.songId == songId && it.source == source && it.kind != "video"
        } ?: return
        runCatching { context.contentResolver.delete(android.net.Uri.parse(item.uri), null, null) }
        DownloadStore.remove(songId, source)
    }

    /** R-607：下载管理「重新下载」= 复用同一下载队列，带 forceOverwrite 覆盖已有文件。 */
    fun enqueueOverwrite(context: Context, item: DownloadItem) {
        DownloadService.enqueue(
            context,
            DownloadQueue.Task(
                songId = item.songId,
                name = item.name,
                artist = item.artist,
                coverUrl = item.coverUrl,
                quality = item.quality,
                kind = item.kind,
                vid = item.vid,
                mvId = item.mvId,
                source = item.source,
                album = item.album,
                forceOverwrite = true,
            ),
        )
    }

    fun enqueue(context: Context, track: Track, quality: String) {
        DownloadService.enqueue(
            context,
            DownloadQueue.Task(
                songId = track.id,
                name = track.name,
                artist = track.artistsText,
                coverUrl = track.al?.picUrl,
                quality = quality,
                source = track.source,
                album = track.al?.name.orEmpty(),
            ),
        )
    }
}
