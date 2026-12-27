package cn.mmusic.app.data.zjia

import cn.mmusic.app.data.config.AppConfig
import cn.mmusic.app.data.model.AlbumRef
import cn.mmusic.app.data.model.ArtistRef
import cn.mmusic.app.data.model.MvItem
import cn.mmusic.app.data.model.Track
import java.net.URLEncoder

/**
 * Z家（R-552）数据模型：9443 媒体站只有目录和文件，没有歌曲元数据。
 * 统一在这里转换为现有 Track / MvItem，播放仍交给唯一 Playback 核心。
 */
data class ZJiaAlbum(
    val fdir: String = "",
    val count: Int = 0,
    val furl: String = "",
    val fname: String = "",
    val pid: Long = 0,
) {
    val path: String get() = fdir.trim('/')
    val title: String get() = fdir.trim('/').substringAfterLast('/').ifBlank { fdir.trim('/') }
    // R-609：目录封面主地址 = furl 所在目录的 cover.jpg（fdir 只是相对目录名，缺 wwwvideos 根路径）；回退 furl+".jpg"
    val coverUrl: String get() = ZJiaUrls.folderCoverUrl(furl)
    val coverFallbackUrl: String get() = ZJiaUrls.mediaUrl(furl).let { if (it.isBlank()) "" else "$it.jpg" }

    /** R-610：首页「全部目录」在目录名前加序号（1-based），方便核对呈现数量。 */
    fun numberedTitle(order: Int): String = "$order. " + title.ifBlank { path }
}

data class ZJiaMedia(
    val pid: Long = 0,
    val furl: String = "",
    val fdir: String = "",
    val fname: String = "",
    val img: String = "",
) {
    val networkUrl: String get() = ZJiaUrls.mediaUrl(furl)
    val coverUrl: String get() = when {
        img.isNotBlank() -> ZJiaUrls.mediaUrl(img)
        furl.isNotBlank() -> ZJiaUrls.mediaUrl("$furl.jpg")
        else -> ""
    }
    val displayName: String get() = ZJiaMediaRules.displayName(fname.ifBlank { furl })
    val mediaType: ZJiaMediaType get() = ZJiaMediaRules.typeOf(fname.ifBlank { furl })
}

data class ZJiaHomePage(
    val albums: List<ZJiaAlbum> = emptyList(),
    val audioAlbums: List<ZJiaAlbum> = emptyList(),
    val page: Int = 0,
    val status: Int = 0,
    val message: String = "",
    val pagec: Int = 0,
)

data class ZJiaAlbumPage(
    val items: List<ZJiaMedia> = emptyList(),
    val page: Int = 1,
    val status: Int = 0,
    val message: String = "",
    val pagec: Int = 0,
)

/** 目录内实际音视频文件统计；其他文件（图片/字幕/文本等）不计入。 */
data class ZJiaDirectorySummary(
    val audioCount: Int = 0,
    val videoCount: Int = 0,
) {
    val mediaCount: Int get() = audioCount + videoCount
    val hasAudio: Boolean get() = audioCount > 0
    val hasVideo: Boolean get() = videoCount > 0
}

fun List<ZJiaMedia>.directorySummary(): ZJiaDirectorySummary {
    var audio = 0
    var video = 0
    forEach { media ->
        when (media.mediaType) {
            ZJiaMediaType.AUDIO -> audio++
            ZJiaMediaType.VIDEO -> video++
            ZJiaMediaType.UNKNOWN -> Unit
        }
    }
    return ZJiaDirectorySummary(audioCount = audio, videoCount = video)
}

data class ZJiaSearchResult(
    val albums: List<ZJiaAlbum> = emptyList(),
    val total: Int = 0,
    val status: Int = 0,
    val message: String = "",
    val pagec: Int = 0,
)

enum class ZJiaMediaType { AUDIO, VIDEO, UNKNOWN }

/** 9443 路径与封面规则（R-552）。 */
object ZJiaUrls {
    /** R-594：Z家站点不再写死；读取设置页/config.json（默认 9443）。 */
    val BASE: String get() = AppConfig.zjiaBaseUrl

    /** R-594：Z家弹幕站点；留空时跟随 Z家站点。 */
    val DANMAKU_BASE: String get() = AppConfig.zjiaDanmakuBaseUrl

    /** 所有相对路径都拼 9443；路径按段编码，保留 '/'，让中文和空格在 ExoPlayer/Coil 中可请求。 */
    fun mediaUrl(raw: String): String {
        val path = raw.trim()
        if (path.isBlank()) return ""
        if (path.startsWith("https://") || path.startsWith("http://")) return path
        val clean = path.trimStart('/')
        val encoded = clean.split('/').joinToString("/") { encodeSegment(it) }
        return "$BASE/$encoded"
    }

    /**
     * 目录默认封面：由目录内任一文件的 furl 取其父目录 + "/cover.jpg"（R-609）。
     * 例 furl=/wwwvideos3/时装秀/ISIS/x/0001-a.mp4 → https://…/wwwvideos3/时装秀/ISIS/x/cover.jpg
     * （fdir 只是 "时装秀/ISIS/x"，缺 /wwwvideos3 根 → 直接拼会 404）。取不到时 AppCover 回退 furl+".jpg"。
     */
    fun folderCoverUrl(furl: String): String {
        val clean = furl.trim().trim('/')
        if (clean.isBlank()) return ""
        val dir = clean.substringBeforeLast('/', "")
        if (dir.isBlank()) return ""
        return mediaUrl(dir + "/cover.jpg")
    }

    /** 单文件兜底封面：furl + ".jpg"。 */
    fun filePosterUrl(furl: String): String {
        val clean = furl.trim()
        if (clean.isBlank()) return ""
        return mediaUrl("$clean.jpg")
    }

    private fun encodeSegment(segment: String): String =
        URLEncoder.encode(segment, Charsets.UTF_8.name()).replace("+", "%20")
}

/** 媒体类型/URL 规则是纯逻辑，便于 JVM 单测。 */
object ZJiaMediaRules {
    private val AUDIO = setOf("mp3", "m4a", "aac", "flac", "wav", "ape", "ogg", "opus", "wma")
    private val VIDEO = setOf("mp4", "mkv", "webm", "mov", "m4v", "avi", "wmv", "flv", "ts", "mpg", "mpeg")

    fun extensionOf(name: String): String = name.substringAfterLast('.', "").lowercase()

    fun typeOf(name: String): ZJiaMediaType = when (extensionOf(name)) {
        in AUDIO -> ZJiaMediaType.AUDIO
        in VIDEO -> ZJiaMediaType.VIDEO
        else -> ZJiaMediaType.UNKNOWN
    }

    fun displayName(fileName: String): String {
        val name = fileName.trim()
        if (name.isBlank()) return ""
        val dot = name.lastIndexOf('.')
        return if (dot > 0) name.substring(0, dot) else name
    }

    fun mimeType(name: String): String? = when (extensionOf(name)) {
        "mp3" -> "audio/mpeg"
        "m4a" -> "audio/mp4"
        "aac" -> "audio/aac"
        "flac" -> "audio/flac"
        "wav" -> "audio/wav"
        "ogg" -> "audio/ogg"
        "opus" -> "audio/ogg"
        "mp4" -> "video/mp4"
        "mkv" -> "video/x-matroska"
        "webm" -> "video/webm"
        "mov" -> "video/quicktime"
        "ts" -> "video/mp2t"
        else -> null
    }

    /**
     * 生成稳定的负 id：只用于队列窗口对齐/媒体项标识，绝不拿去查网易/喜马拉雅。
     * 负值也确保 PlayerScreen/MiniPlayer 里遗留的 id>0 判断不会误触在线接口。
     */
    fun stableId(key: String): Long {
        var hash = -0x340d631b7bdddcdbL
        for (b in key.toByteArray(Charsets.UTF_8)) {
            hash = hash xor (b.toLong() and 0xffL)
            hash *= 0x100000001b3L
        }
        val positive = hash and Long.MAX_VALUE
        return -positive.coerceAtLeast(1L)
    }
}

private fun ZJiaMedia.folderTitle(): String =
    fdir.trim('/').substringAfterLast('/').ifBlank { "Z家" }

/** 目录内音频 → 唯一 Playback 队列的 Track（source=direct，只提供直链）。 */
fun ZJiaMedia.toTrack(): Track? {
    val url = networkUrl
    if (mediaType != ZJiaMediaType.AUDIO || url.isBlank()) return null
    return Track(
        id = ZJiaMediaRules.stableId(url),
        name = displayName.ifBlank { "未命名音频" },
        ar = listOf(ArtistRef(name = folderTitle())),
        al = AlbumRef(picUrl = coverUrl.takeIf { it.isNotBlank() }),
        source = Track.SOURCE_DIRECT,
        directUrl = url,
        mimeType = ZJiaMediaRules.mimeType(fname.ifBlank { furl }),
        directDirectory = fdir.trim('/').ifBlank { null },
    )
}

/** 目录内视频 → 现有视频队列的 MvItem（directUrl，由唯一视频核心播放）。 */
fun ZJiaMedia.toMvItem(): MvItem? {
    val url = networkUrl
    if (mediaType != ZJiaMediaType.VIDEO || url.isBlank()) return null
    return MvItem(
        id = ZJiaMediaRules.stableId(url),
        name = displayName.ifBlank { "未命名视频" },
        cover = coverUrl.takeIf { it.isNotBlank() },
        artistName = folderTitle(),
        isVideo = true,
        directUrl = url,
        directDirectory = fdir.trim('/').ifBlank { null },
    )
}
