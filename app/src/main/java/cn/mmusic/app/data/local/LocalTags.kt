package cn.mmusic.app.data.local

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import org.mp4parser.IsoFile
import org.mp4parser.boxes.apple.AppleItemListBox
import org.mp4parser.boxes.apple.AppleLyricsBox
import org.mp4parser.boxes.iso14496.part12.MovieBox
import org.mp4parser.tools.Path
import java.io.File
import java.io.RandomAccessFile

/**
 * 本地文件标签读取（R-233）。
 *
 * 优先用文件内嵌的标签（标题/演唱者/专辑/封面/歌词/网易 id），
 * 拿不到再让调用方按 id 去网易补；这样下载后即使改过文件名、或断网，也能显示封面与歌词。
 *
 * 说明：Android 的 MediaMetadataRetriever 能读标题/歌手/专辑/内嵌封面，
 * 但读不到歌词和自定义 tag，所以 MP3/FLAC 自己解析 ID3 / Vorbis Comment。
 */
data class LocalTags(
    val title: String? = null,
    val artist: String? = null,
    val album: String? = null,
    val coverBytes: ByteArray? = null,
    val lyrics: String? = null,
    /** 逐字歌词 YRC 原文（自定义标签） */
    val yrc: String? = null,
    val songId: Long = 0,
)

object LocalTagReader {

    fun read(context: Context, uri: Uri): LocalTags {
        var title: String? = null
        var artist: String? = null
        var album: String? = null
        var cover: ByteArray? = null
        runCatching {
            val r = MediaMetadataRetriever()
            try {
                r.setDataSource(context, uri)
                title = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)
                artist = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)
                album = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM)
                cover = r.embeddedPicture
            } finally {
                runCatching { r.release() }
            }
        }

        // content:// 的 path 没有扩展名；优先查真实文件路径，其次显示名，最后 MIME/临时文件兜底
        var path: String? = null
        var displayName: String? = null
        if (uri.scheme?.lowercase() == "file") {
            path = uri.path
            displayName = uri.lastPathSegment
        } else {
            runCatching {
                context.contentResolver.query(
                    uri,
                    arrayOf(
                        android.provider.MediaStore.MediaColumns.DATA,
                        android.provider.MediaStore.MediaColumns.DISPLAY_NAME,
                    ),
                    null,
                    null,
                    null,
                )?.use { c ->
                    if (c.moveToFirst()) {
                        path = c.getString(0)
                        displayName = c.getString(1)
                    }
                }
            }
            if (path.isNullOrBlank()) displayName = displayName ?: uri.lastPathSegment
        }
        val ext = (displayName ?: path)?.substringAfterLast('.', "")?.lowercase().orEmpty()
        var temp: File? = null
        val file = if (ext in setOf("mp3", "flac", "m4a", "mp4", "m4v")) {
            path?.takeIf { it.isNotBlank() }?.let { File(it) } ?: runCatching {
                val t = File(context.cacheDir, "tagread_${uri.toString().hashCode()}.$ext")
                context.contentResolver.openInputStream(uri)?.use { input ->
                    t.outputStream().use { input.copyTo(it) }
                }
                if (t.length() > 0) {
                    temp = t
                    t
                } else {
                    t.delete()
                    null
                }
            }.getOrNull()
        } else {
            null
        }
        val extra = file?.let {
            when (ext) {
                "mp3" -> runCatching { readMp3(it) }.getOrNull()
                "flac" -> runCatching { readFlac(it) }.getOrNull()
                "m4a", "mp4", "m4v" -> runCatching { readMp4(it) }.getOrNull()
                else -> null
            }
        }
        temp?.let { runCatching { it.delete() } }
        return LocalTags(
            title = title?.ifBlank { null },
            artist = artist?.ifBlank { null },
            album = album?.ifBlank { null },
            coverBytes = cover,
            lyrics = extra?.lyrics?.ifBlank { null },
            yrc = extra?.yrc?.ifBlank { null },
            songId = extra?.songId ?: 0,
        )
    }

    private class Extra(val lyrics: String?, val songId: Long, val yrc: String? = null)

    /**
     * MP4/M4A：标题/歌手/专辑/封面由 MediaMetadataRetriever 读；歌词读 iTunes ilst 的 ©lyr。
     * 不读 ID（下载文件名带 id；MP4 自定义 ID 暂不写），避免因此误判为“缺歌词”反复回写。
     */
    /** 供 JVM 单测验证 MP4/M4A 歌词标签回读（不影响生产路径）。 */
    internal fun readMp4Lyrics(file: File): String? = runCatching { readMp4(file)?.lyrics }.getOrNull()

    private fun readMp4(f: File): Extra? {
        if (!f.exists() || f.length() < 8) return null
        var iso: IsoFile? = null
        return try {
            iso = IsoFile(f)
            val moov: MovieBox = iso.movieBox ?: return null
            val ilst = Path.getPath<AppleItemListBox>(moov, "udta/meta/ilst") ?: return null
            val lyrics = ilst.boxes
                .filterIsInstance<AppleLyricsBox>()
                .firstOrNull()
                ?.value
                ?.ifBlank { null }
            Extra(lyrics, 0L)
        } catch (e: Throwable) {
            android.util.Log.w("mMusic", "read mp4 tags failed: ${e.message}")
            null
        } finally {
            runCatching { iso?.close() }
        }
    }

    /** 解析 ID3v2：TXXX(NETEASE_ID) 与 USLT 歌词 */
    private fun readMp3(f: File): Extra? {
        if (!f.exists() || f.length() < 10) return null
        RandomAccessFile(f, "r").use { raf ->
            val head = ByteArray(10)
            raf.readFully(head)
            if (head[0] != 'I'.code.toByte() || head[1] != 'D'.code.toByte() || head[2] != '3'.code.toByte()) {
                return null
            }
            val version = head[3].toInt()
            val size = ((head[6].toInt() and 0x7F) shl 21) or
                ((head[7].toInt() and 0x7F) shl 14) or
                ((head[8].toInt() and 0x7F) shl 7) or
                (head[9].toInt() and 0x7F)
            if (size <= 0 || size > 64 * 1024 * 1024) return null
            val tag = ByteArray(size)
            raf.readFully(tag)

            var lyrics: String? = null
            var songId = 0L
            var yrc: String? = null
            var off = 0
            while (off + 10 <= tag.size) {
                val id = String(tag, off, 4, Charsets.ISO_8859_1)
                if (!id.all { it.isLetterOrDigit() }) break
                val raw = tag.copyOfRange(off + 4, off + 8)
                val frameSize = if (version >= 4) {
                    ((raw[0].toInt() and 0x7F) shl 21) or ((raw[1].toInt() and 0x7F) shl 14) or
                        ((raw[2].toInt() and 0x7F) shl 7) or (raw[3].toInt() and 0x7F)
                } else {
                    ((raw[0].toInt() and 0xFF) shl 24) or ((raw[1].toInt() and 0xFF) shl 16) or
                        ((raw[2].toInt() and 0xFF) shl 8) or (raw[3].toInt() and 0xFF)
                }
                if (frameSize <= 0 || off + 10 + frameSize > tag.size) break
                val data = tag.copyOfRange(off + 10, off + 10 + frameSize)
                when (id) {
                    "TXXX" -> {
                        val (desc, value) = parseTxxx(data)
                        if (desc.equals("NETEASE_ID", ignoreCase = true)) {
                            songId = value.trim().toLongOrNull() ?: 0L
                        } else if (desc.equals("YRC", ignoreCase = true)) {
                            yrc = value
                        }
                    }
                    "USLT" -> lyrics = parseUslt(data)
                }
                off += 10 + frameSize
            }
            return Extra(lyrics, songId, yrc)
        }
    }

    private fun textAt(data: ByteArray, from: Int): Pair<String, Int> {
        // 返回 (文本, 结束位置)；支持 UTF-8 / UTF-16
        return when (data.getOrNull(from)?.toInt()) {
            1 -> {
                var i = from + 1
                while (i + 1 < data.size && !(data[i] == 0.toByte() && data[i + 1] == 0.toByte())) i += 2
                val s = String(data, from + 1, (i - from - 1).coerceAtLeast(0), Charsets.UTF_16)
                s to (i + 2).coerceAtMost(data.size)
            }
            3 -> {
                var i = from + 1
                while (i < data.size && data[i] != 0.toByte()) i++
                val s = String(data, from + 1, (i - from - 1).coerceAtLeast(0), Charsets.UTF_8)
                s to (i + 1).coerceAtMost(data.size)
            }
            else -> {
                var i = from + 1
                while (i < data.size && data[i] != 0.toByte()) i++
                val s = String(data, from + 1, (i - from - 1).coerceAtLeast(0), Charsets.ISO_8859_1)
                s to (i + 1).coerceAtMost(data.size)
            }
        }
    }

    private fun decodeText(data: ByteArray, from: Int, encoding: Int): String {
        if (from >= data.size) return ""
        return when (encoding) {
            1 -> String(data, from, data.size - from, Charsets.UTF_16).trimEnd('\u0000')
            else -> String(data, from, data.size - from, Charsets.UTF_8).trimEnd('\u0000')
        }
    }

    private fun parseTxxx(data: ByteArray): Pair<String, String> {
        val enc = data.getOrNull(0)?.toInt() ?: 0
        val (desc, end) = textAt(data, 0)
        return desc to decodeText(data, end, enc)
    }

    private fun parseUslt(data: ByteArray): String? {
        if (data.size < 5) return null
        // encoding(1) + language(3) + descriptor(0 结尾) + lyric
        val enc = data[0].toInt()
        var i = 4
        if (enc == 1) {
            while (i + 1 < data.size && !(data[i] == 0.toByte() && data[i + 1] == 0.toByte())) i += 2
            i += 2
        } else {
            while (i < data.size && data[i] != 0.toByte()) i++
            i += 1
        }
        val text = decodeText(data, i.coerceAtMost(data.size), enc)
        return text.ifBlank { null }
    }

    /** 解析 FLAC 的 Vorbis Comment：NETEASE_ID / LYRICS */
    private fun readFlac(f: File): Extra? {
        if (!f.exists() || f.length() < 8) return null
        RandomAccessFile(f, "r").use { raf ->
            val magic = ByteArray(4)
            raf.readFully(magic)
            if (String(magic, Charsets.ISO_8859_1) != "fLaC") return null
            var songId = 0L
            var lyrics: String? = null
            var yrc: String? = null
            while (true) {
                val h = ByteArray(4)
                raf.readFully(h)
                val last = (h[0].toInt() and 0x80) != 0
                val type = h[0].toInt() and 0x7F
                val len = ((h[1].toInt() and 0xFF) shl 16) or
                    ((h[2].toInt() and 0xFF) shl 8) or (h[3].toInt() and 0xFF)
                if (type == 127 || len < 0 || len > 16 * 1024 * 1024) break
                if (type == 4) {
                    val payload = ByteArray(len)
                    raf.readFully(payload)
                    readVorbis(payload)?.let { fields ->
                        songId = fields["NETEASE_ID"]?.toLongOrNull() ?: 0L
                        lyrics = fields["LYRICS"]
                        yrc = fields["YRC"]
                    }
                } else {
                    raf.seek(raf.filePointer + len)
                }
                if (last) break
            }
            return Extra(lyrics, songId, yrc)
        }
    }

    private fun readVorbis(b: ByteArray): Map<String, String>? {
        var off = 0
        fun le32(): Int {
            if (off + 4 > b.size) return -1
            val v = (b[off].toInt() and 0xFF) or ((b[off + 1].toInt() and 0xFF) shl 8) or
                ((b[off + 2].toInt() and 0xFF) shl 16) or ((b[off + 3].toInt() and 0xFF) shl 24)
            off += 4
            return v
        }
        val vendorLen = le32()
        if (vendorLen < 0 || off + vendorLen > b.size) return null
        off += vendorLen
        val count = le32()
        if (count < 0) return null
        val map = mutableMapOf<String, String>()
        repeat(count) {
            val len = le32()
            if (len < 0 || off + len > b.size) return map
            val s = String(b, off, len, Charsets.UTF_8)
            off += len
            val k = s.substringBefore('=').uppercase()
            val v = s.substringAfter('=', "")
            if (k.isNotBlank()) map[k] = v
        }
        return map
    }
}

/** 把内嵌封面落到缓存文件，返回可直接给 Coil 的 file:// 地址 */
object LocalCoverStore {
    fun save(context: Context, key: String, bytes: ByteArray): String? = runCatching {
        val dir = File(context.cacheDir, "local_covers").apply { mkdirs() }
        val f = File(dir, "${key.replace(Regex("[^A-Za-z0-9_-]"), "_")}_${bytes.size}.jpg")
        if (!f.exists() || f.length() != bytes.size.toLong()) {
            f.writeBytes(bytes)
        }
        "file://${f.absolutePath}"
    }.getOrNull()

    fun cached(context: Context, key: String): String? = runCatching {
        val dir = File(context.cacheDir, "local_covers")
        if (!dir.isDirectory) return@runCatching null
        val prefix = key.replace(Regex("[^A-Za-z0-9_-]"), "_") + "_"
        dir.listFiles()?.firstOrNull { it.name.startsWith(prefix) && it.length() > 0 }
            ?.let { "file://${it.absolutePath}" }
    }.getOrNull()

    /** 读不到标签返回 null（列表用默认封面） */
    fun fromFile(context: Context, uri: android.net.Uri, key: String): String? = runCatching {
        cached(context, key) ?: LocalTagReader.read(context, uri).coverBytes?.let { save(context, key, it) }
    }.getOrNull()

    /** 批量重写标签后清掉旧封面缓存，下次进列表重新从文件读（R-253） */
    fun clear(context: Context) {
        runCatching {
            File(context.cacheDir, "local_covers").listFiles()?.forEach { it.delete() }
        }
    }
}

/** 列表滚动时避免反复读同一个文件 */
object LocalTagCache {
    private val cache = android.util.LruCache<String, LocalTags>(48)

    fun get(key: String): LocalTags? = cache.get(key)

    fun put(key: String, tags: LocalTags) {
        cache.put(key, tags)
    }

    fun clear() = cache.evictAll()

    fun getOrLoad(context: Context, uri: android.net.Uri): LocalTags {
        val key = uri.toString()
        cache.get(key)?.let { return it }
        val tags = LocalTagReader.read(context, uri)
        cache.put(key, tags)
        return tags
    }
}
