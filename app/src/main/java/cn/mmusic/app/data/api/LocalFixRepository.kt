package cn.mmusic.app.data.api

import kotlinx.coroutines.delay
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * 本地文件改名用的查询：
 * - 按歌名搜 id（文件名是纯文字）
 * - 按 id 查歌名（文件名只有 id）
 *
 * 服务端对高频请求会返回 `{"code":405,"msg":"操作频繁"}`，
 * 所以这里统一做了**节流 + 一次退避重试**，否则批量整理必然全是空结果。
 */
class LocalFixRepository(private val client: NeteaseClient) {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true; coerceInputValues = true }

    @Serializable
    private data class SearchResp(val code: Int = 0, val result: SearchResult? = null)

    @Serializable
    private data class SearchResult(val songs: List<TrackLite> = emptyList())

    @Serializable
    private data class TrackLite(val id: Long = 0, val name: String = "")

    @Serializable
    private data class DetailResp(val code: Int = 0, val songs: List<TrackLite> = emptyList())

    /** 服务端限流很敏感，两次请求至少隔 3 秒 */
    private var lastCallAt = 0L

    private suspend fun pacedGet(path: String, params: Map<String, String>): String {
        val wait = MIN_INTERVAL_MS - (System.currentTimeMillis() - lastCallAt)
        if (wait > 0) delay(wait)
        lastCallAt = System.currentTimeMillis()
        var body = client.get(path, params)
        if (isThrottled(body)) {
            // 被限流了：等久一点再来一次
            delay(RETRY_DELAY_MS)
            lastCallAt = System.currentTimeMillis()
            body = client.get(path, params)
        }
        return body
    }

    private fun isThrottled(body: String): Boolean = body.contains("\"code\":405") || body.contains("操作频繁")

    /** 按歌名搜一首最像的，返回 (id, 歌名)；相似度不够就丢弃，避免改成不相干的歌 */
    suspend fun searchByName(keyword: String): Pair<Long, String>? {
        val clean = cleanQuery(keyword)
        if (clean.isBlank()) return null
        return runCatching {
            val body = pacedGet(
                "/search",
                mapOf("keywords" to clean, "type" to "1", "limit" to "5", "offset" to "0"),
            )
            if (isThrottled(body)) {
                android.util.Log.w("mMusic", "fix: search throttled for '$clean'")
                return@runCatching null
            }
            val songs = json.decodeFromString<SearchResp>(body).result?.songs.orEmpty()
            songs.firstOrNull { it.id > 0 && it.name.isNotBlank() && looksLike(it.name, clean) }
                ?.let { it.id to it.name }
        }.also { android.util.Log.d("mMusic", "fix search '$clean' -> $it") }.getOrNull()
    }

    /** 按 id 查歌名（超时重试一次，这个接口偶尔很慢） */
    suspend fun nameById(id: Long): String? {
        repeat(2) { attempt ->
            val r = runCatching {
                val body = pacedGet("/song/detail", mapOf("ids" to id.toString()))
                if (isThrottled(body)) return@runCatching null
                json.decodeFromString<DetailResp>(body).songs.firstOrNull()?.name?.takeIf { it.isNotBlank() }
            }
            val name = r.getOrNull()
            if (name != null || attempt == 1) {
                android.util.Log.d("mMusic", "fix nameById $id -> $name (attempt ${attempt + 1})")
                return name
            }
            android.util.Log.w("mMusic", "fix nameById $id retry: ${r.exceptionOrNull()?.message}")
            delay(2_000)
        }
        return null
    }

    /** 去掉"歌手 - "前缀、序号、括号里的多余信息，只留歌名 */
    private fun cleanQuery(raw: String): String {
        var s = raw.trim()
        s = s.replace(Regex("^\\d{1,3}[.、\\s]+"), "")
        s = s.replace(Regex("\\s*[-–—]\\s*"), " - ")
        if (s.contains(" - ")) s = s.substringAfterLast(" - ")
        s = s.replace(Regex("[（(\\[【].*?[）)\\]】]"), "")
        return s.trim()
    }

    /** 结果歌名和查询是否足够像（互相包含即认为匹配） */
    private fun looksLike(name: String, query: String): Boolean {
        val a = name.lowercase().filter { it.isLetterOrDigit() }
        val b = query.lowercase().filter { it.isLetterOrDigit() }
        if (a.isEmpty() || b.isEmpty()) return false
        return a.contains(b) || b.contains(a)
    }

    private companion object {
        const val MIN_INTERVAL_MS = 3_000L
        const val RETRY_DELAY_MS = 12_000L
    }
}
