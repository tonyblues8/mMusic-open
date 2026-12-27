package cn.mmusic.app.data.local

import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import cn.mmusic.app.player.MediaTagger
import java.io.File
import java.io.IOException

/**
 * 把补到的数据写回本地文件（R-244/R-482/R-484）。
 *
 * MP3/FLAC/M4A/MP4/M4V 都走 MediaTagger（MP4 用 mp4parser 修正 chunk offsets）。
 * content:// 文件先落到缓存再打标签，最后用 'rwt' 覆盖回去。
 * 返回值区分「格式不支持 / 非本应用文件无写权限 / 标签失败 / IO 失败」，
 * 播放页不能再把所有失败都说成“不是本应用下载的”。
 */
object LocalTagWriter {
    enum class WriteResult {
        OK,
        UNSUPPORTED_FORMAT,
        NO_WRITE_ACCESS,
        TAG_FAILED,
        IO_FAILED,
    }

    val SUPPORTED_EXTENSIONS: Set<String> = setOf("mp3", "flac", "m4a", "mp4", "m4v")

    fun write(context: Context, uri: Uri, meta: MediaTagger.Meta): Boolean =
        writeResult(context, uri, meta) == WriteResult.OK

    fun writeResult(context: Context, uri: Uri, meta: MediaTagger.Meta): WriteResult {
        val ext = resolveExtension(context, uri) ?: return WriteResult.UNSUPPORTED_FORMAT
        if (ext !in SUPPORTED_EXTENSIONS) return WriteResult.UNSUPPORTED_FORMAT

        val tmp = File(context.cacheDir, "tag_${uri.toString().hashCode()}.$ext")
        try {
            val copied = runCatching {
                context.contentResolver.openInputStream(uri)?.use { input ->
                    tmp.outputStream().use { out -> input.copyTo(out) }
                } != null && tmp.length() > 0
            }.getOrDefault(false)
            if (!copied) return WriteResult.IO_FAILED

            if (!MediaTagger.tag(tmp, ext, meta)) return WriteResult.TAG_FAILED

            val stream = try {
                context.contentResolver.openOutputStream(uri, "rwt")
                    ?: context.contentResolver.openOutputStream(uri)
            } catch (e: SecurityException) {
                return WriteResult.NO_WRITE_ACCESS
            } catch (e: Exception) {
                return WriteResult.IO_FAILED
            } ?: return WriteResult.NO_WRITE_ACCESS

            try {
                stream.use { out -> tmp.inputStream().use { it.copyTo(out) } }
            } catch (e: SecurityException) {
                return WriteResult.NO_WRITE_ACCESS
            } catch (e: IOException) {
                return WriteResult.IO_FAILED
            }
            return WriteResult.OK
        } catch (e: Exception) {
            return WriteResult.IO_FAILED
        } finally {
            runCatching { tmp.delete() }
        }
    }

    /** 从 SAF/MediaStore URI 的文件名或 MIME 取扩展名；不要依赖已废弃的 DATA 路径。 */
    private fun resolveExtension(context: Context, uri: Uri): String? {
        if (uri.scheme.equals("file", ignoreCase = true)) {
            return uri.path?.substringAfterLast('.', "")?.lowercase()?.takeIf { it.isNotBlank() }
        }
        val resolver = context.contentResolver
        val displayName = runCatching {
            resolver.query(
                uri,
                arrayOf(MediaStore.MediaColumns.DISPLAY_NAME),
                null,
                null,
                null,
            )?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
        }.getOrNull()
        displayName?.substringAfterLast('.', "")?.lowercase()?.takeIf { it.isNotBlank() }?.let { return it }
        val mime = runCatching { resolver.getType(uri) }.getOrNull()?.lowercase().orEmpty()
        return when {
            mime.contains("mpeg") || mime.contains("mp3") -> "mp3"
            mime.contains("flac") -> "flac"
            mime.contains("x-m4a") || mime == "audio/mp4" -> "m4a"
            mime == "video/mp4" -> "mp4"
            mime == "video/x-m4v" -> "m4v"
            else -> null
        }
    }
}
