package cn.mmusic.app.ui.movie

/**
 * R-437：影视播放页控制层的自动隐藏条件。
 *
 * 片头/片尾设置弹窗打开时（[skipDialogOpen]）不能自动隐藏控制层——弹窗挂在控制层里，
 * 控制层一收起，用户还没设置完弹窗就跟着消失。弹幕面板/拖动进度/定位时同样不隐藏。
 */
object MovieControlsAutoHide {
    fun shouldSchedule(
        controlsVisible: Boolean,
        playing: Boolean,
        showDanmakuPanel: Boolean,
        sliderDragging: Boolean,
        seeking: Boolean,
        skipDialogOpen: Boolean,
    ): Boolean = controlsVisible && playing && !showDanmakuPanel && !sliderDragging && !seeking && !skipDialogOpen
}
