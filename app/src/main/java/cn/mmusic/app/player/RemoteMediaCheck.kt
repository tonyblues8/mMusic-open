package cn.mmusic.app.player

import android.media.MediaMetadataRetriever
import cn.mmusic.app.data.api.Http
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request

/** 远端媒体探测结果（durationMs=0 表示这次没取时长，不代表文件短） */
internal data class RemoteMediaInfo(
    val sizeBytes: Long,
    val durationMs: Long = 0
)

/**
 * 远端文件可用性校验（R-256，播放与下载共用）。
 *
 * 只验「HTTP 2xx + content-type 不是 HTML/JSON/XML + 大小 >= 20KB」，
 * **不按时长卡**——17 秒的真实短歌必须能用；30 秒试听由调用方看 `freeTrialInfo` 提前跳过。
 *
 * 探测顺序：HEAD → Range GET（0-0）→ 调用方给的 knownSize → 最后才 MediaMetadataRetriever。
 */
internal object RemoteMediaCheck {
    private const val TAG = "mMusic"

    /** 比这还小多半是错误页/空响应；正常音频（哪怕几秒）都远大于它 */
    private const val MIN_SIZE_BYTES = 20_000L

    private const val USER_AGENT = "Mozilla/5.0"

    private val http = Http.client

    /**
     * 去掉 CDN 地址上的查询参数（代理/防盗链常带 ?from=、?bodian=、vuutv 签名），并升级 https。
     * 播放和下载必须用同一个清理函数，否则「校验的地址」和「实际用的地址」可能不是同一个。
     */
    fun cleanUrl(url: String): String = url.substringBefore("?")
        .replaceFirst(Regex("^http://", RegexOption.IGNORE_CASE), "https://")

    /**
     * @param knownSize v1 接口给的文件大小（没有传 0）
     * @param allowMmr   HEAD/Range 都读不出大小时，是否允许用 MMR 再证明一次
     *                   （视频下载这种大文件传 false：证明不了就放行，交给真正的下载去验）
     */
    suspend fun check(
        url: String,
        knownSize: Long = 0,
        allowMmr: Boolean = true
    ): RemoteMediaInfo? = withContext(Dispatchers.IO) {
        when (val result = probe(url)) {
            // 4xx/5xx 或 content-type 是网页/JSON：确定是坏地址
            Probe.Rejected -> null

            is Probe.Ok -> {
                if (result.sizeBytes < MIN_SIZE_BYTES) {
                    android.util.Log.w(TAG, "media too small: $url, size=${result.sizeBytes}")
                    null
                } else {
                    RemoteMediaInfo(sizeBytes = result.sizeBytes)
                }
            }

            // HEAD/Range 都读不出长度（有 CDN 禁 HEAD）：先信任调用方给的 size
            Probe.Unknown -> {
                val size = knownSize.takeIf { it >= MIN_SIZE_BYTES }
                when {
                    size != null -> RemoteMediaInfo(sizeBytes = size)
                    !allowMmr -> RemoteMediaInfo(sizeBytes = 0)
                    else -> {
                        val duration = readDurationMs(url)
                        if (duration > 0) {
                            android.util.Log.d(
                                TAG,
                                "probe unknown, mmr duration=${duration}ms: $url"
                            )
                            RemoteMediaInfo(sizeBytes = 0, durationMs = duration)
                        } else {
                            android.util.Log.w(TAG, "probe unknown and mmr failed: $url")
                            null
                        }
                    }
                }
            }
        }
    }

    /** R-565：给队列等 UI 提供直链音频时长（0 表示解析失败）。 */
    suspend fun readDuration(url: String): Long = withContext(Dispatchers.IO) { readDurationMs(url) }

    /** HEAD 和 Range GET 的探测结果 */
    private sealed interface Probe {
        /** 有明确大小，content-type 正常 */
        data class Ok(val sizeBytes: Long) : Probe

        /** 明确是坏响应：HTTP 4xx/5xx，或返回 HTML/JSON/XML */
        data object Rejected : Probe

        /** 读不出长度（HEAD 被禁、chunked、没有 Content-Length 等），需要再兜底 */
        data object Unknown : Probe
    }

    private fun probe(url: String): Probe {
        when (val head = headProbe(url)) {
            is Probe.Ok -> return head
            Probe.Rejected -> return Probe.Rejected
            Probe.Unknown -> Unit
        }
        return rangeProbe(url)
    }

    /** HEAD：最便宜的一次探测 */
    private fun headProbe(url: String): Probe = runCatching {
        val request = Request.Builder()
            .url(url)
            .head()
            .header("User-Agent", USER_AGENT)
            .build()

        http.newCall(request).execute().use { response ->
            // HEAD 被 CDN 禁用（405/403）不代表文件坏了，交给 Range GET 再试
            if (!response.isSuccessful) return@use Probe.Unknown

            if (isInvalidContentType(response.header("Content-Type"))) {
                return@use Probe.Rejected
            }

            response.header("Content-Length")
                ?.toLongOrNull()
                ?.takeIf { it > 0L }
                ?.let { return@use Probe.Ok(it) }
                ?: Probe.Unknown
        }
    }.getOrDefault(Probe.Unknown)

    /** Range GET：HEAD 不给长度时再问一次，只取首字节 */
    private fun rangeProbe(url: String): Probe = runCatching {
        val request = Request.Builder()
            .url(url)
            .get()
            .header("User-Agent", USER_AGENT)
            .header("Range", "bytes=0-0")
            .build()

        http.newCall(request).execute().use { response ->
            // 416 = Range 不被接受，不代表文件坏了；其它 4xx/5xx 说明 GET 都拿不到，判坏
            if (response.code == 416) return@use Probe.Unknown
            if (!response.isSuccessful) return@use Probe.Rejected

            if (isInvalidContentType(response.header("Content-Type"))) {
                return@use Probe.Rejected
            }

            // 206 时 Content-Range 里才是完整大小，如 "bytes 0-0/480813"
            response.header("Content-Range")
                ?.substringAfterLast('/')
                ?.toLongOrNull()
                ?.takeIf { it > 0L }
                ?.let { return@use Probe.Ok(it) }

            response.header("Content-Length")
                ?.toLongOrNull()
                ?.takeIf { it > 0L }
                ?.let { return@use Probe.Ok(it) }
                ?: Probe.Unknown
        }
    }.getOrDefault(Probe.Unknown)

    /** 最后兜底：能解析出时长就说明是有效媒体（0 表示解析不了） */
    private fun readDurationMs(url: String): Long {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(url, mapOf("User-Agent" to USER_AGENT))
            retriever.extractMetadata(
                MediaMetadataRetriever.METADATA_KEY_DURATION
            )?.toLongOrNull() ?: 0L
        } catch (e: Exception) {
            android.util.Log.w(TAG, "mmr failed: ${e.message} @ $url")
            0L
        } finally {
            runCatching { retriever.release() }
        }
    }

    /**
     * 排除 HTML、JSON 等错误响应。
     * application/octet-stream 等通用二进制类型允许通过，
     * 最终由大小/媒体解析判断是否为有效媒体。
     */
    private fun isInvalidContentType(contentType: String?): Boolean {
        val type = contentType
            ?.substringBefore(';')
            ?.trim()
            ?.lowercase()
            ?: return false

        return type.startsWith("text/") ||
            type.contains("html") ||
            type.contains("json") ||
            type.contains("xml")
    }
}
