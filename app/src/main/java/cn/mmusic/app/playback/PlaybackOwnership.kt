package cn.mmusic.app.playback

import androidx.media3.common.Player

/** 媒体会话的归属方（阶段 6b / D-51）：同一时刻只有一个 Session，owner 决定它指向哪个播放器。 */
enum class PlaybackOwnerKind { AUDIO, VIDEO }

/**
 * 单会话归属状态（阶段 6b）：
 * - `PlaybackService` 是唯一的 MediaSession 宿主（前台服务 + 通知）；
 * - 音频/影视各自有 ExoPlayer，但只有一个被 Session 指向（`MediaSession.setPlayer` 切换）；
 * - 锁屏 / 通知 / 媒体键 / 车机读到的永远是当前 owner 的元数据与可控制项。
 */
object PlaybackOwnership {
    @Volatile
    var kind: PlaybackOwnerKind = PlaybackOwnerKind.AUDIO

    /** 影视的播放器（owner=VIDEO 时 Session 指向它） */
    @Volatile
    var videoPlayer: Player? = null

    val isVideo: Boolean get() = kind == PlaybackOwnerKind.VIDEO
}
