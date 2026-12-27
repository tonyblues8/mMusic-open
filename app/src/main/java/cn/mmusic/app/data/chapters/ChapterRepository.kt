package cn.mmusic.app.data.chapters

import cn.mmusic.app.data.api.ApiConfig
import cn.mmusic.app.data.api.Http
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.nio.charset.StandardCharsets

/** 媒体内嵌章节（R-558）。endMs 仅在元数据提供/可由下一章推导时存在。 */
data class MediaChapter(
    val title: String,
    val startMs: Long,
    val endMs: Long? = null,
)

/**
 * 章节元数据发现（MP4/M4A 的 Nero chpl box）。
 *
 * 只读文件开头的 moov，不下载完整音视频：先按 Range 读取 64KB 定位 top-level moov，
 * 再只取 moov，解析 moov/udta/chpl。结果按 URL 做内存缓存。
 * 不支持的容器/没有章节返回空列表；网络失败也返回空，不影响播放。
 */
object ChapterRepository {
    private const val RANGE_WINDOW = 64 * 1024
    private const val MAX_MOOV = 32 * 1024 * 1024
    private val MP4_EXTENSIONS = setOf("mp4", "m4a", "m4v", "mov", "m4b")
    private val CONTAINERS = setOf("moov", "udta", "meta")

    private val cacheLock = Any()
    private val cache = object : LinkedHashMap<String, List<MediaChapter>>(8, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<MediaChapter>>?): Boolean =
            size > 16
    }

    suspend fun load(url: String): List<MediaChapter> {
        val clean = url.trim()
        if (clean.isBlank()) return emptyList()
        synchronized(cacheLock) { cache[clean] }?.let { return it }
        val ext = clean.substringBefore('?').substringBefore('#').substringAfterLast('.', "").lowercase()
        if (ext !in MP4_EXTENSIONS) return emptyList()
        val chapters = withContext(Dispatchers.IO) {
            runCatching { loadMp4(clean) }.getOrDefault(emptyList())
        }
        synchronized(cacheLock) { cache[clean] = chapters }
        return chapters
    }

    private fun loadMp4(url: String): List<MediaChapter> {
        val first = fetchRange(url, 0, (RANGE_WINDOW - 1).toLong()) ?: return emptyList()
        val total = first.total
        if (total <= 0L) return emptyList()
        var offset = 0L
        while (offset < total) {
            val header = if (offset + 16 <= first.bytes.size) {
                first.bytes.copyOfRange(offset.toInt(), offset.toInt() + 16)
            } else {
                fetchRange(url, offset, offset + 15)?.bytes ?: return emptyList()
            }
            val h = boxHeader(header, total - offset) ?: return emptyList()
            if (h.type == "moov") {
                if (h.size > MAX_MOOV) return emptyList()
                val moov = fetchRange(url, offset, offset + h.size - 1)?.bytes ?: return emptyList()
                return parseMp4Chapters(moov)
            }
            if (h.size <= 0L) return emptyList()
            offset += h.size
        }
        return emptyList()
    }

    private data class BoxHeader(val type: String, val size: Long)

    /** 解析一个 16 字节以内的 box header；size32=0 时按剩余文件长度截断。 */
    private fun boxHeader(bytes: ByteArray, remaining: Long): BoxHeader? {
        if (bytes.size < 8) return null
        val size32 = u32(bytes, 0)
        val type = String(bytes, 4, 4, StandardCharsets.ISO_8859_1)
        val size = when (size32) {
            0L -> remaining
            1L -> {
                if (bytes.size < 16) return null
                u64(bytes, 8)
            }
            else -> size32
        }
        return if (size >= 8L) BoxHeader(type, size) else null
    }

    private data class RangeData(val bytes: ByteArray, val total: Long)

    private fun fetchRange(url: String, start: Long, end: Long): RangeData? {
        if (start < 0L || end < start) return null
        val request = Request.Builder()
            .url(url)
            .header("Range", "bytes=$start-$end")
            .header("Accept-Encoding", "identity")
            .header("User-Agent", ApiConfig.USER_AGENT)
            .build()
        return try {
            Http.client.newCall(request).execute().use { response ->
                if (response.code != 206) return null
                val contentRange = response.header("Content-Range") ?: return null
                val total = contentRange.substringAfterLast('/').toLongOrNull() ?: return null
                val body = response.body?.bytes() ?: return null
                RangeData(body, total)
            }
        } catch (_: Exception) {
            null
        }
    }

    /** 纯逻辑入口，JVM 单测可直接喂 moov bytes。 */
    internal fun parseMp4Chapters(moovBytes: ByteArray): List<MediaChapter> {
        val header = boxHeader(moovBytes, moovBytes.size.toLong()) ?: return emptyList()
        if (header.type != "moov" || header.size > moovBytes.size) return emptyList()
        val chpl = findChpl(moovBytes, 8, minOf(header.size.toInt(), moovBytes.size)) ?: return emptyList()
        return parseChplBox(chpl)
    }

    /** 递归查找 moov/udta/chpl（chpl 也可能直接出现在 moov 的其他容器里）。 */
    private fun findChpl(bytes: ByteArray, start: Int, end: Int): ByteArray? {
        var pos = start
        while (pos + 8 <= end) {
            val h = boxHeader(bytes.copyOfRange(pos, minOf(pos + 16, end)), (end - pos).toLong()) ?: return null
            if (h.size <= 0L || pos + h.size > end) return null
            val boxEnd = (pos + h.size).toInt()
            if (h.type == "chpl") return bytes.copyOfRange(pos, boxEnd)
            if (h.type in CONTAINERS) {
                // meta 是 FullBox，box header 后还有 version/flags 4 字节
                val childStart = pos + (if (h.type == "moov" || h.type == "udta") 8 else 12)
                findChpl(bytes, childStart, boxEnd)?.let { return it }
            }
            pos = boxEnd
        }
        return null
    }

    /**
     * chpl：FullBox (version/flags 4B) + 4B 保留 + 1B count；
     * 每条为 8B start_time（100ns 单位）+ 1B title_len + UTF-8 title。
     */
    internal fun parseChplBox(bytes: ByteArray): List<MediaChapter> {
        if (bytes.size < 17 || String(bytes, 4, 4, StandardCharsets.ISO_8859_1) != "chpl") return emptyList()
        val count = bytes[16].toInt() and 0xff
        var p = 17
        val starts = mutableListOf<Pair<Long, String>>()
        repeat(count) {
            if (p + 9 > bytes.size) return@repeat
            val start100ns = u64(bytes, p); p += 8
            val titleLen = bytes[p].toInt() and 0xff; p += 1
            if (titleLen <= 0 || p + titleLen > bytes.size) return@repeat
            val title = String(bytes, p, titleLen, StandardCharsets.UTF_8).trim().trim('\u0000')
            p += titleLen
            starts += (start100ns / 10_000L) to title
        }
        val sorted = starts.sortedBy { it.first }
        return sorted.mapIndexed { i, (start, title) ->
            MediaChapter(
                title = title.ifBlank { "第${i + 1}章" },
                startMs = start.coerceAtLeast(0L),
                endMs = sorted.getOrNull(i + 1)?.first,
            )
        }
    }

    private fun u32(bytes: ByteArray, offset: Int): Long =
        ((bytes[offset].toLong() and 0xff) shl 24) or
            ((bytes[offset + 1].toLong() and 0xff) shl 16) or
            ((bytes[offset + 2].toLong() and 0xff) shl 8) or
            (bytes[offset + 3].toLong() and 0xff)

    private fun u64(bytes: ByteArray, offset: Int): Long {
        var value = 0L
        for (i in 0 until 8) value = (value shl 8) or (bytes[offset + i].toLong() and 0xff)
        return value
    }
}
