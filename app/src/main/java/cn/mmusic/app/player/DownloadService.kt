
package cn.mmusic.app.player

import java.io.File
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.IBinder
import android.provider.MediaStore
import androidx.core.app.NotificationCompat
import cn.mmusic.app.R
import cn.mmusic.app.data.DownloadItem
import cn.mmusic.app.data.DownloadQueue
import cn.mmusic.app.data.DownloadServicePaths
import cn.mmusic.app.data.DownloadStore
import cn.mmusic.app.data.model.Track
import cn.mmusic.app.data.model.toHttps
import cn.mmusic.app.data.model.toLrcText
import cn.mmusic.app.data.model.toYrcText
import cn.mmusic.app.data.api.CookieStore
import cn.mmusic.app.data.api.NeteaseClient
import cn.mmusic.app.data.maccms.MaccmsAuth
import cn.mmusic.app.data.ximalaya.XimalayaStore
import cn.mmusic.app.data.ximalaya.listen.ListenApi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

/**
 * 下载服务：歌曲下到 `Music/mMusic/audio`，MV/视频下到 `Music/mMusic/video`，
 * 写完插 MediaStore（IS_PENDING 期间不可见），系统音乐/相册 App 和文件管理器都能看到。
 */
class DownloadService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    /**
     * R-246 的临时「覆盖下载」已按用户要求回退：重复下载仍跳过已存在的文件。
     * 需要换音质重下时先删掉旧文件；留着开关方便以后做「重新下载」按钮。
     */

    private var lastFailReason: String? = null
    private var lastSkipped = false

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
    }

    private val http = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()

    private fun unitSummary(songs: Int, listens: Int): String = when {
        songs > 0 && listens > 0 -> "$songs 首、$listens 集"
        listens > 0 -> "$listens 集"
        songs > 0 -> "$songs 首"
        else -> "0 首"
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        DownloadStore.init(this)
        cn.mmusic.app.data.ximalaya.XimalayaStore.init(this)
        createChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val initial = buildNotification("准备下载…", 0, 0)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIF_ID,
                initial,
                android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            )
        } else {
            startForeground(NOTIF_ID, initial)
        }

        scope.launch {
            var done = 0
            var failed = 0
            var skipped = 0
            var doneSongs = 0
            var doneListens = 0
            var skippedSongs = 0
            var skippedListens = 0

            while (true) {
                val task = DownloadQueue.poll() ?: break
                val isListen = task.kind != "video" && task.source == Track.SOURCE_XIMALAYA
                val ok = runCatching { download(task) }
                    .onFailure { lastFailReason = "异常：${it.message?.take(60)}" }
                    .getOrDefault(false)
                if (!ok && lastFailReason == null) lastFailReason = "未知错误（请反馈版本与 MV 名）"

                if (ok) {
                    done++
                    if (isListen) doneListens++ else doneSongs++
                    if (lastSkipped) {
                        skipped++
                        if (isListen) skippedListens++ else skippedSongs++
                    }
                } else {
                    failed++
                }

                updateNotification(
                    "已完成 $done" + if (failed > 0) "，失败 $failed" else "",
                    done,
                    done + failed
                )
            }

            val reason = lastFailReason?.takeIf { failed > 0 }
            val text = if (failed == 0) "下载完成" else
                "完成 ${unitSummary(doneSongs, doneListens)}，失败 $failed 个${reason?.let { "：$it" }.orEmpty()}"
            updateNotification(text, done, 0)

            // R-249：结束统一 Toast 一次（批量也只弹一个），避免用户错过通知
            val fresh = done - skipped
            val freshSongs = doneSongs - skippedSongs
            val freshListens = doneListens - skippedListens
            val toast = when {
                done > 0 && failed == 0 && fresh == 0 ->
                    "文件已存在，跳过下载（${unitSummary(skippedSongs, skippedListens)}）"
                done > 0 && failed == 0 && skipped > 0 ->
                    "下载完成：${unitSummary(freshSongs, freshListens)}，已存在 ${unitSummary(skippedSongs, skippedListens)}"
                done > 0 && failed == 0 -> "下载完成：${unitSummary(doneSongs, doneListens)}"
                done > 0 && failed > 0 ->
                    "下载完成 ${unitSummary(freshSongs, freshListens)}，失败 $failed 个${reason?.let { "（$it）" }.orEmpty()}"
                failed > 0 -> "下载失败：${reason ?: "未知错误"}"
                else -> null
            }
            if (toast != null) {
                android.os.Handler(mainLooper).post {
                    android.widget.Toast.makeText(this@DownloadService, toast, android.widget.Toast.LENGTH_LONG).show()
                }
            }

            stopForeground(STOP_FOREGROUND_DETACH)
            stopSelf()
        }

        return START_NOT_STICKY
    }

    /** 文件名尾缀：音乐 `_<id>`，听书 `_xm_<id>`，避免跨源数字 id 冲突。 */
    private fun fileSuffix(songId: Long, source: String): String =
        if (source == Track.SOURCE_XIMALAYA) "xm_$songId" else "$songId"

    private fun likePattern(suffix: String): String =
        "%" + ("_" + suffix).replace("_", "\\_") + ".%"

    /** 目录里是否已经有「歌名_id」的文件（含之前下载/手工放入的） */
    private fun existingFile(songId: Long, source: String): Boolean {
        val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        } else {
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        }

        val projection = arrayOf(MediaStore.Audio.Media._ID)

        // 文件名以 _<songId>.<ext> 结尾；LIKE 的 _ 是通配符，这里用 ESCAPE 转义
        val selection = "${MediaStore.Audio.Media.DISPLAY_NAME} LIKE ? ESCAPE '\\'" +
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                " AND ${MediaStore.Audio.Media.IS_PENDING} = 0"
            } else {
                ""
            }

        return runCatching {
            contentResolver.query(
                collection,
                projection,
                selection,
                arrayOf(likePattern(fileSuffix(songId, source))),
                null
            )?.use { it.count > 0 } == true
        }.getOrDefault(false)
    }

    /**
     * 解析下载地址（和播放同一套机制，R-257）：
     * 1. `/song/url/v1` 取指定音质；返回 30 秒试听（`freeTrialInfo`）视为不可用；
     * 2. 地址做远端可用性校验（HTTP / content-type / 大小，不卡时长）；
     * 3. v1 不可用再看 `/song/url/match`（解灰拿全曲），同样校验。
     */
    private suspend fun resolveDownloadUrl(
        client: NeteaseClient,
        songId: Long,
        quality: String
    ): String? {
        var trialOnly = false

        // 1. 优先请求 /song/url/v1
        val body = runCatching {
            client.get(
                "/song/url/v1",
                mapOf(
                    "id" to songId.toString(),
                    "level" to quality
                )
            )
        }.getOrNull()

        val item = body?.let {
            runCatching {
                json.decodeFromString<SongUrlResponse>(it).data.firstOrNull()
            }.getOrNull()
        }
        val v1Url = item?.url?.takeIf { it.isNotBlank() }

        if (item?.isTrialOnly() == true) {
            // 试听没有意义：不下载 30 秒片段，直接走 match 拿全曲
            trialOnly = true
            android.util.Log.d(
                "mMusic",
                "download v1 trial ${item.freeTrialInfo?.end}s: id=$songId -> match"
            )
        } else if (v1Url != null) {
            val finalUrl = RemoteMediaCheck.cleanUrl(v1Url)
            val info = RemoteMediaCheck.check(finalUrl, item.size)
            if (info != null) {
                android.util.Log.d(
                    "mMusic",
                    "download v1 valid: id=$songId, size=${info.sizeBytes}, url=$finalUrl"
                )
                return finalUrl
            }
            android.util.Log.w("mMusic", "download v1 url invalid: id=$songId -> match")
        }

        // 2. v1 不可用：解灰拿全曲只对已登录且用户组 > 2 开放
        if (!MaccmsAuth.canUnlockFullSong) {
            android.util.Log.d("mMusic", "download match skipped: no privilege, id=$songId (login=${MaccmsAuth.isLoggedIn}, group=${MaccmsAuth.groupId})")
            return null
        }
        val matchBody = runCatching {
            client.get(
                "/song/url/match",
                mapOf("id" to songId.toString())
            )
        }.getOrNull() ?: run {
            if (trialOnly) lastFailReason = "该歌曲只有 30 秒试听，未能获取全曲"
            return null
        }

        val matchResp = runCatching {
            json.decodeFromString<SongUrlMatchResponse>(matchBody)
        }.getOrNull() ?: run {
            if (trialOnly) lastFailReason = "该歌曲只有 30 秒试听，未能获取全曲"
            return null
        }

        if (matchResp.code != 200) {
            if (trialOnly) lastFailReason = "该歌曲只有 30 秒试听，未能获取全曲"
            return null
        }

        // 优先使用 data，其次使用 proxyUrl
        val matchUrl = matchResp.data
            ?.takeIf { it.isNotBlank() }
            ?: matchResp.proxyUrl?.takeIf { it.isNotBlank() }
            ?: return null

        // 3. 和播放一样清理地址（去掉 from=bodian / 签名参数，升级 https），再校验
        val finalUrl = RemoteMediaCheck.cleanUrl(matchUrl)
        val info = RemoteMediaCheck.check(finalUrl, 0)
        if (info == null) {
            lastFailReason = if (trialOnly) {
                "该歌曲只有 30 秒试听，且全曲地址不可用"
            } else {
                "下载地址不可用（服务器返回的不是音频文件）"
            }
            return null
        }

        android.util.Log.d(
            "mMusic",
            "download match valid: id=$songId, size=${info.sizeBytes}, url=$finalUrl"
        )
        return finalUrl
    }

    private suspend fun download(task: DownloadQueue.Task): Boolean {
        lastFailReason = null
        lastSkipped = false
        if (task.kind == "video") return downloadVideo(task)
        val suffix = fileSuffix(task.songId, task.source)
        // R-246：临时覆盖版——已存在则删除旧文件后重新下载（换音质重下用）
        if (existingFile(task.songId, task.source)) {
            if (!task.forceOverwrite) {
                android.util.Log.d("mMusic", "download skip, file exists for ${task.songId}")
                lastSkipped = true
                return true
            }
            android.util.Log.d("mMusic", "download overwrite, purge old file for ${task.songId}")
            purgeExistingAudio(task.songId, task.source)
        }

        val cookies = CookieStore(this)
        val client = NeteaseClient(cookies)

        // 获取下载地址：听书走 baseInfo+AES；音乐仍 v1 优先/match 兜底。
        var listenError: String? = null
        val url = if (task.source == Track.SOURCE_XIMALAYA) {
            try {
                ListenApi().trackPlayUrl(task.songId)
            } catch (e: Exception) {
                listenError = e.message
                null
            }
        } else {
            resolveDownloadUrl(client, task.songId, task.quality)
        } ?: run {
            lastFailReason = listenError?.takeIf { it.isNotBlank() } ?: "未找到可用下载地址"
            android.util.Log.w(
                "mMusic",
                "download skip, no url available for ${task.songId} source=${task.source}"
            )
            return false
        }

        android.util.Log.d(
            "mMusic",
            "download url resolved for ${task.songId} source=${task.source}: $url"
        )

        val requestBuilder = Request.Builder()
            .url(url)
            .header("User-Agent", "Mozilla/5.0")
        if (task.source == Track.SOURCE_XIMALAYA) {
            requestBuilder.header("Referer", "https://www.ximalaya.com/")
            val xmCookie = XimalayaStore.webCookie()
            if (xmCookie.isNotBlank()) requestBuilder.header("Cookie", xmCookie)
        }
        val request = requestBuilder.build()

        http.newCall(request).execute().use { resp ->
            if (!resp.isSuccessful) return false

            val contentType = resp.body?.contentType()?.toString()
            val stream = resp.body?.byteStream() ?: return false

            val pair = if (task.source == Track.SOURCE_XIMALAYA) {
                audioMetaFor(url, contentType)
            } else if (url.contains(".flac", ignoreCase = true)) {
                "audio/flac" to "flac"
            } else {
                "audio/mpeg" to "mp3"
            }
            val (mime, ext) = pair

            // 命名成「歌名_id」：以后播本地时能从文件名里解析出 songId，
            // 用 /song/detail、歌词、评论接口把封面和详情补齐
            // 先截断歌名，再拼 _songId，保证 id 永远不会被截掉，下载去重才可靠
            val safeBase = task.name.replace(Regex("[/\\\\:*?\"<>|]"), "_").take(70)
            val safeName = "${safeBase}_$suffix.$ext"

            val values = ContentValues().apply {
                put(MediaStore.Audio.Media.DISPLAY_NAME, safeName)
                put(MediaStore.Audio.Media.MIME_TYPE, mime)
                put(MediaStore.Audio.Media.ARTIST, task.artist)
                put(MediaStore.Audio.Media.TITLE, task.name)
                put(MediaStore.Audio.Media.IS_PENDING, 1)

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    // R-474：音频按模块(music/audiobook)→专辑分目录；旧平铺文件兼容保留
                    put(
                        MediaStore.Audio.Media.RELATIVE_PATH,
                        DownloadServicePaths.audioRelative(task.source, task.album),
                    )
                }
            }

            val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            } else {
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
            }

            // R-229：先落到缓存文件，写入歌词/封面/演唱者等标签后再复制进 MediaStore
            val tmp = java.io.File(cacheDir, "dl_$suffix.$ext")
            var size = 0L
            try {
                tmp.outputStream().use { out -> stream.copyTo(out) }
                val meta = buildTagMeta(client, task)
                val tagged = runCatching { MediaTagger.tag(tmp, ext, meta) }.getOrDefault(false)
                android.util.Log.d("mMusic", "tag ${task.songId}: $tagged")
            } catch (e: Throwable) {
                android.util.Log.w("mMusic", "download write failed: ${e.message}")
                runCatching { tmp.delete() }
                return false
            }

            val uri: Uri = runCatching { contentResolver.insert(collection, values) }
                .onFailure { lastFailReason = "无法创建媒体记录：${it.message?.take(60)}" }
                .getOrNull() ?: run {
                if (lastFailReason == null) lastFailReason = "无法创建媒体记录（存储权限？）"
                runCatching { tmp.delete() }
                return false
            }

            try {
                val out = contentResolver.openOutputStream(uri)

                if (out == null) {
                    contentResolver.delete(uri, null, null)
                    runCatching { tmp.delete() }
                    return false
                }

                out.use { tmp.inputStream().copyTo(it) }
                size = tmp.length()
            } catch (e: Throwable) {
                android.util.Log.w("mMusic", "download copy failed: ${e.message}")
                runCatching { contentResolver.delete(uri, null, null) }
                runCatching { tmp.delete() }
                return false
            } finally {
                runCatching { tmp.delete() }
            }

            values.clear()
            values.put(MediaStore.Audio.Media.IS_PENDING, 0)

            contentResolver.update(uri, values, null, null)

            DownloadStore.add(
                DownloadItem(
                    songId = task.songId,
                    name = task.name,
                    artist = task.artist,
                    coverUrl = task.coverUrl,
                    quality = task.quality,
                    uri = uri.toString(),
                    sizeBytes = size,
                    createdAt = System.currentTimeMillis(),
                    source = task.source,
                    album = task.album,
                )
            )

            return true
        }
    }

    /** 从 URL 路径 + Content-Type 推断扩展名，不强行改成 mp4（R-206） */
    private fun extensionFor(url: String, contentType: String?): Pair<String, String> {
        val path = runCatching { android.net.Uri.parse(url).path }.getOrNull().orEmpty()
        val raw = path.substringAfterLast('.', "").lowercase()
        val allowed = setOf("mp4", "flv", "mkv", "webm", "mov", "m4v", "avi", "ts", "3gp")
        val ct = contentType?.lowercase().orEmpty()
        val ext = if (raw in allowed) raw else when {
            "webm" in ct -> "webm"
            "flv" in ct -> "flv"
            "quicktime" in ct -> "mov"
            "matroska" in ct -> "mkv"
            "mp2t" in ct || "mpegts" in ct -> "ts"
            "3gpp" in ct -> "3gp"
            "x-msvideo" in ct -> "avi"
            else -> "mp4"
        }
        val mime = when (ext) {
            "webm" -> "video/webm"
            "flv" -> "video/x-flv"
            "mov" -> "video/quicktime"
            "mkv" -> "video/x-matroska"
            "ts" -> "video/mp2t"
            "3gp" -> "video/3gpp"
            "avi" -> "video/x-msvideo"
            else -> "video/mp4"
        }
        return ext to mime
    }

    /** 喜马拉雅音频扩展名/MIME：baseInfo 可能给 m4a/mp3/aac，按 URL 后缀优先。 */
    private fun audioMetaFor(url: String, contentType: String?): Pair<String, String> {
        val path = runCatching { android.net.Uri.parse(url).path }.getOrNull().orEmpty()
        val raw = path.substringAfterLast('.', "").lowercase()
        val ct = contentType?.lowercase().orEmpty()
        val ext = when {
            raw in setOf("mp3", "m4a", "aac", "flac", "ogg", "opus", "wav") -> raw
            ct.contains("flac") -> "flac"
            ct.contains("mp4") || ct.contains("m4a") -> "m4a"
            ct.contains("aac") -> "aac"
            ct.contains("ogg") || ct.contains("opus") -> "ogg"
            ct.contains("mpeg") || ct.contains("mp3") -> "mp3"
            else -> "mp3"
        }
        val mime = when (ext) {
            "m4a" -> "audio/mp4"
            "aac" -> "audio/aac"
            "flac" -> "audio/flac"
            "ogg", "opus" -> "audio/ogg"
            "wav" -> "audio/wav"
            else -> "audio/mpeg"
        }
        return mime to ext
    }

    /** 视频/MV 下载：落 Music/mMusic/video，插 MediaStore.Video（R-203/R-204） */
    /** 把封面统一转成 JPEG（限制边长），避免大图/PNG 导致 APIC 过大或部分播放器不认 */
    private fun compressCover(bytes: ByteArray): ByteArray? =
        cn.mmusic.app.data.local.CoverUtil.compress(bytes)

    /** R-229：下载时抓取曲目详情/歌词/封面，用于写入文件标签（失败不影响下载） */
    private suspend fun buildTagMeta(client: NeteaseClient, task: DownloadQueue.Task): MediaTagger.Meta {
        if (task.source == Track.SOURCE_XIMALAYA) {
            val coverUrl = task.coverUrl?.replace("http://", "https://")
            val cover = coverUrl?.let { url ->
                runCatching {
                    http.newCall(
                        Request.Builder().url(url).header("User-Agent", "Mozilla/5.0")
                            .header("Referer", "https://www.ximalaya.com/").build(),
                    ).execute().use { r ->
                        if (!r.isSuccessful) return@runCatching null
                        val bytes = r.body?.bytes() ?: return@runCatching null
                        compressCover(bytes)
                    }
                }.getOrNull()
            }
            return MediaTagger.Meta(
                title = task.name,
                artist = task.artist,
                album = task.album.takeIf { it.isNotBlank() },
                cover = cover,
            )
        }
        val track = runCatching {
            cn.mmusic.app.data.api.LikeRepository(client).songs(listOf(task.songId)).firstOrNull()
        }.getOrNull()
        val lyrics = runCatching {
            cn.mmusic.app.data.api.LyricRepository(client).load(task.songId)
        }.getOrNull()
        val coverUrl = (track?.al?.picUrl ?: task.coverUrl)?.replace("http://", "https://")
        val cover = coverUrl?.let { url ->
            runCatching {
                http.newCall(Request.Builder().url(url).header("User-Agent", "Mozilla/5.0").build())
                    .execute().use { r ->
                        if (!r.isSuccessful) return@runCatching null
                        val bytes = r.body?.bytes() ?: return@runCatching null
                        // 网易封面可能是 3MB+ 的 PNG，直接塞 APIC 又大又慢：统一压成 JPEG
                        compressCover(bytes)
                    }
            }.getOrNull()
        }
        return MediaTagger.Meta(
            title = track?.name ?: task.name,
            artist = track?.artistsText?.ifBlank { task.artist } ?: task.artist,
            album = track?.al?.name,
            lyrics = lyrics?.toLrcText()?.takeIf { it.isNotBlank() },
            yrc = lyrics?.toYrcText(),
            cover = cover,
            neteaseId = task.songId,
        )
    }

    private suspend fun downloadVideo(task: DownloadQueue.Task): Boolean {
        val key = task.vid?.takeIf { it.isNotBlank() } ?: task.mvId.toString()
        android.util.Log.d("mMusic", "video task name=${task.name} vid=${task.vid} mvId=${task.mvId} key=$key")
        if (key.isBlank() || key == "0") {
            lastFailReason = "缺少 MV/视频 id"
            return false
        }
        purgePendingVideo(key)
        if (existingVideoFile(key)) {
            if (!task.forceOverwrite) {
                android.util.Log.d("mMusic", "video download skip, exists: $key")
                lastSkipped = true
                return true
            }
            android.util.Log.d("mMusic", "video download overwrite, purge: $key")
            purgeExistingVideo(key)
        }

        val client = NeteaseClient(CookieStore(this))
        val url = resolveVideoUrl(client, task) ?: run {
            lastFailReason = "解析地址失败（该 MV 可能需要会员/已下架）"
            android.util.Log.w("mMusic", "video download: no url for ${task.name}")
            return false
        }
        // R-257：视频地址也做一次远端检查（不卡时长；HEAD/Range 都证明不了就放行，交给真正的下载）
        val precheck = RemoteMediaCheck.check(url, knownSize = 0, allowMmr = false)
        if (precheck == null) {
            lastFailReason = "视频地址不可用（服务器返回的不是视频文件）"
            return false
        }
        android.util.Log.d(
            "mMusic",
            "video precheck size=${precheck.sizeBytes}: ${url.take(120)}"
        )

        fun fetch(u: String): okhttp3.Response? = runCatching {
            http.newCall(
                Request.Builder()
                    .url(u)
                    .header("User-Agent", "Mozilla/5.0")
                    .header("Referer", "https://music.163.com/")
                    .build(),
            ).execute()
        }.onFailure { lastFailReason = "网络错误：${it.message?.take(40)}" }.getOrNull()

        var resp = fetch(url)
        if (resp != null && !resp.isSuccessful && url.startsWith("http://")) {
            // 部分网络/CDN 只允许 https，切一次再试
            runCatching { resp.close() }
            resp = fetch(url.replaceFirst("http://", "https://"))
        }
        if (resp == null) return false

        resp.use { r ->
            android.util.Log.d("mMusic", "video resp code=${r.code} len=${r.body?.contentLength()}")
            if (!r.isSuccessful) {
                lastFailReason = "服务器返回 HTTP ${r.code}"
                return false
            }
            val stream = r.body?.byteStream() ?: run {
                lastFailReason = "响应为空"
                return false
            }

            val safeBase = task.name.replace(Regex("[/\\\\:*?\"<>|]"), "_").take(70)
            // R-206：和音频一致 name_id.ext，扩展名跟原文件（URL/Content-Type），不写死 mp4
            val (ext, mime) = extensionFor(url, resp.body?.contentType()?.toString())
            val safeName = safeBase + "_" + key + "." + ext

            val values = ContentValues().apply {
                put(MediaStore.Video.Media.DISPLAY_NAME, safeName)
                put(MediaStore.Video.Media.MIME_TYPE, mime)
                put(MediaStore.Video.Media.TITLE, task.name)
                put(MediaStore.Video.Media.ARTIST, task.artist)
                put(MediaStore.Video.Media.IS_PENDING, 1)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    // R-474：视频按模块(mv)→视频名分目录
                    put(
                        MediaStore.Video.Media.RELATIVE_PATH,
                        DownloadServicePaths.videoRelative(task.name),
                    )
                }
            }

            val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            } else {
                MediaStore.Video.Media.EXTERNAL_CONTENT_URI
            }

            // R-268：先落 cache 临时文件再写标签，最后复制进 MediaStore。
            // MediaStore 的 DATA 路径在部分 ROM 上不允许直接 RandomAccessFile 写入（实测 tag=false），
            // 所以不能边下边写；多一次临时文件复制换来 MP4/M4A 标签可用。
            val tmp = File(cacheDir, "video_dl_${key}_${System.currentTimeMillis()}.$ext")
            var mediaUri: Uri? = null
            try {
                stream.use { input -> tmp.outputStream().use { input.copyTo(it) } }
                if (ext == "mp4" || ext == "m4v" || ext == "m4a") {
                    val meta = buildVideoTagMeta(task)
                    val tagged = MediaTagger.tag(tmp, ext, meta)
                    android.util.Log.d("mMusic", "video tag $ext: $tagged (cache, ${tmp.length()} bytes)")
                }
                val inserted: Uri = runCatching { contentResolver.insert(collection, values) }
                    .onFailure { lastFailReason = "无法创建媒体记录：${it.message?.take(60)}" }
                    .getOrNull() ?: run {
                    if (lastFailReason == null) lastFailReason = "无法创建媒体记录（存储权限？）"
                    return false
                }
                mediaUri = inserted
                try {
                    val out = contentResolver.openOutputStream(inserted)
                    if (out == null) {
                        lastFailReason = "无法打开输出文件（存储权限？）"
                        contentResolver.delete(inserted, null, null)
                        return false
                    }
                    out.use { tmp.inputStream().use { input -> input.copyTo(it) } }
                } catch (e: Throwable) {
                    lastFailReason = "写入视频失败：${e.message?.take(60)}"
                    android.util.Log.w("mMusic", "video write failed: ${e.message}")
                    runCatching { contentResolver.delete(inserted, null, null) }
                    return false
                }
            } finally {
                runCatching { tmp.delete() }
            }
            val uri: Uri = mediaUri ?: run {
                lastFailReason = "无法创建媒体记录（存储权限？）"
                return false
            }

            values.clear()
            values.put(MediaStore.Video.Media.IS_PENDING, 0)
            contentResolver.update(uri, values, null, null)

            android.util.Log.d("mMusic", "video saved: $safeName")

            // R-205：视频也进「下载管理」列表，便于查看/播放/删除
            DownloadStore.add(
                DownloadItem(
                    songId = 0,
                    name = task.name,
                    artist = task.artist,
                    coverUrl = task.coverUrl,
                    quality = "",
                    uri = uri.toString(),
                    sizeBytes = contentResolver.query(
                        uri,
                        arrayOf(MediaStore.Video.Media.SIZE),
                        null,
                        null,
                        null,
                    )?.use { c -> if (c.moveToFirst()) c.getLong(0) else 0L } ?: 0L,
                    createdAt = System.currentTimeMillis(),
                    kind = "video",
                    vid = task.vid,
                    mvId = task.mvId,
                    ext = ext,
                )
            )
            return true
        }
    }

    /** R-268：视频标签用的元数据（标题/播主/封面），不写歌词/id */
    private suspend fun buildVideoTagMeta(task: DownloadQueue.Task): MediaTagger.Meta {
        val cover = runCatching {
            val raw = task.coverUrl?.takeIf { it.isNotBlank() } ?: return@runCatching null
            val url = raw.replaceFirst("http://", "https://")
            http.newCall(
                Request.Builder().url(url).header("User-Agent", "Mozilla/5.0").build(),
            ).execute().use { r ->
                if (!r.isSuccessful) return@runCatching null
                val bytes = r.body?.bytes() ?: return@runCatching null
                cn.mmusic.app.data.local.CoverUtil.compress(bytes)
            }
        }.getOrNull()
        return MediaTagger.Meta(
            title = task.name,
            artist = task.artist,
            cover = cover,
        )
    }

    /** 解析视频地址：hex vid 走 /video/url，MV/数字 id 走 /mv/url */
    private suspend fun resolveVideoUrl(client: NeteaseClient, task: DownloadQueue.Task): String? {
        val vid = task.vid?.takeIf { it.isNotBlank() }
        if (vid != null) {
            val body = runCatching { client.get("/video/url", mapOf("id" to vid)) }.getOrNull()
            val url = body?.let { b ->
                runCatching {
                    json.parseToJsonElement(b).jsonObject["urls"]?.jsonArray?.firstOrNull()?.let { e ->
                        runCatching { e.jsonObject["url"]?.jsonPrimitive?.contentOrNull }.getOrNull()
                            ?: runCatching { e.jsonPrimitive.contentOrNull }.getOrNull()
                    }
                }.getOrNull()
            }
            if (!url.isNullOrBlank()) return url.toHttps()
        }
        val mvid = task.mvId.takeIf { it > 0 } ?: vid?.toLongOrNull()
        if (mvid != null && mvid > 0) {
            // 某些 MV 只提供特定分辨率：先不传 r，再依次试 1080/720/480
            for (r in listOf(null, "1080", "720", "480")) {
                val params = mutableMapOf("id" to mvid.toString())
                if (r != null) params["r"] = r
                val body = runCatching { client.get("/mv/url", params) }.getOrNull() ?: continue
                val u = runCatching {
                    json.parseToJsonElement(body).jsonObject["data"]?.jsonObject
                        ?.get("url")?.jsonPrimitive?.contentOrNull
                }.getOrNull()
                if (!u.isNullOrBlank()) return u.toHttps()
            }
            // 再兜底试 /video/url（有的条目实质是视频）
            val vbody = runCatching { client.get("/video/url", mapOf("id" to mvid.toString())) }.getOrNull()
            val vurl = vbody?.let { b ->
                runCatching {
                    json.parseToJsonElement(b).jsonObject["urls"]?.jsonArray?.firstOrNull()?.let { e ->
                        runCatching { e.jsonObject["url"]?.jsonPrimitive?.contentOrNull }.getOrNull()
                            ?: runCatching { e.jsonPrimitive.contentOrNull }.getOrNull()
                    }
                }.getOrNull()
            }
            if (!vurl.isNullOrBlank()) return vurl.toHttps()
        }
        return null
    }

    /** R-246：删除同 id 的旧音频（行+文件），用于覆盖下载 */
    private fun purgeExistingAudio(songId: Long, source: String = Track.SOURCE_NETEASE) {
        runCatching {
            val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            } else {
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
            }
            contentResolver.delete(
                collection,
                MediaStore.Audio.Media.DISPLAY_NAME + " LIKE ? ESCAPE '\\'",
                arrayOf(likePattern(fileSuffix(songId, source))),
            )
            cn.mmusic.app.data.DownloadStore.remove(songId, source)
        }
    }

    /** R-246：删除同 key 的旧视频（行+文件），用于覆盖下载 */
    private fun purgeExistingVideo(key: String) {
        runCatching {
            val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            } else {
                MediaStore.Video.Media.EXTERNAL_CONTENT_URI
            }
            contentResolver.delete(
                collection,
                MediaStore.Video.Media.DISPLAY_NAME + " LIKE ? ESCAPE '\\'",
                arrayOf("%\\_" + key + ".%"),
            )
            cn.mmusic.app.data.DownloadStore.removeByKey("v:" + key)
        }
    }

    /** 上次下载被系统杀掉会留下 IS_PENDING 的孤儿行，不清理会让后续下载一直被跳过 */
    private fun purgePendingVideo(key: String) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return
        runCatching {
            val collection = MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            contentResolver.delete(
                collection,
                MediaStore.Video.Media.DISPLAY_NAME + " LIKE ? ESCAPE '\\' AND " +
                    MediaStore.Video.Media.IS_PENDING + " = 1",
                arrayOf("%\\_" + key + ".%"),
            )
        }
    }

    private fun existingVideoFile(key: String): Boolean {
        val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        } else {
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        }
        val selection = MediaStore.Video.Media.DISPLAY_NAME + " LIKE ? ESCAPE '\\'" +
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                " AND " + MediaStore.Video.Media.IS_PENDING + " = 0"
            } else {
                ""
            }
        return runCatching {
            contentResolver.query(
                collection,
                arrayOf(MediaStore.Video.Media._ID),
                selection,
                arrayOf("%\\_" + key + ".%"),
                null,
            )?.use { it.count > 0 } == true
        }.getOrDefault(false)
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "下载",
                NotificationManager.IMPORTANCE_LOW
            )

            getSystemService(NotificationManager::class.java)
                ?.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(
        text: String,
        progress: Int,
        max: Int
    ) =
        NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("mMusic 下载")
            .setContentText(text)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setProgress(if (max > 0) max else 0, progress, max <= 0)
            .setOngoing(true)
            .build()

    private fun updateNotification(
        text: String,
        progress: Int,
        max: Int
    ) {
        getSystemService(NotificationManager::class.java)
            ?.notify(NOTIF_ID, buildNotification(text, progress, max))
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL_ID = "mmusic_download"
        private const val NOTIF_ID = 2001
        const val AUDIO_RELATIVE_PATH = DownloadServicePaths.AUDIO
        // MediaStore.Video 只允许 Movies/DCIM/Pictures 作为一级目录；写 Music/ 会抛
        // "Primary directory Music not allowed"，之前只有授予「所有文件访问」才侥幸能写
        const val VIDEO_RELATIVE_PATH = DownloadServicePaths.VIDEO

        fun enqueue(context: Context, task: DownloadQueue.Task) {
            DownloadQueue.push(task)

            val intent = Intent(context, DownloadService::class.java)

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }
    }
}
