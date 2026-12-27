package cn.mmusic.app.ui.mv

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * 全局 MV/视频播放状态（R-173 公共组件的配套状态）。
 * 任何页面只要使用 MvScreen 播放 MV/视频，就自动进入 active 状态；
 * AppRoot 据此隐藏底部小播放条/底栏，不再按 Route 类型逐个判断。
 */
object MvPlaybackState {
    private var owners = 0
    var active by mutableStateOf(false)
        private set
    var fullscreen by mutableStateOf(false)

    /** R-213：内嵌评论面板打开时隐藏底部 5 个 tab，输入框才能贴底/贴键盘 */
    var commentsOpen by mutableStateOf(false)

    fun enter() {
        owners += 1
        active = true
    }

    fun exit() {
        owners = (owners - 1).coerceAtLeast(0)
        if (owners == 0) {
            active = false
            fullscreen = false
            commentsOpen = false
        }
    }
}
