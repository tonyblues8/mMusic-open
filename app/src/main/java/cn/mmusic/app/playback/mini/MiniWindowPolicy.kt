package cn.mmusic.app.playback.mini

/**
 * 小窗可见性策略（阶段 5）：两种式样共用一套判断，避免「音乐条/影视小窗」各自写 if 导致规则不一致。
 * 纯函数，方便单测。
 */
object MiniWindowPolicy {

    /**
     * 音频小播放条（DOCKED 式样）是否显示：
     * 有歌 + 当前页面属于音乐模块 + 不在音乐播放页 + MV 没在播 + 键盘没弹 + 页面不是沉浸态。
     * R-434：只认「音乐模块」；我的/影视/其它模块的页面一律不显示（由 Route.module 判定）。
     */
    fun showAudioMini(
        hasTrack: Boolean,
        onPlayerPage: Boolean,
        inMusicModule: Boolean,
        mvActive: Boolean,
        imeVisible: Boolean,
        immersive: Boolean,
    ): Boolean = hasTrack && inMusicModule && !onPlayerPage && !mvActive && !imeVisible && !immersive

    /**
     * 听书迷你条（R-463）是否显示：仅听书模块、非听书播放页；不与音乐条同时出现。
     * 具体“当前是不是听书来源”由调用方传入 hasTrack。
     */
    fun showListenMini(
        hasTrack: Boolean,
        onListenPlayerPage: Boolean,
        inListenModule: Boolean,
        mvActive: Boolean,
        imeVisible: Boolean,
        immersive: Boolean,
    ): Boolean = hasTrack && inListenModule && !onListenPlayerPage && !mvActive && !imeVisible && !immersive

    /** 影视小窗（FLOATING 式样）是否显示：只有布局状态是 MINI 时才显示 */
    fun showVideoMini(isMini: Boolean): Boolean = isMini

    /** 底栏（迷你条 + 5 个 tab）是否显示：键盘弹出或沉浸态都不显示 */
    fun showBottomArea(imeVisible: Boolean, immersive: Boolean): Boolean = !imeVisible && !immersive
}
