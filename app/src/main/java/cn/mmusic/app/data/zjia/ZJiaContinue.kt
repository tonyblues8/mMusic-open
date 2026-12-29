package cn.mmusic.app.data.zjia

import cn.mmusic.app.data.model.MvItem
import cn.mmusic.app.data.model.Track
import kotlinx.coroutines.CancellationException

data class ZJiaVideoContinuation(val items: List<MvItem>, val index: Int)

data class ZJiaAudioContinuation(val tracks: List<Track>, val index: Int)

/**
 * R-580：Z家「继续播放」不能只恢复历史单条，必须恢复同目录同类型的播放队列，
 * 这样当前集结束后才会自动播下一集；新历史带 directory，旧历史按 folder+url 反查。
 */
object ZJiaContinue {
    /** R-638：Z家首页「继续播放」取最后播放的一条历史（音频/视频通用）；已播完/刚开始（resumeMs=0）不显示。 */
    internal fun homeContinueEntry(history: List<ZJiaHistoryEntry>): ZJiaHistoryEntry? =
        history.maxByOrNull { it.updatedAt }?.takeIf { it.resumeMs > 0L }

    suspend fun video(entry: ZJiaHistoryEntry): ZJiaVideoContinuation? {
        val media = mediaFor(entry) ?: return null
        return videoQueue(entry, media)?.also {
            android.util.Log.d("mMusic", "ZJiaContinue: video queue=${it.items.size} index=${it.index} dir=${entry.directory ?: "-"}")
        }
    }

    suspend fun audio(entry: ZJiaHistoryEntry): ZJiaAudioContinuation? {
        val media = mediaFor(entry) ?: return null
        return audioQueue(entry, media)?.also {
            android.util.Log.d("mMusic", "ZJiaContinue: audio queue=${it.tracks.size} index=${it.index} dir=${entry.directory ?: "-"}")
        }
    }

    internal fun videoQueue(entry: ZJiaHistoryEntry, media: List<ZJiaMedia>): ZJiaVideoContinuation? {
        if (!entry.isVideo || entry.url.isBlank()) return null
        val items = media.mapNotNull { it.toMvItem() }
        val index = items.indexOfFirst { it.directUrl == entry.url }
        if (index < 0) return null
        return ZJiaVideoContinuation(items, index)
    }

    internal fun audioQueue(entry: ZJiaHistoryEntry, media: List<ZJiaMedia>): ZJiaAudioContinuation? {
        if (entry.isVideo || entry.url.isBlank()) return null
        val tracks = media.mapNotNull { it.toTrack() }
        val index = tracks.indexOfFirst { it.directUrl == entry.url }
        if (index < 0) return null
        return ZJiaAudioContinuation(tracks, index)
    }

    private suspend fun mediaFor(entry: ZJiaHistoryEntry): List<ZJiaMedia>? {
        val directory = resolveDirectory(entry) ?: return null
        return loadOrNull(directory)
    }

    /**
     * 先信任新历史里的 directory；旧历史没有 directory 时，用 folder 末段在目录树里找候选，
     * 再核对哪个候选目录真实包含这条 URL。旧记录只在首次续播时走这个回退。
     */
    internal suspend fun resolveDirectory(
        entry: ZJiaHistoryEntry,
        tree: suspend () -> List<ZJiaAlbum> = { ZJiaApi.tree() },
        loadMedia: suspend (String) -> List<ZJiaMedia>? = { path -> loadOrNull(path) },
    ): String? {
        // 新历史已带完整目录路径：直接使用，不再拉 1619 条目录树。
        entry.directory?.trim('/')?.takeIf { it.isNotBlank() }?.let { return it }
        val candidates = linkedSetOf<String>()
        val folder = entry.folder?.trim('/').orEmpty()
        if (folder.isNotBlank()) {
            if (folder.contains('/')) candidates += folder
            val leaf = folder.substringAfterLast('/')
            val treeDirs = try {
                tree()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                emptyList()
            }
            treeDirs.forEach { album ->
                val path = album.path.trim('/')
                if (path.isNotBlank() && path.substringAfterLast('/') == leaf) candidates += path
            }
        }
        for (path in candidates) {
            val media = loadMedia(path) ?: continue
            if (media.any { it.networkUrl == entry.url }) return path
        }
        return null
    }

    private suspend fun loadOrNull(path: String): List<ZJiaMedia>? = try {
        ZJiaApi.albumAll(path)
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }
}
