package cn.mmusic.app.ui.player

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import cn.mmusic.app.player.Playback
import cn.mmusic.app.ui.components.VideoSeekBox

/**
 * 音乐侧视频（MV / 本地视频 / 音乐播放页的视频模式）的「叠层」（阶段 4b / D-46）：
 * 全局画面层在 zIndex 2.5，压在内容层(2)之上，所以原来画在页面里的控件/提示/点击都会被盖住；
 * 这里把叠层提到 2.8（与影视播放器层同层），承载「轻点退出全屏」+ 横向快进退。
 *
 * 页面只负责上报画面矩形与登记退出动作（[MusicVideoOverlayState]），叠层由 AppRoot 统一渲染。
 */
object MusicVideoOverlayState {
    /** 非空 = 当前有音乐侧视频叠层；值 = 点画面/提示要执行的动作（退出全屏） */
    val exitAction = mutableStateOf<(() -> Unit)?>(null)
}

@Composable
fun MusicVideoOverlay(
    onExit: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // 横向拖动快退/快进仍由 VideoSeekBox 提供；它本来就在页面里，现在挪到叠层上
    VideoSeekBox(
        player = { Playback.exoPlayer },
        modifier = modifier.fillMaxSize(),
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .clickable { onExit() },
        )
        Text(
            "轻点退出全屏",
            style = MaterialTheme.typography.labelMedium,
            color = Color.White.copy(alpha = 0.6f),
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 24.dp),
        )
    }
}
