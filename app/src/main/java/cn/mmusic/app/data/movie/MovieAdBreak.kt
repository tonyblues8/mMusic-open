package cn.mmusic.app.data.movie

import java.net.URI

/**
 * 影视 HLS 广告段：同一片源用 `#EXT-X-DISCONTINUITY` 成对包住一段 17~20 秒的
 * 广告（如澳门新葡京/麻将胡了），不同剧集的起止时间不同，必须按每集播放列表解析。
 */
data class MovieAdBreak(val startMs: Long, val endMs: Long)

object MovieAdBreakDetector {
    /** 广告段通常 17~20s；只把 1~60s 的 discontinuity 对当作广告，避免误跳正片。 */
    private const val MIN_AD_BREAK_MS = 1_000L
    private const val MAX_AD_BREAK_MS = 60_000L

    /** 取主播放列表的第一个清晰度；如果本身就是媒体播放列表则返回 null。 */
    fun firstVariantUrl(playlist: String, baseUrl: String): String? {
        var expectVariant = false
        for (raw in playlist.lineSequence()) {
            val line = raw.trim()
            when {
                line.startsWith("#EXT-X-STREAM-INF") -> expectVariant = true
                line.isBlank() || line.startsWith("#") -> Unit
                expectVariant -> return runCatching { URI(baseUrl).resolve(line).toString() }.getOrNull()
            }
        }
        return null
    }

    /**
     * 解析媒体播放列表：累计每个 segment 的 EXTINF 时长，遇到
     * #EXT-X-DISCONTINUITY 记录边界时间；相邻边界间隔 1~60s 即为广告段。
     *
     * 例：0s 的起始 DISCONTINUITY 与 359.6s 之间是正片，间隔 >60s 被忽略；
     * 1697.23s 与 1714.60s 之间 17.37s 为广告段。
     */
    fun parseAdBreaks(playlist: String): List<MovieAdBreak> {
        val discontinuities = mutableListOf<Long>()
        var elapsedMs = 0L
        var pendingDurationMs = 0L
        for (raw in playlist.lineSequence()) {
            val line = raw.trim()
            when {
                line.startsWith("#EXTINF:") -> {
                    pendingDurationMs = line.removePrefix("#EXTINF:")
                        .substringBefore(',')
                        .trim()
                        .toDoubleOrNull()
                        ?.let { (it * 1000.0).toLong() }
                        ?: 0L
                }
                line == "#EXT-X-DISCONTINUITY" -> discontinuities += elapsedMs
                line.isNotEmpty() && !line.startsWith("#") -> {
                    elapsedMs += pendingDurationMs
                    pendingDurationMs = 0L
                }
            }
        }
        val breaks = mutableListOf<MovieAdBreak>()
        for (i in 0 until discontinuities.lastIndex) {
            val start = discontinuities[i]
            val end = discontinuities[i + 1]
            val duration = end - start
            if (duration in MIN_AD_BREAK_MS..MAX_AD_BREAK_MS) {
                breaks += MovieAdBreak(start, end)
            }
        }
        return breaks
    }
}


/**
 * 在 ExoPlayer 解析之前直接改 HLS 媒体播放列表：删掉成对 discontinuity 包住的广告
 * segments，以及广告开始的 discontinuity，保留广告结束处的 discontinuity。
 * 这样广告 segment 根本不会被加载/解码，不存在 seek 闪现，也不切正片前后画面。
 * 主播放列表（无 #EXTINF）原样返回。
 */
object MovieAdPlaylistFilter {
    private data class SegmentEntry(val extinfLine: Int, val uriLine: Int, val startMs: Long)
    private data class DiscontinuityEntry(val timeMs: Long, val line: Int)

    fun filter(playlist: String, enabled: Boolean = true): String {
        if (!enabled) return playlist
        if (!playlist.contains("#EXTINF") || !playlist.contains("#EXT-X-DISCONTINUITY")) {
            return playlist
        }
        val lines = playlist.lines()
        val segments = mutableListOf<SegmentEntry>()
        val discontinuities = mutableListOf<DiscontinuityEntry>()
        var elapsedMs = 0L
        var pendingDurationMs = 0L
        var extinfLine = -1
        for (i in lines.indices) {
            val line = lines[i].trim()
            when {
                line.startsWith("#EXTINF:") -> {
                    pendingDurationMs = parseDurationMs(line) ?: 0L
                    extinfLine = i
                }
                line == "#EXT-X-DISCONTINUITY" -> discontinuities += DiscontinuityEntry(elapsedMs, i)
                line.isNotEmpty() && !line.startsWith("#") -> {
                    segments += SegmentEntry(extinfLine, i, elapsedMs)
                    elapsedMs += pendingDurationMs
                    pendingDurationMs = 0L
                    extinfLine = -1
                }
            }
        }
        val breaks = mutableListOf<MovieAdBreak>()
        for (i in 0 until discontinuities.lastIndex) {
            val start = discontinuities[i].timeMs
            val end = discontinuities[i + 1].timeMs
            val duration = end - start
            if (duration in 1_000L..60_000L) breaks += MovieAdBreak(start, end)
        }
        if (breaks.isEmpty()) return playlist
        val removeLines = mutableSetOf<Int>()
        for (ad in breaks) {
            discontinuities.firstOrNull { it.timeMs == ad.startMs }?.let { removeLines += it.line }
            segments.filter { it.startMs >= ad.startMs - 1 && it.startMs < ad.endMs - 1 }.forEach { seg ->
                if (seg.extinfLine >= 0) removeLines += seg.extinfLine
                removeLines += seg.uriLine
            }
        }
        return lines.filterIndexed { index, _ -> index !in removeLines }.joinToString("\n")
    }

    private fun parseDurationMs(line: String): Long? = line.removePrefix("#EXTINF:")
        .substringBefore(',')
        .trim()
        .toDoubleOrNull()
        ?.let { (it * 1000.0).toLong() }
}
