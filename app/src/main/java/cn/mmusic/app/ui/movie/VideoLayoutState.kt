package cn.mmusic.app.ui.movie

import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** 小窗圆角（视频层和按钮层必须用同一个值，否则边会错位） */
internal val MINI_CORNER = 12.dp

enum class VideoLayoutMode {
    HIDDEN,
    PAGE,
    MINI,
    FULLSCREEN,
}

/** 画面归属：影视（VideoSession）还是音乐侧（MV/本地视频，Playback 的引擎） */
enum class VideoOwner { MOVIE, MUSIC }

/**
 * 视频渲染层的唯一布局状态。
 *
 * [bounds] 用 Compose 根坐标（px），由视频页的 16:9 占位框通过 onGloballyPositioned 上报；
 * 小窗位置也写在这里，保证「视频画面」和「小窗按钮层」永远同一矩形。
 */
data class VideoLayout(
    val mode: VideoLayoutMode = VideoLayoutMode.HIDDEN,
    /** 谁的画面：影视 / 音乐侧（MV、本地视频）。阶段 4 起表面层按归属选引擎 */
    val owner: VideoOwner = VideoOwner.MOVIE,
    val bounds: Rect = Rect.Zero,
    val isPaused: Boolean = false,
    /** 画面铺满方式：false=等比内切留黑边（影视/横屏）；true=裁切铺满（MV 竖屏、音乐全屏） */
    val zoom: Boolean = false,
    /** 切到别的 tab 前记住的模式；回到影视 tab 时恢复 */
    val suspendedMode: VideoLayoutMode = VideoLayoutMode.HIDDEN,
) {
    val visible: Boolean get() = mode != VideoLayoutMode.HIDDEN
    val isMini: Boolean get() = mode == VideoLayoutMode.MINI
    val hasBounds: Boolean get() = bounds.width > 0f && bounds.height > 0f
}

object VideoLayoutState {
    private val _state = MutableStateFlow(VideoLayout())
    val state: StateFlow<VideoLayout> = _state.asStateFlow()

    /**
     * 拖动/甩动过程中的实时位移（px）。
     * 只给视频层和小窗按钮层在绘制阶段读，拖动时不触发 AppRoot 重组，否则会掉帧+残影。
     */
    val dragOffset: MutableState<Offset> = mutableStateOf(Offset.Zero)

    /**
     * 挂起期间（切到其他 tab）忽略页面的模式上报，只更新矩形，
     * 否则隐藏着的视频页会把画面重新显示出来。
     */
    private fun show(mode: VideoLayoutMode, bounds: Rect, owner: VideoOwner, zoom: Boolean) = _state.update {
        // 只有影视的画面参与“切 tab 挂起”逻辑；音乐侧（MV/本地视频）不走小窗/切 tab 挂起
        if (owner == VideoOwner.MOVIE && it.suspendedMode != VideoLayoutMode.HIDDEN) {
            it.copy(bounds = bounds)
        } else {
            it.copy(mode = mode, bounds = bounds, owner = owner, zoom = zoom)
        }
    }

    fun showPage(bounds: Rect, owner: VideoOwner = VideoOwner.MOVIE, zoom: Boolean = false) =
        show(VideoLayoutMode.PAGE, bounds, owner, zoom)

    fun showFullscreen(bounds: Rect, owner: VideoOwner = VideoOwner.MOVIE, zoom: Boolean = false) =
        show(VideoLayoutMode.FULLSCREEN, bounds, owner, zoom)

    /** 用户主动进入小窗；不受挂起影响 */
    fun showMini(bounds: Rect) = _state.update {
        it.copy(mode = VideoLayoutMode.MINI, bounds = bounds, suspendedMode = VideoLayoutMode.HIDDEN)
    }

    /** 拖动小窗时更新位置；只有真在小窗状态才生效 */
    fun moveMini(bounds: Rect) = _state.update {
        if (it.mode == VideoLayoutMode.MINI) it.copy(bounds = bounds) else it
    }

    /** 隐藏；传 owner 时只有当前画面属于它才隐藏（音乐页退出别把影视小窗弄没了，反之亦然） */
    fun hide(owner: VideoOwner? = null) = _state.update {
        if (owner != null && it.owner != owner) {
            it
        } else {
            it.copy(mode = VideoLayoutMode.HIDDEN, suspendedMode = VideoLayoutMode.HIDDEN)
        }
    }

    /** 切到其他 tab：记下当前模式，画面隐藏（只对影视画面生效；音乐侧画面不走挂起） */
    fun suspendVideo() = _state.update {
        if (it.owner != VideoOwner.MOVIE) return@update it
        val keep = if (it.mode != VideoLayoutMode.HIDDEN) it.mode else it.suspendedMode
        it.copy(mode = VideoLayoutMode.HIDDEN, suspendedMode = keep)
    }

    /** 切回影视 tab：恢复切走前的模式（PAGE / MINI / FULLSCREEN） */
    fun resumeVideo() = _state.update {
        if (it.owner != VideoOwner.MOVIE) return@update it
        if (it.suspendedMode == VideoLayoutMode.HIDDEN || !it.hasBounds) {
            it.copy(suspendedMode = VideoLayoutMode.HIDDEN)
        } else {
            it.copy(mode = it.suspendedMode, suspendedMode = VideoLayoutMode.HIDDEN)
        }
    }

    fun setPaused(paused: Boolean) = _state.update { it.copy(isPaused = paused) }


    /** 关闭播放（释放播放器 / 退出视频页） */
    fun reset() {
        dragOffset.value = Offset.Zero
        _state.value = VideoLayout()
    }
}
