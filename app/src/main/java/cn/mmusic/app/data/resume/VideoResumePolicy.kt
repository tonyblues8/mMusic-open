package cn.mmusic.app.data.resume

/**
 * R-587/R-589：普通影视与 Z家直链视频共用的续播位置策略。
 *
 * - 开头 1 秒内：从头
 * - 时长未知：无法判断是否接近结尾，从头
 * - 距结尾 5 秒内：从头，避免短视频一打开就自动下一集
 */
object VideoResumePolicy {
    const val TAIL_MS = 5_000L

    fun resumeMs(positionMs: Long, durationMs: Long): Long {
        if (positionMs <= 1_000L) return 0L
        if (durationMs <= 0L) return 0L
        if (positionMs >= durationMs - TAIL_MS) return 0L
        return positionMs
    }

    /**
     * R-596：显式续播入口（首页「继续观看」/观看历史）已经明确给出用户看到的位置。
     * 旧影视历史 durationMs=0 时也必须按这个位置续播（不能因为“不知道结尾”就丢掉 23:30）。
     * duration 已知时仍保留尾 5 秒从头保护；开头 1 秒内仍从头。
     */
    fun explicitResumeMs(positionMs: Long, durationMs: Long): Long {
        if (positionMs <= 1_000L) return 0L
        if (durationMs > 0L && positionMs >= durationMs - TAIL_MS) return 0L
        return positionMs
    }
}
