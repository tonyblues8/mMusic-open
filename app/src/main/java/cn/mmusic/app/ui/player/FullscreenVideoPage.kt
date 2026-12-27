package cn.mmusic.app.ui.player

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import cn.mmusic.app.ui.movie.VideoLayoutState
import cn.mmusic.app.ui.movie.VideoOwner

/**
 * 视频全屏页（R-181：从 PlayerScreen 抽出）：横屏 + 沉浸，点任意处或返回退出。
 *
 * 阶段 4b：画面不再用页面自己的 SurfaceView，而是交给全局唯一的共享画面层
 * （`VideoLayoutState.showFullscreen(bounds, owner = MUSIC)` → AppRoot 的 TextureView）；
 * 「轻点退出全屏」与横向快进退在 [MusicVideoOverlay]（叠层 2.8）里，页面这里只上报矩形 + 登记退出动作。
 */
@Composable
internal fun FullscreenVideoPage(onExit: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val activity = context as? android.app.Activity
    val view = androidx.compose.ui.platform.LocalView.current
    androidx.activity.compose.BackHandler { onExit() }

    DisposableEffect(Unit) {
        val original = activity?.requestedOrientation
        runCatching { activity?.requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE }
        val controller = activity?.window?.let {
            androidx.core.view.WindowCompat.getInsetsController(it, view)
        }
        controller?.systemBarsBehavior =
            androidx.core.view.WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller?.hide(androidx.core.view.WindowInsetsCompat.Type.systemBars())
        onDispose {
            runCatching { activity?.requestedOrientation = original ?: android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED }
            controller?.show(androidx.core.view.WindowInsetsCompat.Type.systemBars())
        }
    }

    DisposableEffect(Unit) {
        MusicVideoOverlayState.exitAction.value = onExit
        onDispose {
            MusicVideoOverlayState.exitAction.value = null
            VideoLayoutState.hide(VideoOwner.MUSIC)
        }
    }

    // 只上报全屏矩形（全屏 = 整个根）；画面由共享画面层渲染
    Box(
        Modifier
            .fillMaxSize()
            .onGloballyPositioned {
                VideoLayoutState.showFullscreen(it.boundsInRoot(), owner = VideoOwner.MUSIC, zoom = true)
            },
    )
}
