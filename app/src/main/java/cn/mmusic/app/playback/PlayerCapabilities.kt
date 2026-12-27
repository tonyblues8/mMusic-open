package cn.mmusic.app.playback

import cn.mmusic.app.data.SkipModule

/**
 * 播放模块（R-421 扩展 / R-430）：能力表覆盖音乐、MV、影视、听书；以后加模块只加一项。
 * 与 [SkipModule] 的区别：SkipModule 只管片头片尾秒数存储，这里管「这个模块支持哪些公共播放能力」。
 */
enum class PlayerModule { MUSIC, MV, MOVIE, AUDIOBOOK, DIRECT_AUDIO }

/** 一个模块支持哪些公共播放能力；共享组件据此决定是否渲染对应控件（R-421 / R-430）。 */
data class ModuleCapabilities(
    /** 片头片尾跳过（长内容） */
    val skip: Boolean = false,
    /** 倍速 */
    val speed: Boolean = false,
    /** 音质/清晰度选择 */
    val quality: Boolean = false,
    /** 弹幕 */
    val danmaku: Boolean = false,
    /** 歌词 */
    val lyrics: Boolean = false,
    /** 断点续播（总开关仍是「连续播放」；这里只表示模块有没有这个概念） */
    val resume: Boolean = false,
    /** 播完自动下一个（受「连续播放」控制） */
    val autoNext: Boolean = false,
    /** 队列/选集 */
    val playlist: Boolean = false,
)

object PlayerCapabilities {
    fun of(module: PlayerModule): ModuleCapabilities = when (module) {
        PlayerModule.MUSIC -> ModuleCapabilities(
            speed = true, quality = true, lyrics = true, resume = true, autoNext = true, playlist = true,
        )
        PlayerModule.MV -> ModuleCapabilities(speed = true, autoNext = true)
        PlayerModule.MOVIE -> ModuleCapabilities(
            skip = true, speed = true, danmaku = true, resume = true, autoNext = true, playlist = true,
        )
        PlayerModule.AUDIOBOOK -> ModuleCapabilities(
            skip = true, speed = true, resume = true, autoNext = true, playlist = true,
        )
        // Z家 直链（R-552/R-556）：有片头片尾跳过/倍速/队列；没有歌词、音质、收藏/评论等网易专属能力。
        PlayerModule.DIRECT_AUDIO -> ModuleCapabilities(
            skip = true, speed = true, autoNext = true, playlist = true,
        )
    }

    fun playerModule(skipModule: SkipModule): PlayerModule = when (skipModule) {
        SkipModule.MOVIE -> PlayerModule.MOVIE
        SkipModule.AUDIOBOOK -> PlayerModule.AUDIOBOOK
        SkipModule.ZJIA -> PlayerModule.DIRECT_AUDIO
    }

    /**
     * 兼容旧入口：片头片尾跳过只适用于"长内容"（影视、听书、Z家音频）。
     * 音乐单曲太短、MV 也短 → 不显示「头/尾」按钮（用户确认；Z家音频为 R-556 扩展）。
     */
    fun supportsSkip(module: SkipModule): Boolean = of(playerModule(module)).skip

    /** 共享倍速控件是否显示（音乐/影视/MV/听书） */
    fun supportsSpeed(module: PlayerModule): Boolean = of(module).speed
}
