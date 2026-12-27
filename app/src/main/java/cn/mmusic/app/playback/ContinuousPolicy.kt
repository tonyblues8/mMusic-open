package cn.mmusic.app.playback

/**
 * 「连续播放」的判定（R-417，纯函数、JVM 单测）：
 * - 总开关（`defaults.continuousPlayback`，默认开）是唯一用户设置；
 * - 显式整段入口（「播放全部 / 电台」= explicitSession；「继续观看 / 历史」= explicitEntry）优先，关了也连续/续播；
 * - 影视播放器用 [pauseAtEnd]：关闭连续播放时每集播完停在结尾。
 */
object ContinuousPolicy {
    /** 播完当前是否自动接下一个：显式整段 > 总开关 */
    fun autoContinue(explicitSession: Boolean, setting: Boolean): Boolean = explicitSession || setting

    /** 是否自动从上次位置继续：总开关 或 显式继续观看/历史入口 */
    fun autoResume(setting: Boolean, explicitEntry: Boolean): Boolean = setting || explicitEntry

    /** 播放器 pauseAtEndOfMediaItems 的取值（关连续播放 → true = 每首/每集播完停住） */
    fun pauseAtEnd(setting: Boolean): Boolean = !setting

    /** 是否自动接下一集/下一首（影视片尾自动跳下一集也走这里）：有下一项 且 连续播放开 */
    fun autoNextEpisode(hasNext: Boolean, setting: Boolean): Boolean = hasNext && setting
}
