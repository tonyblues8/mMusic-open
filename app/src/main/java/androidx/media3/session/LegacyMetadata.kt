@file:androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])

package androidx.media3.session

import androidx.media3.session.legacy.MediaMetadataCompat

/**
 * Media3 的公开 Player 没有 setMetadata，但锁屏/车机读的是底层 MediaSession 的 metadata。
 * getSessionCompat 是包内可见，这里用同包桥接只更新会话元数据，不替换 MediaItem、不打断播放。
 */
@android.annotation.SuppressLint("RestrictedApi")
fun MediaSession.setLegacyMetadataCover(metadata: MediaMetadataCompat) {
    sessionCompat.setMetadata(metadata)
}
