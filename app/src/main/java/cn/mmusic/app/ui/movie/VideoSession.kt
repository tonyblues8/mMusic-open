@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package cn.mmusic.app.ui.movie

import android.content.Context
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * 影视视频的单一播放器会话。
 * 页面只挂载/卸载画面，不自己创建播放器；后续悬浮窗也复用同一个实例。
 */
object VideoSession {
    private var player: ExoPlayer? = null
    private val _player = MutableStateFlow<ExoPlayer?>(null)
    val playerFlow: StateFlow<ExoPlayer?> = _player

    private var owner: Any? = null

    fun ensure(context: Context, token: Any? = null): ExoPlayer {
        player?.let { existing ->
            if (token != null) owner = token
            return existing
        }
        // 共享底座的引擎工厂（阶段 3 / D-46）：HTTP 头统一由 PlaybackEngines 处理
        return cn.mmusic.app.playback.PlaybackEngines.buildVideo(context)
            .also { player = it; owner = token; _player.value = it }
    }

    /** 唯一的渲染 TextureView（拖动小窗时抓静态帧用） */
    @Volatile
    var textureView: android.view.TextureView? = null

    fun current(): ExoPlayer? = player

    /**
     * 只释放「当前持有者」的播放器：老页面被销毁时不能把新页面刚建好的实例放掉。
     * 不传 token 表示无条件释放（小窗关闭）。
     */
    fun release(token: Any? = null) {
        if (token != null && owner !== token) return
        player?.release()
        player = null
        owner = null
        _player.value = null
    }
}
