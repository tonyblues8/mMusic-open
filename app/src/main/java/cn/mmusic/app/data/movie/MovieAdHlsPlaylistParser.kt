@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package cn.mmusic.app.data.movie

import android.net.Uri
import androidx.media3.exoplayer.hls.playlist.HlsMediaPlaylist
import androidx.media3.exoplayer.hls.playlist.HlsMultivariantPlaylist
import androidx.media3.exoplayer.hls.playlist.HlsPlaylist
import androidx.media3.exoplayer.hls.playlist.HlsPlaylistParser
import androidx.media3.exoplayer.hls.playlist.HlsPlaylistParserFactory
import androidx.media3.exoplayer.upstream.ParsingLoadable
import java.io.InputStream

/**
 * 在官方 HLS parser 之前过滤媒体播放列表：广告 segments 不进入 ExoPlayer，
 * 因此没有运行时 seek，也不会闪广告帧。主播放列表/无广告 playlist 原样解析。
 */
class MovieAdHlsPlaylistParserFactory(
    private val enabled: () -> Boolean,
) : HlsPlaylistParserFactory {
    override fun createPlaylistParser(): ParsingLoadable.Parser<HlsPlaylist> =
        MovieAdHlsPlaylistParser(HlsPlaylistParser(), enabled)

    override fun createPlaylistParser(
        multivariantPlaylist: HlsMultivariantPlaylist,
        previousMediaPlaylist: HlsMediaPlaylist?,
    ): ParsingLoadable.Parser<HlsPlaylist> =
        MovieAdHlsPlaylistParser(
            if (previousMediaPlaylist != null) {
                HlsPlaylistParser(multivariantPlaylist, previousMediaPlaylist)
            } else {
                HlsPlaylistParser()
            },
            enabled,
        )
}

private class MovieAdHlsPlaylistParser(
    private val delegate: HlsPlaylistParser,
    private val enabled: () -> Boolean,
) : ParsingLoadable.Parser<HlsPlaylist> {
    override fun parse(uri: Uri, input: InputStream): HlsPlaylist {
        if (!enabled()) return delegate.parse(uri, input)
        val text = input.readBytes().toString(Charsets.UTF_8)
        val filtered = MovieAdPlaylistFilter.filter(text)
        return delegate.parse(uri, filtered.byteInputStream(Charsets.UTF_8))
    }
}
