package cn.mmusic.app.playback

/**
 * R-436：冷启动快照恢复门禁。
 *
 * 原门禁只看网易云 Cookie（`CookieStore.isLoggedIn`）；用户登录自有的 mMusic 账号后，
 * 在线歌曲已经能通过 `/song/url/match` 播全曲，但网易云没登录时快照仍不会恢复。
 * 现在网易云或 mMusic 任一登录即可恢复（恢复后 URL 解析仍由 TrackResolver 自己判断权限）。
 */
object SnapshotRestorePolicy {
    fun canRestore(neteaseLoggedIn: Boolean, maccmsLoggedIn: Boolean): Boolean =
        neteaseLoggedIn || maccmsLoggedIn
}
