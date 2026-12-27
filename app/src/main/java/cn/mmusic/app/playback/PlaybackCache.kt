@file:androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])

package cn.mmusic.app.playback

import android.content.Context
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import cn.mmusic.app.data.config.AppConfig
import java.io.File

/**
 * 播放缓存（阶段 8）：视频分段磁盘缓存（LRU，按 `cache.maxMb` 限制），配合下一集预载复用。
 * 一个目录只能有一个 SimpleCache 实例（否则 SimpleCache 抛异常）→ 这里做进程级单例。
 */
object PlaybackCache {
    @Volatile private var cache: SimpleCache? = null
    @Volatile private var dirPath: String? = null

    /** 取（或建）视频缓存；`cache.enabled=false` 或 `maxMb<=0` 时返回 null（不缓存） */
    @Synchronized
    fun video(context: Context): SimpleCache? {
        val cfg = AppConfig.cache
        if (!cfg.enabled || cfg.maxMb <= 0) return null
        val dir = File(context.applicationContext.cacheDir, "video_cache")
        val existing = cache
        if (existing != null && dirPath == dir.absolutePath) return existing
        // 目录变了（极少见）：先释放旧的再建
        runCatching { existing?.release() }
        cache = null
        dirPath = null
        return runCatching {
            dir.mkdirs()
            SimpleCache(
                dir,
                LeastRecentlyUsedCacheEvictor(cfg.maxMb.toLong() * 1024L * 1024L),
                StandaloneDatabaseProvider(context.applicationContext),
            ).also {
                cache = it
                dirPath = dir.absolutePath
            }
        }.getOrNull()
    }

    /** 当前缓存占用（字节）；目录不存在返回 0 */
    fun sizeBytes(context: Context): Long {
        val dir = File(context.applicationContext.cacheDir, "video_cache")
        if (!dir.exists()) return 0L
        return runCatching {
            dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
        }.getOrDefault(0L)
    }

    /** 清空缓存（播放器还活着时不建议调用 → 调用方先检查） */
    @Synchronized
    fun clear(context: Context): Boolean {
        runCatching { cache?.release() }
        cache = null
        dirPath = null
        val dir = File(context.applicationContext.cacheDir, "video_cache")
        return runCatching { dir.deleteRecursively() }.getOrDefault(false)
    }
}
