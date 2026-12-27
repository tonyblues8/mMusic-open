
package cn.mmusic.app.player

import cn.mmusic.app.data.QualityLevels
import cn.mmusic.app.data.Settings
import cn.mmusic.app.data.api.NeteaseClient
import cn.mmusic.app.data.maccms.MaccmsAuth
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** /song/url/v1 响应 */
@Serializable
internal data class SongUrlResponse(
    val code: Int = 0,
    val data: List<SongUrlItem> = emptyList()
)

@Serializable
internal data class SongUrlItem(
    val id: Long = 0,
    val url: String? = null,
    val code: Int = 0,
    val br: Long = 0,
    /** 文件字节数；v1 直接给，HEAD 拿不到大小时用它兜底 */
    val size: Long = 0,
    /** 非空 = 网易只给了 30 秒试听片段（R-256） */
    val freeTrialInfo: FreeTrialInfo? = null
)

/** v1 的试听信息；只关心起止秒数，其它字段忽略 */
@Serializable
internal data class FreeTrialInfo(
    val start: Int = 0,
    val end: Int = 0
)

/** /song/url/match 响应 */
@Serializable
internal data class SongUrlMatchResponse(
    val code: Int = 0,
    val data: String? = null,
    val proxyUrl: String? = null
)

/** v1 只返回了 30 秒试听片段（试听没有意义，必须走 match 换全曲，R-256） */
internal fun SongUrlItem.isTrialOnly(): Boolean = freeTrialInfo != null

/**
 * 播放地址解析。
 *
 * 1. `/song/url/v1` 按音质降级链逐一尝试。
 * 2. **30 秒试听直接跳过**（`freeTrialInfo` 非空）：试听没有意义，留给 `/song/url/match` 拿全曲。
 * 3. 有效地址只校验「HTTP 成功 + content-type 不是 HTML/JSON/XML + 大小合理」，**不按时长卡**
 *    （见 [RemoteMediaCheck]）。
 * 4. v1 全部失败/试听后，用 `/song/url/match` 兜底（解灰），同样只做可用性校验。
 * 5. 有效地址缓存。
 */
class TrackResolver(
    private val json: Json,
    now: () -> Long = System::currentTimeMillis,
    private val clientProvider: () -> NeteaseClient?,
) {
    private val cache = TrackUrlCache(now)

    companion object {
        private const val TAG = "mMusic"
    }

    /** 返回 (播放地址, 实际音质档位)；拿不到返回 null */
    suspend fun resolve(songId: Long): Pair<String, String>? {
        cache.get(songId)?.let { return it }

        val api = clientProvider() ?: return null

        // 1. 优先通过 /song/url/v1 获取播放地址
        for (level in QualityLevels.fallbackChain(Settings.quality)) {
            val body = runCatching {
                api.get(
                    "/song/url/v1",
                    mapOf(
                        "id" to songId.toString(),
                        "level" to level
                    )
                )
            }.getOrNull() ?: continue

            val resp = runCatching {
                json.decodeFromString<SongUrlResponse>(body)
            }.getOrNull() ?: continue

            val item = resp.data.firstOrNull() ?: continue
            val url = item.url?.takeIf { it.isNotBlank() } ?: continue

            // 30 秒试听：不下载、不校验，直接换下一档，最后走 match 拿全曲
            if (item.isTrialOnly()) {
                android.util.Log.d(
                    TAG,
                    "v1 trial ${item.freeTrialInfo?.end}s: id=$songId, level=$level -> try match"
                )
                continue
            }

            val finalUrl = RemoteMediaCheck.cleanUrl(url)

            // 校验 HTTP 状态、content-type、大小（不校验时长）
            val info = RemoteMediaCheck.check(finalUrl, item.size) ?: continue

            android.util.Log.d(
                TAG,
                "v1 valid: id=$songId, level=$level, " +
                    "size=${info.sizeBytes}, duration=${info.durationMs}ms"
            )

            val result = finalUrl to level
            cache.put(songId, result.first, result.second)
            return result
        }

        // 2. v1 所有音质均失败/只有试听：解灰拿全曲只对已登录且用户组 > 2 开放
        if (!MaccmsAuth.canUnlockFullSong) {
            android.util.Log.d(TAG, "match skipped: no privilege, id=$songId (login=${MaccmsAuth.isLoggedIn}, group=${MaccmsAuth.groupId})")
            return null
        }
        val matchBody = runCatching {
            api.get(
                "/song/url/match",
                mapOf("id" to songId.toString())
            )
        }.getOrNull() ?: return null

        val matchResp = runCatching {
            json.decodeFromString<SongUrlMatchResponse>(matchBody)
        }.getOrNull() ?: return null

        if (matchResp.code != 200) return null

        // 优先使用 data，其次使用 proxyUrl
        val matchUrl = matchResp.data
            ?.takeIf { it.isNotBlank() }
            ?: matchResp.proxyUrl?.takeIf { it.isNotBlank() }
            ?: return null

        val finalUrl = RemoteMediaCheck.cleanUrl(matchUrl)

        // 验证 match 地址（同样只验可用性，不卡时长）
        val info = RemoteMediaCheck.check(finalUrl, 0) ?: return null

        android.util.Log.d(
            TAG,
            "match valid: id=$songId, " +
                "size=${info.sizeBytes}, duration=${info.durationMs}ms"
        )

        val result = finalUrl to Settings.quality
        cache.put(songId, result.first, result.second)

        return result
    }

    fun invalidate(songId: Long) = cache.invalidate(songId)

    fun clear() = cache.clear()
}

/**
 * R-605：播放地址缓存带 TTL。
 * CDN 地址约 20 分钟过期（`expi=1200`），这里 15 分钟主动过期留 5 分钟余量；
 * 播放出错时由 Playback 调 [TrackResolver.invalidate] 丢掉当前歌的缓存再重试。
 */
internal class TrackUrlCache(private val now: () -> Long = System::currentTimeMillis) {
    private data class Entry(val url: String, val level: String, val at: Long)

    private val map = mutableMapOf<Long, Entry>()

    fun get(songId: Long): Pair<String, String>? {
        val e = map[songId] ?: return null
        if (now() - e.at >= TTL_MS) {
            map.remove(songId)
            return null
        }
        return e.url to e.level
    }

    fun put(songId: Long, url: String, level: String) {
        map[songId] = Entry(url, level, now())
    }

    fun invalidate(songId: Long) {
        map.remove(songId)
    }

    fun clear() = map.clear()

    companion object {
        const val TTL_MS = 15 * 60 * 1000L
    }
}
