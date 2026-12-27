@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package cn.mmusic.app.ui.movie

import android.graphics.Color
import android.view.TextureView
import android.widget.FrameLayout
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import cn.mmusic.app.ui.KeepScreenOnEffect
import androidx.media3.common.VideoSize
import kotlin.math.roundToInt

/**
 * 全 App 唯一的视频画面层。
 *
 * 视频页只留一个透明的 16:9 占位框；画面由这里的同一个 TextureView 渲染，
 * 位置/尺寸完全由 [VideoLayoutState] 决定（PAGE / MINI / FULLSCREEN 只改矩形，
 * 不重建播放器、不创建第二个 Surface）。
 *
 * 必须放在 AppRoot 顶层：页面切栈、最小化、切 tab 都不会销毁它。
 */
@Composable
fun VideoSurfaceLayer(modifier: Modifier = Modifier, keepScreenOn: Boolean = true) {
    val layout by VideoLayoutState.state.collectAsStateWithLifecycle()
    // 共享画面层按归属选引擎（阶段 4 / D-46）：影视 = VideoSession；音乐侧（MV/本地视频）= Playback
    val moviePlayer by VideoSession.playerFlow.collectAsStateWithLifecycle()
    val musicPlayer by cn.mmusic.app.player.Playback.playerFlow.collectAsStateWithLifecycle()
    val player = if (layout.owner == VideoOwner.MUSIC) musicPlayer else moviePlayer
    val p = player ?: return
    val density = LocalDensity.current

    // 视频宽高比：等比内切到目标区域，全屏时保留黑边，不拉伸
    var videoRatio by remember { mutableStateOf(16f / 9f) }
    // R-432：常亮由共享视频组件统一管理（不在各页面手动 set/clear）：
    // 视频在播（含缓冲中）持有，暂停/播完/离开释放；外部可传 keepScreenOn=false 关掉。
    var watching by remember(p) { mutableStateOf(isWatching(p)) }
    // R-585：监听器可能晚于首帧注册；播放器已在播放时先把占位收起，避免视频画面上的加载圈一直不消失。
    var firstFrameReady by remember(p) { mutableStateOf(p.isPlaying) }
    var artworkUrl by remember(p) { mutableStateOf(p.currentMediaItem?.mediaMetadata?.artworkUri?.toString()) }
    DisposableEffect(p) {
        watching = isWatching(p)
        val listener = object : Player.Listener {
            override fun onEvents(player: Player, events: Player.Events) {
                watching = isWatching(player)
                if (player.isPlaying) firstFrameReady = true
            }
            override fun onVideoSizeChanged(videoSize: VideoSize) {
                if (videoSize.width > 0 && videoSize.height > 0) {
                    videoRatio = videoSize.width * videoSize.pixelWidthHeightRatio / videoSize.height
                }
            }
            override fun onRenderedFirstFrame() {
                firstFrameReady = true
            }
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                firstFrameReady = false
                artworkUrl = mediaItem?.mediaMetadata?.artworkUri?.toString()
            }
        }
        p.addListener(listener)
        onDispose { p.removeListener(listener) }
    }

    // R-509：暂停后锁屏/解锁可能丢失 SurfaceTexture；回前台时重新绑定视频纹理并重贴当前帧。
    val lifecycle = androidx.compose.ui.platform.LocalLifecycleOwner.current.lifecycle
    DisposableEffect(p, lifecycle) {
        val observer = object : LifecycleEventObserver {
            override fun onStateChanged(source: LifecycleOwner, event: Lifecycle.Event) {
                if (event == Lifecycle.Event.ON_RESUME) {
                    val texture = VideoSession.textureView
                    if (texture != null) runCatching { p.setVideoTextureView(texture) }
                    if (!p.isPlaying) {
                        // 暂停→锁屏后 Surface 可能已丢；重贴时先把首帧占位恢复，
                        // 避免长时间回来仍是黑屏；真正出帧后再隐藏。
                        firstFrameReady = false
                        if (p.currentPosition > 0) runCatching { p.seekTo(p.currentPosition) }
                    }
                }
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }

    val bounds = layout.bounds
    // HIDDEN 时把画面挪出屏幕，而不是从组合里移除：避免反复 detach/attach Surface
    val visible = layout.mode != VideoLayoutMode.HIDDEN && bounds.width > 0f && bounds.height > 0f
    KeepScreenOnEffect(
        enabled = keepScreenOn && visible && watching,
        reassertKey = layout.mode,
    )
    val isMini = layout.isMini
    val areaW = if (visible) bounds.width else 1f
    val areaH = if (visible) bounds.height else 1f
    // zoom=true：裁切铺满（取较大边）；false：等比内切留黑边（取较小边）
    val fitW = if (layout.zoom) maxOf(areaW, areaH * videoRatio) else minOf(areaW, areaH * videoRatio)
    val fitH = fitW / videoRatio
    val left = if (visible) bounds.left + (areaW - fitW) / 2f else -10000f
    val top = if (visible) bounds.top + (areaH - fitH) / 2f else -10000f

    Box(modifier.fillMaxSize()) {
        key(p) {
            Box(
                Modifier
                    // 用布局位移而不是 graphicsLayer：AndroidView 的图层变换在部分设备上不跟随/滞后，
                    // 会表现为画面「重影、拖在后面」。布局位移一定跟手；拖动时播放已暂停，画面静止不会拖影。
                    .offset {
                        val drag = if (isMini) VideoLayoutState.dragOffset.value else Offset.Zero
                        IntOffset((left + drag.x).roundToInt(), (top + drag.y).roundToInt())
                    }
                    .size(with(density) { fitW.toDp() }, with(density) { fitH.toDp() })
                    // 小窗做成圆角矩形；页面/全屏保持直角
                    .clip(if (isMini) RoundedCornerShape(cn.mmusic.app.ui.theme.LocalSkinLayout.current.miniCorner.dp) else RectangleShape),
            ) {
                AndroidView(
                    factory = { ctx ->
                        FrameLayout(ctx).apply {
                            setBackgroundColor(Color.BLACK)
                            val texture = TextureView(ctx)
                            addView(texture, FrameLayout.LayoutParams(-1, -1))
                            VideoSession.textureView = texture
                            runCatching {
                                p.setVideoTextureView(texture)
                                // R-499：补帧只作为暂停状态重贴纹理的兜底；首帧画面改由封面占位，
                                // 等 onRenderedFirstFrame 后再撤掉封面，避免解码器没出帧时直接暴露黑底。
                                if (!p.isPlaying && p.currentPosition > 0) p.seekTo(p.currentPosition)
                            }
                        }
                    },
                    onRelease = {
                        VideoSession.textureView = null
                        runCatching { p.clearVideoSurface() }
                    },
                    modifier = Modifier.fillMaxSize(),
                )
                if (visible && !firstFrameReady) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        MovieCover(
                            url = artworkUrl,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                        // R-504：首帧封面同时显示旋转加载动画；第一帧渲染后整个占位一起撤掉。
                        CircularProgressIndicator(
                            modifier = Modifier.size(34.dp),
                            color = androidx.compose.ui.graphics.Color.White,
                            strokeWidth = 3.dp,
                        )
                    }
                }
            }
        }
    }
}

/** 「想播放」状态：播放/缓冲中 → true；暂停/播完/空闲 → false（缓冲时 isPlaying=false，但用户意图仍在播） */
private fun isWatching(p: Player): Boolean =
    p.playWhenReady && p.playbackState != Player.STATE_ENDED && p.playbackState != Player.STATE_IDLE
