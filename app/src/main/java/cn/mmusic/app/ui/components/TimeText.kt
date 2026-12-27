package cn.mmusic.app.ui.components

import java.util.Locale

/** 公共时间格式（音频播放页/听书历史等）：不足 1 小时 mm:ss，超过 1 小时 h:mm:ss。 */
fun formatPlayerTime(ms: Long): String {
    val totalSeconds = ms.coerceAtLeast(0) / 1000
    val h = totalSeconds / 3600
    val m = (totalSeconds % 3600) / 60
    val s = totalSeconds % 60
    return if (h > 0) String.format(Locale.US, "%d:%02d:%02d", h, m, s)
    else String.format(Locale.US, "%d:%02d", m, s)
}
