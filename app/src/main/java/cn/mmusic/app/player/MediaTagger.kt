package cn.mmusic.app.player

import org.mp4parser.Box
import org.mp4parser.IsoFile
import org.mp4parser.PropertyBoxParserImpl
import org.mp4parser.boxes.apple.AppleAlbumBox
import org.mp4parser.boxes.apple.AppleArtistBox
import org.mp4parser.boxes.apple.AppleCoverBox
import org.mp4parser.boxes.apple.AppleItemListBox
import org.mp4parser.boxes.apple.AppleLyricsBox
import org.mp4parser.boxes.apple.AppleNameBox
import org.mp4parser.boxes.apple.Utf8AppleDataBox
import org.mp4parser.boxes.iso14496.part12.ChunkOffsetBox
import org.mp4parser.boxes.iso14496.part12.HandlerBox
import org.mp4parser.boxes.iso14496.part12.MetaBox
import org.mp4parser.boxes.iso14496.part12.MovieBox
import org.mp4parser.boxes.iso14496.part12.UserDataBox
import org.mp4parser.tools.Path
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.RandomAccessFile
import java.nio.channels.Channels

/**
 * 下载完成后把元数据写进媒体文件（R-229）。
 *
 * 支持：
 * - MP3：ID3v2.3（TIT2 标题 / TPE1 演唱者 / TALB 专辑 / USLT 歌词 / APIC 封面）
 * - FLAC：Vorbis Comment（TITLE/ARTIST/ALBUM/LYRICS）+ PICTURE 块
 * - MP4/M4A：iTunes `moov/udta/meta/ilst`（©nam/©ART/©alb/©lyr/covr），用 mp4parser 写入并修正 chunk offsets
 *
 * 说明：Android 原生没有写标签的 API；MP3/FLAC 手写最小实现，MP4 交给 mp4parser（R-268）。
 */
object MediaTagger {

    init {
        // mp4parser 用 ClassLoader.getSystemResourceAsStream 读 isoparser2-default.properties，
        // Android 上系统 ClassLoader 看不到 APK 资源 → Properties.load(null) 抛
        // NullPointerException("inStream parameter is null")。这里用 App ClassLoader 预加载，
        // 填进它的静态缓存；JVM 单测同样适用。
        runCatching {
            val props = java.util.Properties()
            MediaTagger::class.java.classLoader
                ?.getResourceAsStream("isoparser2-default.properties")
                ?.use { props.load(it) }
            if (!props.isEmpty) PropertyBoxParserImpl.BOX_MAP_CACHE = props
        }.onFailure {
            println("MediaTagger: load isoparser properties failed: ${it.message}")
        }
    }

    data class Meta(
        val title: String,
        val artist: String,
        val album: String? = null,
        /** LRC 文本（带时间轴），空则不写 */
        val lyrics: String? = null,
        /** 封面图片字节（JPEG/PNG），空则不写 */
        val cover: ByteArray? = null,
        /** 网易云歌曲/视频 id，写入文件后本地播放可直接用 */
        val neteaseId: Long? = null,
        /** 逐字歌词（YRC 原文），存自定义标签，供本 App 还原逐字效果（R-245） */
        val yrc: String? = null,
    )

    fun tag(file: File, ext: String, meta: Meta): Boolean = when (ext.lowercase()) {
        "mp3" -> tagMp3(file, meta)
        "m4a", "mp4", "m4v" -> tagMp4(file, meta)
        "flac" -> tagFlac(file, meta)
        else -> false
    }

    // ---------------- MP4 / M4A (iTunes ilst) ----------------

    /**
     * R-268：用 mp4parser 写 `moov/udta/meta/ilst`，并处理 moov 在 mdat 前面时的 chunk offset 修正。
     * 之前的“手写 moov”没有修正 stco/co64，ExoPlayer 会报 ERROR_CODE_IO_UNSPECIFIED。
     */
    private fun tagMp4(file: File, meta: Meta): Boolean = runCatching {
        if (!file.exists() || file.length() < 1024) return@runCatching false
        val iso = IsoFile(file)
        try {
            var moovBox: MovieBox? = null
            var offset = 0L
            var mdatBeforeMoov = false
            for (box: Box in iso.boxes) {
                if (box.type == "moov") {
                    moovBox = box as? MovieBox
                    break
                }
                if (box.type == "mdat") mdatBeforeMoov = true
                offset += box.size
            }
            val moov = moovBox ?: return@runCatching false
            val oldMoovSize = moov.size
            val mvex = Path.getPath<Box>(moov, "mvex")

            val udta = Path.getPath<UserDataBox>(moov, "udta")
                ?: UserDataBox().also { moov.addBox(it) }
            val metaBox = Path.getPath<MetaBox>(udta, "meta")
                ?: MetaBox().also {
                    it.addBox(HandlerBox().apply { handlerType = "mdir" })
                    udta.addBox(it)
                }
            val ilst = Path.getPath<AppleItemListBox>(metaBox, "ilst")
                ?: AppleItemListBox().also { metaBox.addBox(it) }

            fun putUtf8(clazz: Class<out Utf8AppleDataBox>, factory: () -> Utf8AppleDataBox, value: String?) {
                val v = value?.trim().orEmpty()
                if (v.isEmpty()) return
                ilst.setBoxes(ilst.boxes.filterNot { clazz.isInstance(it) })
                ilst.addBox(factory().apply {
                    dataCountry = 0
                    dataLanguage = 0
                    this.value = v
                })
            }
            putUtf8(AppleNameBox::class.java, { AppleNameBox() }, meta.title)
            putUtf8(AppleArtistBox::class.java, { AppleArtistBox() }, meta.artist)
            putUtf8(AppleAlbumBox::class.java, { AppleAlbumBox() }, meta.album)
            putUtf8(AppleLyricsBox::class.java, { AppleLyricsBox() }, meta.lyrics)

            meta.cover?.takeIf { it.isNotEmpty() }?.let { bytes ->
                ilst.setBoxes(ilst.boxes.filterNot { it is AppleCoverBox })
                val cover = AppleCoverBox()
                val isPng = bytes.size >= 8 &&
                    bytes[0] == 0x89.toByte() && bytes[1] == 0x50.toByte() &&
                    bytes[2] == 0x4E.toByte() && bytes[3] == 0x47.toByte()
                if (isPng) cover.setPng(bytes) else cover.setJpg(bytes)
                ilst.addBox(cover)
            }

            val diff = moov.size - oldMoovSize
            // moov 在 mdat 前面时，moov 变大会把 mdat 整体后移，stco/co64 必须同步 +diff
            if (mvex == null && !mdatBeforeMoov && diff != 0L) {
                correctChunkOffsets(moov, diff)
            }
            val baos = ByteArrayOutputStream()
            moov.getBox(Channels.newChannel(baos))
            iso.close()
            writeMoov(file, offset, oldMoovSize, baos.toByteArray())
        } finally {
            runCatching { iso.close() }
        }
    }.onFailure {
        val msg = "mp4 tag failed: ${it.javaClass.simpleName}: ${it.message}"
        println("MediaTagger $msg")
        runCatching { android.util.Log.w("mMusic", msg, it) }
    }.getOrDefault(false)

    private fun correctChunkOffsets(moov: MovieBox, correction: Long) {
        var boxes: List<ChunkOffsetBox> = Path.getPaths<ChunkOffsetBox>(
            moov as Box,
            "trak/mdia[0]/minf[0]/stbl[0]/stco[0]",
        )
        if (boxes.isEmpty()) {
            boxes = Path.getPaths<ChunkOffsetBox>(
                moov as Box,
                "trak/mdia[0]/minf[0]/stbl[0]/co64[0]",
            )
        }
        for (box in boxes) {
            val offsets = box.chunkOffsets
            for (i in offsets.indices) offsets[i] += correction
            box.chunkOffsets = offsets
        }
    }

    /** 用新的 moov 字节替换 [offset] 处的旧 moov，并把其后的数据整体移动 diff 字节 */
    private fun writeMoov(file: File, offset: Long, oldMoovSize: Long, data: ByteArray): Boolean =
        runCatching {
            RandomAccessFile(file, "rw").use { raf ->
                val channel = raf.channel
                val oldLen = channel.size()
                val tailStart = offset + oldMoovSize
                val tailLen = (oldLen - tailStart).coerceAtLeast(0L)
                if (tailLen == 0L) {
                    raf.seek(offset)
                    raf.write(data)
                    raf.setLength(offset + data.size)
                    return@use true
                }
                // MediaStore 目录（如 Movies/）在某些 ROM 上不允许直接建临时文件，失败就退到进程临时目录
                val tmpDir = file.parentFile?.takeIf { it.isDirectory && it.canWrite() }
                    ?: File(System.getProperty("java.io.tmpdir") ?: ".")
                val tmp = File.createTempFile("mp4tag", ".tail", tmpDir)
                try {
                    RandomAccessFile(tmp, "rw").use { t ->
                        var pos = tailStart
                        while (pos < oldLen) {
                            val n = channel.transferTo(pos, oldLen - pos, t.channel)
                            if (n <= 0L) break
                            pos += n
                        }
                    }
                    raf.setLength(offset + data.size + tailLen)
                    raf.seek(offset)
                    raf.write(data)
                    raf.seek(offset + data.size)
                    RandomAccessFile(tmp, "r").use { t ->
                        val len = t.length()
                        var pos = 0L
                        while (pos < len) {
                            val n = t.channel.transferTo(pos, len - pos, channel)
                            if (n <= 0L) break
                            pos += n
                        }
                    }
                } finally {
                    runCatching { tmp.delete() }
                }
            }
            true
        }.onFailure {
            val msg = "writeMoov failed: ${it.javaClass.simpleName}: ${it.message}"
            println("MediaTagger $msg")
            runCatching { android.util.Log.w("mMusic", msg, it) }
        }.getOrDefault(false)

    // ---------------- MP3 / ID3v2.3 ----------------

    private fun tagMp3(file: File, meta: Meta): Boolean = runCatching {
        val bytes = file.readBytes()
        val audioStart = if (bytes.size >= 10 && bytes[0] == 'I'.code.toByte() &&
            bytes[1] == 'D'.code.toByte() && bytes[2] == '3'.code.toByte()
        ) {
            10 + synchsafeToInt(bytes, 6)
        } else {
            0
        }
        val audio = bytes.copyOfRange(audioStart.coerceAtMost(bytes.size), bytes.size)

        val frames = ByteArrayOutputStream()
        frames.write(textFrame("TIT2", meta.title))
        frames.write(textFrame("TPE1", meta.artist))
        meta.album?.takeIf { it.isNotBlank() }?.let { frames.write(textFrame("TALB", it)) }
        meta.lyrics?.takeIf { it.isNotBlank() }?.let { frames.write(usltFrame(it)) }
        meta.cover?.takeIf { it.isNotEmpty() }?.let { frames.write(apicFrame(it)) }
        meta.neteaseId?.takeIf { it > 0 }?.let { frames.write(txxxFrame("NETEASE_ID", it.toString())) }
        meta.yrc?.takeIf { it.isNotBlank() }?.let { frames.write(txxxFrame("YRC", it)) }

        val body = frames.toByteArray()
        // 用 ID3v2.4：UTF-8 编码合法，帧大小用 synchsafe
        val header = byteArrayOf(
            'I'.code.toByte(), 'D'.code.toByte(), '3'.code.toByte(),
            4, 0, 0, // v2.4.0, flags
        ) + intToSynchsafe(body.size)

        val out = file.outputStream()
        out.use {
            it.write(header)
            it.write(body)
            it.write(audio)
        }
        true
    }.getOrDefault(false)

    private fun textFrame(id: String, value: String): ByteArray {
        val text = byteArrayOf(3) + value.toByteArray(Charsets.UTF_8) // 3 = UTF-8
        return id.toByteArray(Charsets.ISO_8859_1) + intToSynchsafe(text.size) + byteArrayOf(0, 0) + text
    }

    private fun txxxFrame(description: String, value: String): ByteArray {
        val data = ByteArrayOutputStream().apply {
            write(3) // UTF-8
            write(description.toByteArray(Charsets.UTF_8))
            write(0)
            write(value.toByteArray(Charsets.UTF_8))
        }.toByteArray()
        return "TXXX".toByteArray(Charsets.ISO_8859_1) + intToSynchsafe(data.size) + byteArrayOf(0, 0) + data
    }

    private fun usltFrame(lyrics: String): ByteArray {
        val data = byteArrayOf(3) + "chi".toByteArray(Charsets.ISO_8859_1) +
            byteArrayOf(0) + lyrics.toByteArray(Charsets.UTF_8)
        return "USLT".toByteArray(Charsets.ISO_8859_1) + intToSynchsafe(data.size) + byteArrayOf(0, 0) + data
    }

    private fun apicFrame(cover: ByteArray): ByteArray {
        val mime = if (cover.size > 3 && cover[0] == 0x89.toByte() && cover[1] == 'P'.code.toByte()) {
            "image/png"
        } else {
            "image/jpeg"
        }
        val data = ByteArrayOutputStream().apply {
            write(0) // text encoding latin1
            write(mime.toByteArray(Charsets.ISO_8859_1))
            write(0)
            write(3) // 前封面
            write(0) // 描述为空
            write(cover)
        }.toByteArray()
        return "APIC".toByteArray(Charsets.ISO_8859_1) + intToSynchsafe(data.size) + byteArrayOf(0, 0) + data
    }

    private fun intToBytes(v: Int): ByteArray = byteArrayOf(
        (v ushr 24).toByte(), (v ushr 16).toByte(), (v ushr 8).toByte(), v.toByte(),
    )

    private fun intToSynchsafe(v: Int): ByteArray = byteArrayOf(
        ((v ushr 21) and 0x7F).toByte(),
        ((v ushr 14) and 0x7F).toByte(),
        ((v ushr 7) and 0x7F).toByte(),
        (v and 0x7F).toByte(),
    )

    private fun synchsafeToInt(b: ByteArray, off: Int): Int =
        ((b[off].toInt() and 0x7F) shl 21) or
            ((b[off + 1].toInt() and 0x7F) shl 14) or
            ((b[off + 2].toInt() and 0x7F) shl 7) or
            (b[off + 3].toInt() and 0x7F)


    // ---------------- FLAC ----------------

    private class Block(val type: Int, val payload: ByteArray)

    private fun tagFlac(file: File, meta: Meta): Boolean = runCatching {
        val bytes = file.readBytes()
        if (bytes.size < 8 || bytes[0] != 'f'.code.toByte() || bytes[1] != 'L'.code.toByte() ||
            bytes[2] != 'a'.code.toByte() || bytes[3] != 'C'.code.toByte()
        ) {
            return@runCatching false
        }
        var off = 4
        val blocks = mutableListOf<Block>()
        var audioStart = bytes.size
        while (off + 4 <= bytes.size) {
            val header = bytes[off].toInt() and 0xFF
            val last = header and 0x80 != 0
            val type = header and 0x7F
            val len = ((bytes[off + 1].toInt() and 0xFF) shl 16) or
                ((bytes[off + 2].toInt() and 0xFF) shl 8) or
                (bytes[off + 3].toInt() and 0xFF)
            off += 4
            if (type == 127 || off + len > bytes.size) return@runCatching false
            val payload = bytes.copyOfRange(off, off + len)
            off += len
            if (type != 4 && type != 6) blocks.add(Block(type, payload))
            if (last) {
                audioStart = off
                break
            }
        }
        if (blocks.isEmpty()) return@runCatching false
        val audio = bytes.copyOfRange(audioStart, bytes.size)

        val vorbis = vorbisComment(meta)
        val picture = meta.cover?.takeIf { it.isNotEmpty() }?.let { pictureBlock(it) }

        val out = file.outputStream()
        out.use {
            it.write(byteArrayOf('f'.code.toByte(), 'L'.code.toByte(), 'a'.code.toByte(), 'C'.code.toByte()))
            val all = blocks + Block(4, vorbis) + (picture?.let { p -> Block(6, p) }?.let { listOf(it) } ?: emptyList())
            all.forEachIndexed { i, b ->
                val lastFlag = if (i == all.lastIndex) 0x80 else 0
                it.write(lastFlag or b.type)
                it.write((b.payload.size ushr 16) and 0xFF)
                it.write((b.payload.size ushr 8) and 0xFF)
                it.write(b.payload.size and 0xFF)
                it.write(b.payload)
            }
            it.write(audio)
        }
        true
    }.getOrDefault(false)

    private fun vorbisComment(meta: Meta): ByteArray {
        val fields = mutableListOf<String>()
        fields += "TITLE=${meta.title}"
        fields += "ARTIST=${meta.artist}"
        meta.album?.takeIf { it.isNotBlank() }?.let { fields += "ALBUM=$it" }
        meta.lyrics?.takeIf { it.isNotBlank() }?.let { fields += "LYRICS=$it" }
        meta.neteaseId?.takeIf { it > 0 }?.let { fields += "NETEASE_ID=$it" }
        meta.yrc?.takeIf { it.isNotBlank() }?.let { fields += "YRC=$it" }
        val vendor = "mMusic".toByteArray(Charsets.UTF_8)
        val out = ByteArrayOutputStream()
        out.write(le32(vendor.size))
        out.write(vendor)
        out.write(le32(fields.size))
        fields.forEach { f ->
            val b = f.toByteArray(Charsets.UTF_8)
            out.write(le32(b.size))
            out.write(b)
        }
        return out.toByteArray()
    }

    private fun pictureBlock(cover: ByteArray): ByteArray {
        val mime = if (cover.size > 3 && cover[0] == 0x89.toByte()) "image/png" else "image/jpeg"
        val m = mime.toByteArray(Charsets.ISO_8859_1)
        val out = ByteArrayOutputStream()
        out.write(intToBytes(3))       // 前封面
        out.write(intToBytes(m.size)); out.write(m)
        out.write(intToBytes(0))       // 描述
        out.write(intToBytes(0))       // width
        out.write(intToBytes(0))       // height
        out.write(intToBytes(0))       // depth
        out.write(intToBytes(0))       // colors
        out.write(intToBytes(cover.size)); out.write(cover)
        return out.toByteArray()
    }

    private fun le32(v: Int): ByteArray = byteArrayOf(
        (v and 0xFF).toByte(), ((v ushr 8) and 0xFF).toByte(),
        ((v ushr 16) and 0xFF).toByte(), ((v ushr 24) and 0xFF).toByte(),
    )
}
