package cn.mmusic.app.player

import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.util.concurrent.ConcurrentHashMap

/**
 * R-565：直链音频时长缓存/解析。
 *
 * Z家 9443 媒体接口只给文件路径，不给时长；队列/历史里的 Track.dt=0 会显示 00:00。
 * 这里按 URL 懒解析一次（最多 3 个并发），成功后缓存；播放核心已知当前时长时也会写入。
 */
object MediaDurationStore {
    private val cache = ConcurrentHashMap<String, Long>()
    private val semaphore = Semaphore(3)

    fun cached(url: String): Long = cache[url] ?: 0L

    fun put(url: String, durationMs: Long) {
        if (url.isBlank() || durationMs <= 0L) return
        if (cache.size > 512) cache.clear()
        cache[url] = durationMs
    }

    suspend fun resolve(url: String): Long {
        if (url.isBlank()) return 0L
        cache[url]?.let { return it }
        return semaphore.withPermit {
            cache[url]?.let { return@withPermit it }
            val ms = RemoteMediaCheck.readDuration(url)
            if (ms > 0L) put(url, ms)
            ms
        }
    }
}
