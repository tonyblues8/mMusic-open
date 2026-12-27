package cn.mmusic.app.data

import android.content.ContentUris
import android.content.Context
import android.os.Build
import android.provider.MediaStore
import cn.mmusic.app.data.model.Track

/**
 * R-270：下载管理打开时，把 `Music/mMusic/audio` 里已存在但索引缺失的音频补回 DownloadStore。
 *
 * 场景：下载过、后来清了 App 数据/重装，文件还在但 `mmusic_downloads` 索引没了；
 * 此时再点下载会走「已存在跳过」，下载管理里却永远看不到这首歌（L-06/D-01/D-02）。
 */
object AudioDownloads {
    const val AUDIO_DIR = DownloadServicePaths.AUDIO

    fun sync(context: Context) {
        val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        } else {
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        }
        val projection = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.DISPLAY_NAME,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.SIZE,
            MediaStore.Audio.Media.DATE_ADDED,
        )
        runCatching {
            context.contentResolver.query(
                collection,
                projection,
                // 兼容 R-204 之前落在 Music/ 根目录的老文件（文件名同样是 name_id.ext）
                "(${MediaStore.Audio.Media.RELATIVE_PATH} LIKE ? OR ${MediaStore.Audio.Media.RELATIVE_PATH} = ?)",
                arrayOf("$AUDIO_DIR%", "Music/"),
                "${MediaStore.Audio.Media.DATE_ADDED} DESC",
            )?.use { c ->
                val idIdx = c.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
                val nameIdx = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DISPLAY_NAME)
                val titleIdx = c.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
                val artistIdx = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
                val sizeIdx = c.getColumnIndexOrThrow(MediaStore.Audio.Media.SIZE)
                val dateIdx = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DATE_ADDED)
                val found = mutableListOf<DownloadItem>()
                while (c.moveToNext()) {
                    val display = c.getString(nameIdx) ?: continue
                    val xmIndex = display.lastIndexOf("_xm_")
                    val source = if (xmIndex >= 0) Track.SOURCE_XIMALAYA else Track.SOURCE_NETEASE
                    val id = if (xmIndex >= 0) {
                        display.substring(xmIndex + 4).substringBeforeLast('.').toLongOrNull()
                    } else {
                        display.substringAfterLast('_').substringBeforeLast('.').toLongOrNull()
                    } ?: continue
                    if (id <= 0) continue
                    val ext = display.substringAfterLast('.', "").lowercase()
                    val displayName = if (xmIndex >= 0) display.substring(0, xmIndex) else display.substringBeforeLast('_')
                    found += DownloadItem(
                        songId = id,
                        name = displayName.takeIf { it.isNotBlank() }
                            ?: c.getString(titleIdx).orEmpty(),
                        artist = c.getString(artistIdx)?.takeIf { it != "<unknown>" }.orEmpty(),
                        quality = if (source == Track.SOURCE_XIMALAYA) "" else "exhigh",
                        uri = ContentUris.withAppendedId(collection, c.getLong(idIdx)).toString(),
                        sizeBytes = c.getLong(sizeIdx),
                        createdAt = c.getLong(dateIdx) * 1000L,
                        kind = "audio",
                        ext = ext,
                        source = source,
                    )
                }
                val existing = DownloadStore.load().map { it.key }.toSet()
                found.filterNot { it.key in existing }.forEach { DownloadStore.add(it) }
            }
        }
    }
}
