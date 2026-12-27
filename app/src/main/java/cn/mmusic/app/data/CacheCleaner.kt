package cn.mmusic.app.data

import android.content.Context
import coil.imageLoader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 「我的 → 清除缓存」的统一入口。
 *
 * 清除：播放快照（SQLite）、列表续播记录（SQLite）、搜索历史、图片缓存、播放地址缓存。
 * 不动：下载文件、收藏/喜欢、播放历史、登录态、设置。
 */
object CacheCleaner {
    suspend fun clearAll(context: Context) = withContext(Dispatchers.IO) {
        runCatching { cn.mmusic.app.data.resume.ResumeRepository.clearMusicProgress(context) }
        runCatching {
            SearchHistory.init(context)
            SearchHistory.clear()
        }
        runCatching { cn.mmusic.app.player.Playback.clearUrlCache() }
        runCatching {
            val loader = context.imageLoader
            loader.memoryCache?.clear()
            loader.diskCache?.clear()
        }
    }
}
