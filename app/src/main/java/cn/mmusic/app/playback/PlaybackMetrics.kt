package cn.mmusic.app.playback

import android.os.SystemClock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * 首帧 / 重缓冲指标（阶段 8 验收项）：
 * - `firstFrameMs`：从本次起播请求到第一帧渲染；
 * - `rebufferCount/rebufferMs`：起播之后重新缓冲的次数与累计时长（首次起播的缓冲不算重缓冲）。
 * 纯内存、可注入时间，方便 JVM 单测；设置页「播放诊断」展示。
 */
object PlaybackMetrics {
    data class Snapshot(
        val firstFrameMs: Long? = null,
        val rebufferCount: Int = 0,
        val rebufferMs: Long = 0L,
        val playStartedAt: Long? = null,
    )

    private val _state = MutableStateFlow(Snapshot())
    val state: StateFlow<Snapshot> = _state

    private var rebufferStart: Long? = null

    /** 新的起播请求：重置首帧/重缓冲统计 */
    fun beginPlay(now: Long = SystemClock.elapsedRealtime()) {
        rebufferStart = null
        _state.value = Snapshot(playStartedAt = now)
    }

    /** 第一帧渲染：只在本次起播后第一次生效 */
    fun onFirstFrame(now: Long = SystemClock.elapsedRealtime()) {
        val s = _state.value
        if (s.firstFrameMs != null) return
        val started = s.playStartedAt ?: return
        _state.value = s.copy(firstFrameMs = (now - started).coerceAtLeast(0L))
    }

    /** 开始缓冲：首帧之后才算「重缓冲」 */
    fun onBufferingStart(now: Long = SystemClock.elapsedRealtime()) {
        val s = _state.value
        if (s.firstFrameMs == null || rebufferStart != null) return
        rebufferStart = now
        _state.value = s.copy(rebufferCount = s.rebufferCount + 1)
    }

    /** 缓冲结束：累计重缓冲时长 */
    fun onBufferingEnd(now: Long = SystemClock.elapsedRealtime()) {
        val start = rebufferStart ?: return
        rebufferStart = null
        val s = _state.value
        _state.value = s.copy(rebufferMs = s.rebufferMs + (now - start).coerceAtLeast(0L))
    }

    fun reset() {
        rebufferStart = null
        _state.value = Snapshot()
    }
}
