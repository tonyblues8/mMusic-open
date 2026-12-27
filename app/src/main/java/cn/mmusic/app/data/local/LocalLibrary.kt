package cn.mmusic.app.data.local

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import cn.mmusic.app.data.model.Track
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** 本地音乐文件 */
data class LocalSong(
    val uri: Uri,
    val title: String,
    val artist: String,
    val durationMs: Long,
    val folder: String,
    /** 文件名「歌名_id」解析出的 songId，0 表示没有 */
    val songId: Long,
    /** 原始文件名（含扩展名），改名时要用 */
    val fileName: String = "",
    /** R-483：来源（`_xm_<id>`=听书，其余按网易音乐下载）；用于后续回写按来源取元数据 */
    val source: String = localSourceFromFileName(fileName),
    /** 视频文件（有画面） */
    val isVideo: Boolean = false,
    /** R-511：视频文件名里的网易 id（数字 MV id 或 32 位 hex vid）；音频为 null */
    val videoId: String? = null,
) {
    /** 文件名是否已经是「xxx_id.ext」 */
    val hasId: Boolean get() = parseIdFromFileName(fileName) > 0
}

/**
 * 扫描设备上的音乐文件（不限目录）。
 * 下载时文件名是「歌名_id」，这里会把 id 抠出来，播放时用于补封面/歌词/评论。
 */
suspend fun queryLocalSongs(context: Context): List<LocalSong> = withContext(Dispatchers.IO) {
    val collection = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
        MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
    } else {
        MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
    }
    val projection = arrayOf(
        MediaStore.Audio.Media._ID,
        MediaStore.Audio.Media.TITLE,
        MediaStore.Audio.Media.ARTIST,
        MediaStore.Audio.Media.DURATION,
        MediaStore.Audio.Media.RELATIVE_PATH,
        MediaStore.Audio.Media.DISPLAY_NAME,
    )
    // 条件放宽：有些文件 IS_MUSIC=0（没元数据/在非媒体目录）或 duration=0，
    // 之前两道条件把它们全过滤掉了，表现为"扫不到任何歌"。
    val selection = buildString {
        append("(${MediaStore.Audio.Media.IS_MUSIC} != 0")
        append(" OR ${MediaStore.Audio.Media.MIME_TYPE} LIKE 'audio/%')")
        // 铃声/提示音通常都不到 90 秒，直接卡掉
        append(" AND ${MediaStore.Audio.Media.DURATION} >= $MIN_DURATION_MS")
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
            append(" AND ${MediaStore.Audio.Media.RELATIVE_PATH} NOT LIKE 'Ringtones%'")
            append(" AND ${MediaStore.Audio.Media.RELATIVE_PATH} NOT LIKE 'Notifications%'")
            append(" AND ${MediaStore.Audio.Media.RELATIVE_PATH} NOT LIKE 'Alarms%'")
            append(" AND ${MediaStore.Audio.Media.RELATIVE_PATH} NOT LIKE '%MIUI/ringtone%'")
            append(" AND ${MediaStore.Audio.Media.RELATIVE_PATH} NOT LIKE '%Android/media/audio%'")
        }
    }
    val out = mutableListOf<LocalSong>()
    runCatching {
        context.contentResolver.query(
            collection, projection, selection, null,
            "${MediaStore.Audio.Media.TITLE} ASC",
        )?.use { c ->
            val idCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
            val titleCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
            val artistCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
            val durCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
            val nameCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DISPLAY_NAME)
            val pathCol = c.getColumnIndex(MediaStore.Audio.Media.RELATIVE_PATH)
            while (c.moveToNext()) {
                val id = c.getLong(idCol)
                val fullName = c.getString(nameCol).orEmpty()
                // R-254：MediaStore 中断下载遗留的 .pending- 文件，不当作本地音乐展示
                if (isPendingName(fullName)) continue
                val fileName = fullName.substringBeforeLast('.').trim()
                val parsedId = parseIdFromFileName(fullName)
                val source = localSourceFromFileName(fullName)
                val metaTitle = c.getString(titleCol)?.takeIf { it.isNotBlank() && it != "<unknown>" }
                // 文件名形如「歌名_id / 歌名_xm_id」时，以文件名里的歌名为准：
                // 有些文件的元数据标题就是那串 id，直接用它列表里全是数字
                val title = when {
                    source == Track.SOURCE_XIMALAYA && parsedId > 0 ->
                        fileName.removeSuffix("_xm_$parsedId").ifBlank { metaTitle ?: fileName }
                    parsedId > 0 -> fileName.removeSuffix("_$parsedId").ifBlank { metaTitle ?: fileName }
                    else -> metaTitle ?: fileName.ifBlank { "未知歌曲" }
                }
                val artist = c.getString(artistCol)?.takeIf { it.isNotBlank() && it != "<unknown>" }
                    ?: fileName.substringBefore(" - ", "").takeIf { fileName.contains(" - ") }
                    ?: "未知歌手"
                out += LocalSong(
                    uri = ContentUris.withAppendedId(collection, id),
                    title = title,
                    artist = artist,
                    durationMs = c.getLong(durCol),
                    folder = if (pathCol >= 0) c.getString(pathCol)?.trimEnd('/').orEmpty() else "",
                    songId = parsedId,
                    fileName = fullName,
                )
            }
        }
    }

    // 视频文件在 MediaStore 的「视频表」里，音频表查不到，单独查一遍
    runCatching {
        val videoCollection = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
            MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        } else {
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        }
        val projection = arrayOf(
            MediaStore.Video.Media._ID,
            MediaStore.Video.Media.TITLE,
            MediaStore.Video.Media.DURATION,
            MediaStore.Video.Media.RELATIVE_PATH,
            MediaStore.Video.Media.DISPLAY_NAME,
            MediaStore.Video.Media.SIZE,
        )
        val selection = buildString {
            append("(${MediaStore.Video.Media.DURATION} >= $MIN_DURATION_MS")
            append(" OR ${MediaStore.Video.Media.DURATION} IS NULL)")
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                append(" AND ${MediaStore.Video.Media.RELATIVE_PATH} NOT LIKE 'DCIM%'")
                append(" AND ${MediaStore.Video.Media.RELATIVE_PATH} NOT LIKE 'Movies/Camera%'")
            }
        }
        context.contentResolver.query(
            videoCollection, projection, selection, null,
            "${MediaStore.Video.Media.TITLE} ASC",
        )?.use { c ->
            val idCol = c.getColumnIndexOrThrow(MediaStore.Video.Media._ID)
            val titleCol = c.getColumnIndexOrThrow(MediaStore.Video.Media.TITLE)
            val durCol = c.getColumnIndexOrThrow(MediaStore.Video.Media.DURATION)
            val pathCol = c.getColumnIndex(MediaStore.Video.Media.RELATIVE_PATH)
            val nameCol = c.getColumnIndexOrThrow(MediaStore.Video.Media.DISPLAY_NAME)
            while (c.moveToNext()) {
                val id = c.getLong(idCol)
                val fullName = c.getString(nameCol).orEmpty()
                if (isPendingName(fullName)) continue
                val stem = fullName.substringBeforeLast('.')
                if (isRingtonePath(fullName)) continue
                val parsedId = parseIdFromFileName(fullName)
                val source = localSourceFromFileName(fullName)
                val videoId = parseVideoRefFromFileName(fullName)
                val metaTitle = c.getString(titleCol)?.takeIf { it.isNotBlank() && it != "<unknown>" }
                val title = when {
                    source == Track.SOURCE_XIMALAYA && parsedId > 0 ->
                        stem.removeSuffix("_xm_$parsedId").ifBlank { metaTitle ?: stem }
                    parsedId > 0 -> stem.removeSuffix("_$parsedId").ifBlank { stem }
                    else -> metaTitle ?: stem.ifBlank { "未知视频" }
                }
                out += LocalSong(
                    uri = ContentUris.withAppendedId(videoCollection, id),
                    title = title,
                    artist = if (stem.contains(" - ")) stem.substringBefore(" - ") else "未知歌手",
                    durationMs = c.getLong(durCol),
                    folder = if (pathCol >= 0) c.getString(pathCol)?.trimEnd('/').orEmpty() else "",
                    songId = parsedId,
                    fileName = fullName,
                    isVideo = true,
                    videoId = videoId,
                )
            }
        }
        android.util.Log.d("mMusic", "local: with video=${out.size}")
    }

    // MediaStore 只索引常见音频格式（mp4/mkv/ape 等经常漏），
    // 把它已列出的目录再用文件系统补一遍，避免整类文件看不到
    runCatching {
        val root = android.os.Environment.getExternalStorageDirectory()
        val known = out.map { it.fileName }.toMutableSet()
        val folders = out.map { it.folder }.filter { it.isNotBlank() }.distinct()
        folders.forEach { folder ->
            val dir = java.io.File(root, folder)
            if (!dir.isDirectory) return@forEach
            dir.listFiles()?.forEach { f ->
                if (!f.isFile) return@forEach
                val ext = f.extension.lowercase()
                if (ext !in MEDIA_EXTS || f.length() < 200_000) return@forEach
                if (isPendingName(f.name)) return@forEach
                if (isRingtonePath(f.absolutePath)) return@forEach
                if (!known.add(f.name)) return@forEach
                val dur = readDurationMs(f)
                if (!durationOk(dur, f.length())) return@forEach
                val parsedId = parseIdFromFileName(f.name)
                val source = localSourceFromFileName(f.name)
                val name = f.nameWithoutExtension
                val isVideo = isVideoFileName(f.name)
                out += LocalSong(
                    uri = Uri.fromFile(f),
                    title = if (source == Track.SOURCE_XIMALAYA && parsedId > 0 && name.endsWith("_xm_$parsedId")) {
                        name.removeSuffix("_xm_$parsedId")
                    } else if (parsedId > 0 && name.endsWith("_$parsedId")) {
                        name.removeSuffix("_$parsedId")
                    } else {
                        name
                    },
                    artist = if (name.contains(" - ")) name.substringBefore(" - ") else "未知歌手",
                    durationMs = dur,
                    folder = folder,
                    songId = parsedId,
                    fileName = f.name,
                    isVideo = isVideo,
                    videoId = if (isVideo) parseVideoRefFromFileName(f.name) else null,
                )
            }
        }
        android.util.Log.d("mMusic", "local: mediastore+merge=${out.size}")
    }
    out
}

/** 转成播放器要的条目 */
fun List<LocalSong>.toPlaybackItems(): List<cn.mmusic.app.player.Playback.LocalItem> =
    map {
        cn.mmusic.app.player.Playback.LocalItem(
            it.uri, it.title, it.artist, it.songId,
            isVideo = it.isVideo || it.fileName.substringAfterLast('.', "").lowercase() in VIDEO_EXTS,
            source = it.source,
            videoId = it.videoId,
            durationMs = it.durationMs,
        )
    }

/**
 * 给本地文件改名。
 * 优先 MediaStore（App 自己下载的文件有权限）；不行再用文件路径，
 * 路径方式需要「所有文件访问」权限（MANAGE_EXTERNAL_STORAGE）。
 */
fun renameLocalFile(context: Context, song: LocalSong, newName: String): Boolean {
    val root = android.os.Environment.getExternalStorageDirectory().absolutePath
    val dir = if (song.folder.isBlank()) root else "$root/${song.folder}"
    val target = java.io.File(dir, newName)

    // 目标已存在就别改，否则系统会静默生成 "xxx (1).mp3"，看起来像成功其实没改
    if (target.exists()) {
        android.util.Log.w("mMusic", "rename skip, target exists: ${target.absolutePath}")
        return false
    }

    // ① 有「所有文件访问」时优先改真实文件（MediaStore 有些机型只改数据库不改磁盘）
    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R &&
        android.os.Environment.isExternalStorageManager()
    ) {
        if (renameByPath(context, song, newName)) return true
    }

    // ② 退而求其次：更新 MediaStore 记录
    val viaStore = runCatching {
        val values = android.content.ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, newName)
        }
        context.contentResolver.update(song.uri, values, null, null) > 0
    }.getOrDefault(false)

    // ③ 关键：不管走哪条路，都要确认磁盘上真的出现了新文件名
    val verified = target.exists() || (viaStore && waitForFile(target))
    if (!verified) {
        android.util.Log.w("mMusic", "rename reported ok but file not found: ${target.absolutePath}")
    }
    return verified
}

/** 媒体库改名可能有延迟，最多等 1 秒确认文件真的出现了 */
private fun waitForFile(f: java.io.File): Boolean {
    repeat(10) {
        if (f.exists()) return true
        runCatching { Thread.sleep(100) }
    }
    return f.exists()
}

/** 直接用 File.renameTo 改名，改完通知媒体库重新索引 */
private fun renameByPath(context: Context, song: LocalSong, newName: String): Boolean {
    if (song.fileName.isBlank()) return false
    val root = android.os.Environment.getExternalStorageDirectory().absolutePath
    val dir = if (song.folder.isBlank()) root else "$root/${song.folder}"
    val oldFile = java.io.File(dir, song.fileName)
    if (!oldFile.exists()) return false
    val newFile = java.io.File(dir, newName)
    if (newFile.exists()) return false
    val ok = runCatching { oldFile.renameTo(newFile) }.getOrDefault(false)
    if (ok) {
        // 新路径入索引、旧路径从索引里摘掉
        android.media.MediaScannerConnection.scanFile(
            context,
            arrayOf(newFile.absolutePath, oldFile.absolutePath),
            null,
            null,
        )
        android.util.Log.d("mMusic", "renameByPath ok: ${oldFile.name} -> ${newFile.name}")
    } else {
        android.util.Log.w("mMusic", "renameByPath failed: ${oldFile.absolutePath}")
    }
    return ok
}

/** 这些目录里放的基本都是铃声/提示音，整目录排除 */
private val RINGTONE_DIR_HINTS = listOf(
    "/Ringtones/", "/Notifications/", "/Alarms/", "/Android/media/audio/",
    "/MIUI/ringtone", "/MIUI/audio/", "/system/media/", "/Sounds/", "/Audio/ringtones",
)

/** 文件名里带这些词也当铃声 */
private val RINGTONE_NAME_HINTS = listOf(
    "ringtone", "notification", "铃声", "提示音", "闹钟", "录音", "recording", "voice memo",
)

/**
 * 时长是否达标。读不到时长（0）时用文件大小兜底：
 * APE 这类平台解码器不支持的格式拿不到时长，但 2MB 以上基本是整首歌。
 */
private fun durationOk(durationMs: Long, sizeBytes: Long): Boolean = when {
    durationMs <= 0 -> sizeBytes >= 800_000L
    else -> durationMs >= MIN_DURATION_MS
}

/** MediaStore 写文件中断会留下「.pending-xxx.ext」这样的隐藏名，列表里不该出现（R-254） */
internal fun isPendingName(name: String): Boolean = name.startsWith(".pending-")

private fun isRingtonePath(path: String): Boolean {
    val p = path.lowercase()
    if (RINGTONE_DIR_HINTS.any { p.contains(it.lowercase()) }) return true
    val name = p.substringAfterLast('/')
    return RINGTONE_NAME_HINTS.any { name.contains(it) }
}

/**
 * 「文件名里已经带 id」的唯一判据：**下划线 + 数字 + 点 + 扩展名**。
 *
 * 扩展名不限定具体类型，`.mp3 / .m4a / .flac / .ape / .mp4 / .wav / .ogg / .opus` 都算，
 * 因为 `[A-Za-z0-9]+` 匹配任意字母数字组合；大小写也兼容（`.MP3`）。
 *
 * 例：`山茶花_2038820566.flac` ✓ 命中；`1295009639.mp3` ✗ 不命中（纯数字名，需要改名）。
 */
private val ID_SUFFIX_REGEX = Regex("_(\\d+)\\.[A-Za-z0-9]+$")
private val XIMALAYA_ID_REGEX = Regex("_xm_(\\d+)\\.[A-Za-z0-9]+$")

/** R-510/R-511：本地视频判定（与本地列表/下载命名保持一致）。 */
internal fun isVideoFileName(fullName: String): Boolean =
    fullName.substringAfterLast('.', "").lowercase() in VIDEO_EXTS

/** R-510/R-511：从视频文件名取网易 id：数字 MV id 或 32 位 hex vid；没有返回 null。 */
internal fun parseVideoRefFromFileName(fullName: String): String? {
    if (!isVideoFileName(fullName)) return null
    val stem = fullName.substringBeforeLast('.')
    val numeric = Regex("_(\\d+)$").find(stem)?.groupValues?.getOrNull(1)
    if (numeric != null) return numeric
    val hex = Regex("_([A-Fa-f0-9]{24,})$").find(stem)?.groupValues?.getOrNull(1)
    if (hex != null && hex.any { it.isLetter() }) return hex
    return null
}

/** 从完整文件名里取 id；听书 `_xm_` 和音乐 `_id` 都返回数字 id */
internal fun parseIdFromFileName(fullName: String): Long =
    ID_SUFFIX_REGEX.find(fullName)?.groupValues?.getOrNull(1)?.toLongOrNull() ?: 0L

/** 从 `_xm_<id>.ext` 取喜马拉雅章节 id；非听书文件返回 0（R-483） */
internal fun parseXimalayaIdFromFileName(fullName: String): Long =
    XIMALAYA_ID_REGEX.find(fullName)?.groupValues?.getOrNull(1)?.toLongOrNull() ?: 0L

/** 本地文件名来源：`_xm_<id>` 为听书下载，其余按网易音乐处理（R-483） */
internal fun localSourceFromFileName(fullName: String): String =
    if (parseXimalayaIdFromFileName(fullName) > 0) Track.SOURCE_XIMALAYA else Track.SOURCE_NETEASE

/** 去掉下载文件名尾部 id（含听书 `_xm_`），仅用于文件名兜底标题（R-483） */
internal fun localFileNameTitle(fullName: String, fallback: String): String {
    val stem = fullName.substringBeforeLast('.').trim()
    val xm = parseXimalayaIdFromFileName(fullName)
    if (xm > 0) return stem.removeSuffix("_xm_$xm").ifBlank { fallback.ifBlank { stem.ifBlank { "未知歌曲" } } }
    val id = parseIdFromFileName(fullName)
    if (id > 0) return stem.removeSuffix("_$id").ifBlank { fallback.ifBlank { stem.ifBlank { "未知歌曲" } } }
    return fallback.ifBlank { stem.ifBlank { "未知歌曲" } }
}

/** 小于这个时长的当作铃声/提示音，不算音乐 */
private const val MIN_DURATION_MS = 90_000L

/** 常见的音乐目录，MediaStore 索引不到时直接扫这些地方 */
private val COMMON_MUSIC_DIRS = listOf(
    "Music", "Download", "Downloads", "netease/cloudmusic/Music", "qqmusic/song",
    "kgmusic/download", "MIUI/Music", "Documents",
)

private val AUDIO_EXTS = setOf("mp3", "flac", "m4a", "aac", "wav", "ogg", "opus", "wma", "ape")

/** 视频容器里也可能装着歌（MV、演唱会、从视频里拆的音轨），播放时只取音轨 */
private val VIDEO_EXTS = setOf("mp4", "m4v", "mkv", "mov", "webm", "avi", "flv", "ts", "wmv")

/** 扫描时两者都收 */
private val MEDIA_EXTS = AUDIO_EXTS + VIDEO_EXTS

/**
 * 兜底扫描：直接遍历常见目录找音频文件。
 * 需要「所有文件访问」权限；没有权限时会静默返回空。
 */
suspend fun scanByFileSystem(context: Context): List<LocalSong> = withContext(Dispatchers.IO) {
    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R &&
        !android.os.Environment.isExternalStorageManager()
    ) {
        return@withContext emptyList()
    }
    val root = android.os.Environment.getExternalStorageDirectory()
    val out = mutableListOf<LocalSong>()
    val seen = mutableSetOf<String>()
    for (dir in COMMON_MUSIC_DIRS) {
        val base = java.io.File(root, dir)
        if (!base.isDirectory) continue
        runCatching {
            base.walkTopDown().maxDepth(4).forEach { f ->
                if (out.size >= 500) return@forEach
                if (!f.isFile) return@forEach
                val ext = f.extension.lowercase()
                if (ext !in MEDIA_EXTS || f.length() < 200_000) return@forEach
                if (isPendingName(f.name)) return@forEach
                if (isRingtonePath(f.absolutePath)) return@forEach
                if (!seen.add(f.absolutePath)) return@forEach
                if (!durationOk(readDurationMs(f), f.length())) return@forEach
                val name = f.nameWithoutExtension
                val parsedId = parseIdFromFileName(f.name)
                val source = localSourceFromFileName(f.name)
                val isVideo = isVideoFileName(f.name)
                val title = when {
                    source == Track.SOURCE_XIMALAYA && parsedId > 0 ->
                        name.removeSuffix("_xm_$parsedId").ifBlank { name }
                    parsedId > 0 -> name.removeSuffix("_$parsedId").ifBlank { name }
                    else -> name
                }
                val artist = if (name.contains(" - ")) name.substringBefore(" - ") else "未知歌手"
                out += LocalSong(
                    uri = Uri.fromFile(f),
                    title = title,
                    artist = artist,
                    durationMs = 0,
                    folder = f.parentFile?.absolutePath?.removePrefix(root.absolutePath + "/").orEmpty(),
                    songId = parsedId,
                    fileName = f.name,
                    isVideo = isVideo,
                    videoId = if (isVideo) parseVideoRefFromFileName(f.name) else null,
                )
            }
        }
    }
    if (out.isEmpty()) {
        // 还没找到：整盘扫一遍（跳过系统/图片目录），上限 500 首
        runCatching {
            root.walkTopDown().maxDepth(6).forEach { f ->
                if (out.size >= 500) return@forEach
                if (f.isDirectory) return@forEach
                val path = f.absolutePath
                if (path.contains("/Android/") || path.contains("/DCIM/") ||
                    path.contains("/Pictures/") || path.contains("/.thumbnails/") ||
                    path.contains("/Camera/")
                ) return@forEach
                val ext = f.extension.lowercase()
                if (ext !in MEDIA_EXTS || f.length() < 200_000) return@forEach
                if (isRingtonePath(path)) return@forEach
                if (!seen.add(path)) return@forEach
                if (!durationOk(readDurationMs(f), f.length())) return@forEach
                val name = f.nameWithoutExtension
                val parsedId = parseIdFromFileName(f.name)
                val source = localSourceFromFileName(f.name)
                val title = when {
                    source == Track.SOURCE_XIMALAYA && parsedId > 0 ->
                        name.removeSuffix("_xm_$parsedId").ifBlank { name }
                    parsedId > 0 -> name.removeSuffix("_$parsedId").ifBlank { name }
                    else -> name
                }
                out += LocalSong(
                    uri = Uri.fromFile(f),
                    title = title,
                    artist = if (name.contains(" - ")) name.substringBefore(" - ") else "未知歌手",
                    durationMs = 0,
                    folder = f.parentFile?.absolutePath?.removePrefix(root.absolutePath + "/").orEmpty(),
                    songId = parsedId,
                    fileName = f.name,
                    isVideo = isVideoFileName(f.name),
                    videoId = if (isVideoFileName(f.name)) parseVideoRefFromFileName(f.name) else null,
                )
            }
        }
    }
    android.util.Log.d("mMusic", "offline scan by fs -> ${out.size}")
    out
}

/** 读本地音频时长（毫秒）；读不到就返回 0（当作短音频排除） */
private fun readDurationMs(f: java.io.File): Long = runCatching {
    val retriever = android.media.MediaMetadataRetriever()
    try {
        retriever.setDataSource(f.absolutePath)
        retriever.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION)
            ?.toLongOrNull() ?: 0L
    } finally {
        runCatching { retriever.release() }
    }
}.getOrDefault(0L)
