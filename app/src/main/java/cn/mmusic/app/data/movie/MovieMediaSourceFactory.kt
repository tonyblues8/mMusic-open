@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package cn.mmusic.app.data.movie

import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.drm.DrmSessionManagerProvider
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy

/**
 * 影视视频专用媒体源工厂：HLS 走带广告过滤 parser 的 HlsMediaSource，其余走默认工厂。
 * MV/本地视频仍用音频侧的 buildAudio，不受影响。
 */
class MovieMediaSourceFactory(
    private val hls: HlsMediaSource.Factory,
    private val fallback: DefaultMediaSourceFactory,
) : MediaSource.Factory {
    override fun getSupportedTypes(): IntArray = fallback.supportedTypes

    override fun createMediaSource(mediaItem: MediaItem): MediaSource {
        val uri = mediaItem.localConfiguration?.uri?.toString()
        return if (isHlsUri(uri)) {
            hls.createMediaSource(mediaItem)
        } else {
            fallback.createMediaSource(mediaItem)
        }
    }


    override fun setDrmSessionManagerProvider(provider: DrmSessionManagerProvider): MediaSource.Factory {
        hls.setDrmSessionManagerProvider(provider)
        fallback.setDrmSessionManagerProvider(provider)
        return this
    }

    override fun setLoadErrorHandlingPolicy(policy: LoadErrorHandlingPolicy): MediaSource.Factory {
        hls.setLoadErrorHandlingPolicy(policy)
        fallback.setLoadErrorHandlingPolicy(policy)
        return this
    }
}

/** R-526 格式矩阵：只有 .m3u8（含 query）走广告过滤 HLS；MP4/本地/无 URI 走默认工厂。 */
internal fun isHlsUri(uri: String?): Boolean =
    uri?.substringBefore('?')?.endsWith(".m3u8", ignoreCase = true) == true
