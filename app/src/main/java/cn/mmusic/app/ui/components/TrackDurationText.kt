package cn.mmusic.app.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import cn.mmusic.app.data.model.Track
import cn.mmusic.app.player.MediaDurationStore

/**
 * R-565：直链音频没有 Track.dt 时按 directUrl 懒解析时长；
 * 已知时长（网易/听书/已播放/已缓存）直接显示，不再显示 00:00。
 */
@Composable
fun rememberTrackDurationText(track: Track): String {
    val url = track.directUrl
        ?.takeIf { it.isNotBlank() && track.source == Track.SOURCE_DIRECT }
    var resolvedMs by remember(track.id, url, track.dt) {
        mutableStateOf(
            if (track.dt > 0L) track.dt else url?.let { MediaDurationStore.cached(it) } ?: 0L,
        )
    }
    LaunchedEffect(track.id, url, track.dt) {
        if (track.dt > 0L || url == null) return@LaunchedEffect
        val ms = MediaDurationStore.resolve(url)
        if (ms > 0L) resolvedMs = ms
    }
    val ms = if (track.dt > 0L) track.dt else resolvedMs
    return when {
        ms > 0L -> formatPlayerTime(ms)
        url != null -> "…"
        else -> track.durationText
    }
}
