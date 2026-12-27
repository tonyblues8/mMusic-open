package cn.mmusic.app.playback

/**
 * 片头/片尾跳过判定（R-418，纯函数、JVM 单测）：
 * 0.9.365 起没有「自动跳过」总开关——**秒数 > 0 即生效**（秒数按模块存，见 SkipSettings）。
 */
object SkipPolicy {
    /** 片头：当前进度还在片头秒数内 → 返回应跳到的毫秒；否则 null */
    fun introSeekTarget(positionMs: Long, introSeconds: Int): Long? {
        if (introSeconds <= 0) return null
        val target = introSeconds.toLong() * 1000L
        return if (positionMs < target) target else null
    }

    /** 片尾：进度进入最后 outroSeconds（时长未知/为 0 时不动）→ true */
    fun shouldSkipOutro(positionMs: Long, durationMs: Long, outroSeconds: Int): Boolean {
        if (outroSeconds <= 0 || durationMs <= 0L) return false
        return positionMs >= durationMs - outroSeconds.toLong() * 1000L
    }
}
