package cn.mmusic.app.playback

import android.content.Context
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import cn.mmusic.app.data.config.AppConfig

/**
 * 共享底座的引擎工厂（阶段 3 / D-46）：两个核心都从这里创建 ExoPlayer，
 * 统一 HTTP 头 / 播放结束行为；音频侧只额外传渲染器。行为与抽取前一致。
 */
object PlaybackEngines {
    /** 影视 / 视频核心：带 Referer/UA、播完暂停（下一集由页面决定） */
    fun buildVideo(context: Context): ExoPlayer {
        val headers = buildMap {
            put("User-Agent", "Mozilla/5.0 (Linux; Android 13) mMusic")
            if (AppConfig.movieReferer) {
                put("Referer", AppConfig.movieBaseUrl.trimEnd('/') + "/")
            }
        }
        val http = DefaultHttpDataSource.Factory().setDefaultRequestProperties(headers)
        // 阶段 8：视频分段磁盘缓存（LRU，按 config.cache 限制）；缓存不可用时自动退回直连
        val cache = cn.mmusic.app.playback.PlaybackCache.video(context)
        val dataSource: androidx.media3.datasource.DataSource.Factory = if (cache != null) {
            androidx.media3.datasource.cache.CacheDataSource.Factory()
                .setCache(cache)
                .setUpstreamDataSourceFactory(http)
                .setFlags(androidx.media3.datasource.cache.CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
        } else {
            http
        }
        // 影视 HLS 在 parser 层直接剔除广告 segments；MV/本地视频走另一条音频引擎，不受影响。
        val hlsFactory = HlsMediaSource.Factory(dataSource)
            .setPlaylistParserFactory(
                cn.mmusic.app.data.movie.MovieAdHlsPlaylistParserFactory {
                    cn.mmusic.app.data.SkipSettings.movieAdSkip(context)
                },
            )
        val sourceFactory = cn.mmusic.app.data.movie.MovieMediaSourceFactory(
            hlsFactory,
            DefaultMediaSourceFactory(dataSource),
        )
        val player = ExoPlayer.Builder(context)
            .setMediaSourceFactory(sourceFactory)
            .setPauseAtEndOfMediaItems(true)
            .build()
        // 阶段 8：下一集预载（播放列表里后面的 item 预载一定时长，配合上面的缓存复用）
        runCatching {
            player.setPreloadConfiguration(ExoPlayer.PreloadConfiguration(20_000_000L))
        }
        return player
    }

    /** 音频核心：渲染器由调用方给（人声消除），不设置影视的 Referer */
    fun buildAudio(
        context: Context,
        renderersFactory: androidx.media3.exoplayer.RenderersFactory,
    ): ExoPlayer {
        // R-630：在请求真正发出前把快过期的电台 token 换新，避免 HLS 刷新撞 401 断播。
        val dataSource = cn.mmusic.app.data.radio.RadioTokenDataSourceFactory(
            context,
            DefaultDataSource.Factory(context, DefaultHttpDataSource.Factory()),
        )
        return ExoPlayer.Builder(context)
            .setRenderersFactory(renderersFactory)
            .setMediaSourceFactory(DefaultMediaSourceFactory(dataSource))
            .build()
    }
}
