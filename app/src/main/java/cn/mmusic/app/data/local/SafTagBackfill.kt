package cn.mmusic.app.data.local

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.DocumentsContract
import cn.mmusic.app.data.api.Http
import cn.mmusic.app.data.api.LocalFixRepository
import cn.mmusic.app.data.api.MvRepository
import cn.mmusic.app.data.api.LyricRepository
import cn.mmusic.app.data.api.NeteaseClient
import cn.mmusic.app.data.model.Track
import cn.mmusic.app.data.model.toLrcText
import cn.mmusic.app.data.model.toYrcText
import cn.mmusic.app.data.ximalaya.listen.ListenApi
import cn.mmusic.app.player.MediaTagger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

/**
 * R-253：给「不是本 App 创建的文件」批量补内嵌标签。
 *
 * MediaStore 只允许 App 改自己创建的文件，所以对手动拷贝/别的 App 下载进来的文件，
 * 用 SAF 目录授权（ACTION_OPEN_DOCUMENT_TREE + 持久化授权）拿写权限，
 * 不用 MANAGE_EXTERNAL_STORAGE（用户明确反对「所有文件访问」）。
 *
 * 流程：递归扫目录内 .mp3/.flac/.m4a/.mp4/.m4v → 复制到缓存读现有标签 →
 * 音乐文件按网易 id/歌名搜索拉详情+歌词+封面，听书文件（`_xm_<id>`）按喜马拉雅章节 id
 * 拉 baseInfo 元数据+封面；MediaTagger 写入 → 覆盖回文档 → 用 MediaMetadataRetriever 回读标题校验。
 */
object SafTagBackfill {

    data class Item(val name: String, val uri: Uri)

    data class Summary(
        val scanned: Int,
        val tagged: Int,
        val already: Int,
        val unmatched: Int,
        val failed: Int,
        val errors: List<String> = emptyList(),
    ) {
        fun toText(): String = buildList {
            add("目录内共找到 $scanned 个 MP3/FLAC/M4A/MP4")
            add("已写入标签 $tagged 首")
            if (already > 0) add("本来就有标题/封面/歌词，跳过 $already 首")
            if (unmatched > 0) add("未匹配到来源歌曲 $unmatched 首（歌名不符或服务端限流）")
            if (failed > 0) add("写入失败 $failed 首（可能目录授权被收回/文件被占用）")
            errors.take(3).forEach { add("· $it") }
        }.joinToString("\n")
    }

    /** 递归列出目录内的 MP3/FLAC/M4A/MP4/M4V（跳过隐藏文件和 `.pending-` 残留） */
    fun collectAudioDocuments(context: Context, tree: Uri, max: Int = 2000): List<Item> {
        val out = mutableListOf<Item>()
        val rootId = runCatching { DocumentsContract.getTreeDocumentId(tree) }.getOrNull() ?: return out
        runCatching { collect(context, tree, rootId, 0, max, out) }
        return out
    }

    private fun collect(
        context: Context,
        tree: Uri,
        docId: String,
        depth: Int,
        max: Int,
        out: MutableList<Item>,
    ) {
        if (depth > 8 || out.size >= max) return
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, docId)
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
        )
        context.contentResolver.query(children, projection, null, null, null)?.use { c ->
            while (c.moveToNext() && out.size < max) {
                val id = c.getString(0) ?: continue
                val name = c.getString(1).orEmpty()
                val mime = c.getString(2).orEmpty()
                if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                    collect(context, tree, id, depth + 1, max, out)
                    continue
                }
                if (name.startsWith(".")) continue // .pending- 等系统残留不处理
                val ext = name.substringAfterLast('.', "").lowercase()
                if (ext !in setOf("mp3", "flac", "m4a", "mp4", "m4v")) continue
                out += Item(name, DocumentsContract.buildDocumentUriUsingTree(tree, id))
            }
        }
    }

    /**
     * 批量补标签。必须在 IO 线程调用；[onProgress] 会按首回报进度。
     */
    suspend fun run(
        context: Context,
        tree: Uri,
        client: NeteaseClient,
        listenApi: ListenApi = ListenApi(),
        onProgress: (String) -> Unit = {},
    ): Summary = withContext(Dispatchers.IO) {
        val json = Json { ignoreUnknownKeys = true; isLenient = true; coerceInputValues = true }
        val fixer = LocalFixRepository(client)
        val lyricRepo = LyricRepository(client)
        val mvRepo = MvRepository(client)
        val docs = collectAudioDocuments(context, tree)
        onProgress("目录内 ${docs.size} 首待检查")
        android.util.Log.d("mMusic", "saf tags: tree=$tree docs=${docs.size}")

        var tagged = 0
        var already = 0
        var unmatched = 0
        var failed = 0
        val errors = mutableListOf<String>()

        docs.forEachIndexed { index, doc ->
            onProgress("正在补标签 ${index + 1}/${docs.size}：${doc.name.take(20)}")
            val ext = doc.name.substringAfterLast('.', "").lowercase()
            val tmp = File(context.cacheDir, "saf_${System.nanoTime()}.$ext")
            try {
                val copied = runCatching {
                    context.contentResolver.openInputStream(doc.uri)?.use { input ->
                        tmp.outputStream().use { out -> input.copyTo(out) }
                    } != null && tmp.length() > 0
                }.getOrDefault(false)
                if (!copied) {
                    failed++
                    errors += doc.name
                    return@forEachIndexed
                }

                // 已有标题/封面/歌词的跳过，避免每次批量都重复请求；听书没有歌词，不要求歌词
                val current = runCatching {
                    LocalTagReader.read(context, Uri.fromFile(tmp))
                }.getOrNull()
                // R-511：视频文件名里的数字是 MV/视频 id，不是歌曲 id；不能走 /song/detail。
                val isVideo = isVideoFileName(doc.name)
                if (isVideo) {
                    val videoKey = parseVideoRefFromFileName(doc.name)
                    if (videoKey == null) {
                        // 没有 MV/视频 id 的视频不要盲猜歌名写标签，保留原文件标签。
                        if (!current?.title.isNullOrBlank() && (current?.coverBytes?.size ?: 0) > 0) already++
                        else unmatched++
                        return@forEachIndexed
                    }
                    val mvId = videoKey.toLongOrNull() ?: 0L
                    val vid = videoKey.takeIf { it.toLongOrNull() == null }
                    val remote = runCatching { mvRepo.meta(mvId, vid) }.getOrNull()
                    if (remote == null || (remote.title.isBlank() && remote.cover.isNullOrBlank())) {
                        failed++
                        errors += doc.name
                        return@forEachIndexed
                    }
                    val cover = runCatching { downloadCover(remote.cover) }.getOrNull()
                    val videoMeta = MediaTagger.Meta(
                        title = remote.title.ifBlank { current?.title?.takeIf { it.isNotBlank() }
                            ?: localFileNameTitle(doc.name, "") },
                        artist = remote.artist.ifBlank { current?.artist?.takeIf { it.isNotBlank() } ?: "未知歌手" },
                        album = null,
                        lyrics = null,
                        cover = cover ?: current?.coverBytes,
                        neteaseId = null,
                        yrc = null,
                    )
                    if (!MediaTagger.tag(tmp, ext, videoMeta)) {
                        failed++
                        errors += doc.name
                        android.util.Log.w("mMusic", "saf tags: video tag() false ${doc.name}")
                        return@forEachIndexed
                    }
                    val written = runCatching {
                        context.contentResolver.openOutputStream(doc.uri)?.use { out ->
                            tmp.inputStream().use { it.copyTo(out) }
                        } != null
                    }.getOrDefault(false)
                    val verified = written && runCatching {
                        val r = MediaMetadataRetriever()
                        try {
                            r.setDataSource(context, doc.uri)
                            val title = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)
                            title != null && title == videoMeta.title
                        } finally {
                            runCatching { r.release() }
                        }
                    }.getOrDefault(false)
                    android.util.Log.d(
                        "mMusic",
                        "saf tags: video ${doc.name} id=$videoKey written=$written verified=$verified " +
                            "cover=${videoMeta.cover?.size} title=${videoMeta.title}",
                    )
                    if (verified) {
                        tagged++
                        LocalTagCache.clear()
                    } else {
                        failed++
                        errors += doc.name
                    }
                    return@forEachIndexed
                }
                val source = localSourceFromFileName(doc.name)
                val isXimalaya = source == Track.SOURCE_XIMALAYA
                val hasTitle = !current?.title.isNullOrBlank()
                val hasArtist = !current?.artist.isNullOrBlank()
                val hasAlbum = !current?.album.isNullOrBlank()
                val hasCover = (current?.coverBytes?.size ?: 0) > 0
                val hasLyrics = !current?.lyrics.isNullOrBlank()
                // 听书：标题/歌手/专辑/封面齐全才跳过（不要求歌词）。
                // 网易：标题/歌手/专辑/封面齐全，且歌词已有或 id 说明补过，才跳过。
                if (hasTitle && hasArtist && hasAlbum && hasCover &&
                    (isXimalaya || hasLyrics || (current?.songId ?: 0L) > 0)
                ) {
                    already++
                    return@forEachIndexed
                }

                val fileNameId = parseIdFromFileName(doc.name)
                val ximalayaId = parseXimalayaIdFromFileName(doc.name)
                val tagId = current?.songId ?: 0L
                val nameQuery = current?.title?.takeIf { it.isNotBlank() }
                    ?: localFileNameTitle(doc.name, "")
                val songId = when {
                    isXimalaya -> ximalayaId.takeIf { it > 0 } ?: tagId
                    tagId > 0 -> tagId
                    fileNameId > 0 -> fileNameId
                    else -> runCatching { fixer.searchByName(nameQuery) }.getOrNull()?.first ?: 0L
                }
                if (songId <= 0) {
                    unmatched++
                    android.util.Log.d("mMusic", "saf tags: unmatched ${doc.name} source=$source")
                    return@forEachIndexed
                }

                val meta = if (isXimalaya) {
                    val remote = runCatching { listenApi.trackMeta(songId) }.getOrNull()
                    if (remote == null) {
                        failed++
                        errors += doc.name
                        android.util.Log.w("mMusic", "saf tags: ximalaya meta null for $songId (${doc.name})")
                        return@forEachIndexed
                    }
                    val cover = if (hasCover) null else runCatching { downloadCover(remote.cover) }.getOrNull()
                    // 只补缺字段；现有封面/歌词不覆盖
                    MediaTagger.Meta(
                        title = current?.title?.takeIf { it.isNotBlank() }
                            ?: remote.title.ifBlank { nameQuery },
                        artist = current?.artist?.takeIf { it.isNotBlank() }
                            ?: remote.artist.ifBlank { "未知歌手" },
                        album = current?.album?.takeIf { it.isNotBlank() }
                            ?: remote.album.takeIf { it.isNotBlank() },
                        lyrics = current?.lyrics,
                        cover = if (hasCover) current?.coverBytes else cover,
                        yrc = current?.yrc,
                    )
                } else {
                    val detail = runCatching {
                        json.decodeFromString<DetailEnvelope>(
                            client.get("/song/detail", mapOf("ids" to songId.toString())),
                        ).songs.firstOrNull()
                    }.getOrNull()
                    if (detail == null) {
                        failed++
                        errors += doc.name
                        android.util.Log.w("mMusic", "saf tags: detail null for $songId (${doc.name})")
                        return@forEachIndexed
                    }
                    val lyrics = runCatching { lyricRepo.load(songId) }.getOrNull()
                    val lrc = lyrics?.toLrcText()?.take(60_000)
                    val yrc = lyrics?.toYrcText()
                    val cover = runCatching { downloadCover(detail.al?.picUrl) }.getOrNull()
                    MediaTagger.Meta(
                        title = current?.title?.takeIf { it.isNotBlank() }
                            ?: detail.name.ifBlank { nameQuery },
                        artist = current?.artist?.takeIf { it.isNotBlank() }
                            ?: detail.artistsText.ifBlank { "未知歌手" },
                        album = current?.album?.takeIf { it.isNotBlank() } ?: detail.al?.name,
                        lyrics = lrc?.takeIf { it.isNotBlank() },
                        cover = cover,
                        neteaseId = songId,
                        yrc = yrc?.takeIf { it.isNotBlank() },
                    )
                }
                if (!MediaTagger.tag(tmp, ext, meta)) {
                    failed++
                    errors += doc.name
                    android.util.Log.w("mMusic", "saf tags: tag() false ${doc.name}")
                    return@forEachIndexed
                }

                // 覆盖回原文档：SAF 文档的 "w" 模式会截断重写
                val written = runCatching {
                    context.contentResolver.openOutputStream(doc.uri)?.use { out ->
                        tmp.inputStream().use { it.copyTo(out) }
                    } != null
                }.getOrDefault(false)
                // 回读校验：真的能从文档里读出新标题才算成功
                val verified = written && verifyTitle(context, doc.uri, meta.title)
                android.util.Log.d(
                    "mMusic",
                    "saf tags: ${doc.name} source=$source id=$songId written=$written verified=$verified " +
                        "cover=${meta.cover?.size} lrc=${meta.lyrics?.length} yrc=${meta.yrc?.length}",
                )
                if (verified) {
                    tagged++
                    LocalTagCache.clear()
                } else {
                    failed++
                    errors += doc.name
                }
            } catch (e: Exception) {
                failed++
                errors += doc.name
                android.util.Log.w("mMusic", "saf tags: ${doc.name} error ${e.message}")
            } finally {
                runCatching { tmp.delete() }
            }
        }

        localCoverRefresh(context)
        Summary(docs.size, tagged, already, unmatched, failed, errors)
    }

    private fun verifyTitle(context: Context, uri: Uri, expected: String): Boolean = runCatching {
        val r = MediaMetadataRetriever()
        try {
            r.setDataSource(context, uri)
            val title = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)
            title != null && title == expected
        } finally {
            runCatching { r.release() }
        }
    }.getOrDefault(false)

    private fun downloadCover(url: String?): ByteArray? {
        val fixed = url?.replace("http://", "https://")?.takeIf { it.isNotBlank() } ?: return null
        return runCatching {
            Http.client.newCall(
                okhttp3.Request.Builder()
                    .url(fixed)
                    .header("User-Agent", "Mozilla/5.0")
                    .build(),
            ).execute().use { r ->
                if (!r.isSuccessful) return@runCatching null
                val raw = r.body?.bytes() ?: return@runCatching null
                CoverUtil.compress(raw)
            }
        }.getOrNull()
    }

    /** 写完后让列表下次重新从文件读标签和封面（旧缓存可能是补标签前的空图） */
    private fun localCoverRefresh(context: Context) {
        LocalTagCache.clear()
        LocalCoverStore.clear(context)
    }

    @Serializable
    private data class DetailEnvelope(
        val code: Int = 0,
        val songs: List<Track> = emptyList(),
    )
}
