package cn.mmusic.app.data

import android.content.ContentUris
import android.content.Context
import android.os.Build
import android.provider.MediaStore
import cn.mmusic.app.data.model.Track

/**
 * 把 `Music/mMusic/video` 下已有的视频文件同步进「下载管理」列表（R-205）。
 *
 * 为什么需要：列表靠 SharedPreferences 索引，0.9.163 及更早下载的视频没有索引；
 * 用户手动放进该目录的文件、或索引被清的场景也会丢条目。以 MediaStore 为准做一次补齐。
 */
object VideoDownloads {
    const val VIDEO_DIR = DownloadServicePaths.VIDEO

    fun sync(context: Context) {
        // 每次都扫一遍：DownloadStore.add 按 key 去重，用户手动放进目录的文件也能补进来
        val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        } else {
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        }
        val projection = arrayOf(
            MediaStore.Video.Media._ID,
            MediaStore.Video.Media.DISPLAY_NAME,
            MediaStore.Video.Media.TITLE,
            MediaStore.Video.Media.ARTIST,
            MediaStore.Video.Media.SIZE,
            MediaStore.Video.Media.DATE_ADDED,
            MediaStore.Video.Media.RELATIVE_PATH,
        )
        val selection = "${MediaStore.Video.Media.RELATIVE_PATH} LIKE ?"
        runCatching {
            context.contentResolver.query(
                collection,
                projection,
                selection,
                arrayOf("$VIDEO_DIR%"),
                "${MediaStore.Video.Media.DATE_ADDED} DESC",
            )?.use { c ->
                val idIdx = c.getColumnIndexOrThrow(MediaStore.Video.Media._ID)
                val nameIdx = c.getColumnIndexOrThrow(MediaStore.Video.Media.DISPLAY_NAME)
                val titleIdx = c.getColumnIndexOrThrow(MediaStore.Video.Media.TITLE)
                val artistIdx = c.getColumnIndexOrThrow(MediaStore.Video.Media.ARTIST)
                val sizeIdx = c.getColumnIndexOrThrow(MediaStore.Video.Media.SIZE)
                val dateIdx = c.getColumnIndexOrThrow(MediaStore.Video.Media.DATE_ADDED)
                val found = mutableListOf<DownloadItem>()
                while (c.moveToNext()) {
                    val display = c.getString(nameIdx) ?: continue
                    val key = display.substringAfterLast('_').substringBeforeLast('.')
                    if (key.isBlank()) continue
                    val mv = key.toLongOrNull()
                    // 文件名是「标题_key.mp4」，比 MediaStore 的 TITLE 可靠
                    // （后者会被文件内嵌元数据覆盖，实测出现过「支点 / shi cecila」）
                    found += DownloadItem(
                        songId = 0,
                        name = display.substringBeforeLast('_').takeIf { it.isNotBlank() }
                            ?: c.getString(titleIdx).orEmpty(),
                        artist = c.getString(artistIdx)?.takeIf { it != "<unknown>" }.orEmpty(),
                        quality = "",
                        uri = ContentUris.withAppendedId(collection, c.getLong(idIdx)).toString(),
                        sizeBytes = c.getLong(sizeIdx),
                        createdAt = c.getLong(dateIdx) * 1000L,
                        kind = "video",
                        vid = if (mv == null) key else null,
                        mvId = mv ?: 0L,
                    )
                }
                // 已有索引的（下载时写入的元数据更准）不要被 MediaStore 版本覆盖
                val existing = DownloadStore.load().map { it.key }.toSet()
                found.filterNot { it.key in existing }.forEach { DownloadStore.add(it) }
            }
        }
    }
}

/**
 * 下载目录常量与落盘规则（R-474）。
 * - 音频：Music/mMusic/audio/<模块>/<专辑名>/
 * - 视频：Movies/mMusic/video/mv/<视频名>/
 * 旧版本平铺在 audio/video 根目录的文件仍被 AudioDownloads/VideoDownloads 的 LIKE 前缀扫到。
 */
object DownloadServicePaths {
    const val AUDIO = "Music/mMusic/audio"
    const val VIDEO = "Movies/mMusic/video"

    /** 把专辑/视频名安全化成一级目录名；路径分隔符/保留字符替换，空则回退。 */
    fun safeDirName(raw: String, fallback: String): String {
        val cleaned = raw
            .replace(Regex("[\\\\/:*?\"<>|\\u0000-\\u001f]"), "_")
            .trim()
            .trim('.')
            .take(60)
        return cleaned.ifBlank { fallback }
    }

    /** 音乐模块按源再分 music/audiobook，最后按专辑分目录；路径以 / 结尾，Android 10+ 自动建目录。 */
    fun audioRelative(source: String, album: String): String {
        val module = if (source == Track.SOURCE_XIMALAYA) "audiobook" else "music"
        return "$AUDIO/$module/${safeDirName(album, "未知专辑")}/"
    }

    /** 视频下载目前只有 MV/短视频，统一归在 mv 下，再按视频名分目录。 */
    fun videoRelative(name: String): String =
        "$VIDEO/mv/${safeDirName(name, "未知视频")}/"
}
