package cn.mmusic.app.player

import android.content.Context
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class VoiceState(
    val url: String? = null,
    val playing: Boolean = false,
    val preparing: Boolean = false,
    val prepared: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val failed: Boolean = false,
)

/**
 * 语音预览通道（评论里的语音）——属于音频核心 `Playback` 体系，UI 不再自己 new ExoPlayer（阶段 2 / R-406）。
 *
 * 为什么不复用主引擎：主引擎的队列/MediaSession/歌词元数据是用户正在听的歌，插一条评论语音会打断队列与会话。
 * 这里做成「音频核心内的轻量预览通道」：不建通知、不建会话、不进队列；开始语音前暂停主播放，结束后按原状态恢复。
 * 仍然是懒加载：只有真的点了语音才创建播放器；评论页关闭时释放。
 */
object VoicePreview {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var exo: ExoPlayer? = null
    private var ticker: Job? = null
    private var resumeMain = false

    private val _state = MutableStateFlow(VoiceState())
    val state: StateFlow<VoiceState> = _state

    /** 点击：同一条 → 播放/暂停；换一条 → 先停旧的再准备新的 */
    fun toggle(context: Context, url: String, durationHintMs: Long = 0L) {
        if (url.isBlank()) return
        val cur = _state.value
        if (cur.url == url && exo != null) {
            if (cur.playing) {
                exo?.pause()
                playState(playing = false)
                resumeMainIfNeeded()
            } else {
                pauseMainIfNeeded()
                exo?.play()
                playState(playing = true)
            }
            return
        }
        // 换一条：先把旧的停掉（不恢复主播放，等新语音播完再恢复）
        if (exo != null) exo?.stop()
        val p = exo ?: run {
            val created = ExoPlayer.Builder(context.applicationContext).build()
            created.addListener(object : Player.Listener {
                override fun onPlaybackStateChanged(state: Int) {
                    when (state) {
                        Player.STATE_READY -> _state.value = _state.value.copy(
                            preparing = false, prepared = true,
                            durationMs = if (created.duration > 0) created.duration else _state.value.durationMs,
                        )
                        Player.STATE_ENDED -> {
                            _state.value = _state.value.copy(playing = false, positionMs = 0L)
                            resumeMainIfNeeded()
                        }
                    }
                }

                override fun onIsPlayingChanged(isPlaying: Boolean) {
                    _state.value = _state.value.copy(playing = isPlaying)
                }

                override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                    _state.value = _state.value.copy(failed = true, preparing = false, playing = false)
                }
            })
            exo = created
            created
        }
        pauseMainIfNeeded()
        _state.value = VoiceState(url = url, preparing = true, durationMs = durationHintMs)
        p.setMediaItem(MediaItem.fromUri(url))
        p.prepare()
        p.playWhenReady = true
        startTicker()
    }

    /** 离开评论页：停掉、释放，并按需要恢复主播放 */
    fun stop() {
        exo?.let {
            it.pause()
            it.release()
        }
        exo = null
        ticker?.cancel()
        ticker = null
        resumeMainIfNeeded()
        _state.value = VoiceState()
    }

    private fun startTicker() {
        ticker?.cancel()
        ticker = scope.launch {
            while (isActive) {
                delay(200)
                val p = exo ?: break
                _state.value = _state.value.copy(playing = p.isPlaying, positionMs = p.currentPosition.coerceAtLeast(0L))
            }
        }
    }

    private fun playState(playing: Boolean) {
        _state.value = _state.value.copy(playing = playing)
    }

    private fun pauseMainIfNeeded() {
        // 已经因为语音暂停过主播放：保留“结束后要恢复”的标记，别被第二次覆盖成 false
        if (!resumeMain) {
            resumeMain = Playback.state.value.isPlaying
            if (resumeMain) Playback.pauseForVideo()
        }
    }

    private fun resumeMainIfNeeded() {
        if (resumeMain) {
            resumeMain = false
            Playback.resumeAfterVoice()
        }
    }
}
