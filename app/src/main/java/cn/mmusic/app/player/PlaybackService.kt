@file:androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])

package cn.mmusic.app.player

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.view.KeyEvent
import androidx.core.app.NotificationCompat
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaSession

/**
 * 后台播放的唯一宿主（阶段 6b：单会话 + 归属切换 / D-51）：
 *  - **一个** MediaSession，`PlaybackService` 是它的宿主（前台服务 + 媒体通知）；
 *  - 音频（`Playback` 的 ExoPlayer）与影视（`VideoSession` 的 ExoPlayer）各有一个播放器，
 *    但同一时刻只有一个被 Session 指向（`session.setPlayer(...)`）；
 *  - 锁屏 / 通知 / 媒体键 / 车机读到的永远是当前 owner 的元数据：
 *    音频 → 歌名 + 当前歌词行；影视 → 片名 + 第 N 集。
 *
 * 归属由 [PlaybackOwnership] 记录：影视播放页 `claimVideo(player)`，关闭/切走 `releaseVideo()`。
 */
internal fun isAllowedMediaController(
    packageName: String?,
    uid: Int,
    trusted: Boolean,
    ownPackage: String,
): Boolean =
    trusted ||
        packageName == ownPackage ||
        packageName == "com.google.android.projection.gearhead" ||
        packageName == "com.google.android.gms" ||
        packageName == "com.android.systemui" ||
        packageName == "com.android.bluetooth" ||
        packageName == "com.google.android.bluetooth" ||
        packageName == "com.android.car" ||
        uid < 10000

class PlaybackService : MediaLibraryService() {

    /** 阶段 9：车机浏览（MediaLibrarySession）。会话同时是唯一的 MediaSession（id=mmusic）。 */
    private var session: MediaLibraryService.MediaLibrarySession? = null
    private val libraryCallback by lazy { LibraryCallback(applicationContext) }

    // R-250：通知/锁屏大图标缓存
    private var artKey: String? = null
    private var artBitmap: android.graphics.Bitmap? = null
    private var artLoading = false
    private val artExecutor = java.util.concurrent.Executors.newSingleThreadExecutor()

    override fun onCreate() {
        super.onCreate()
        instance = this
        // 车机可能不经过 MainActivity 直接拉起服务：配置/API 地址要自己初始化
        runCatching {
            cn.mmusic.app.data.config.AppConfig.init(applicationContext)
            cn.mmusic.app.data.api.ApiConfig.init(applicationContext)
        }
        Playback.init(applicationContext)
        createChannel()
        ensureSession()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        mainHandler.removeCallbacks(stopRunnable)
        ensureSession()
        // R-572：服务若在播放中启动/重建，立即进入前台，避免系统把普通服务按 idle 回收。
        if (ownedPlayer()?.isPlaying == true) postNotification(true)
        return super.onStartCommand(intent, flags, startId)
    }

    private fun ownedPlayer(): androidx.media3.common.Player? =
        if (cn.mmusic.app.playback.PlaybackOwnership.isVideo) {
            cn.mmusic.app.playback.PlaybackOwnership.videoPlayer
        } else {
            Playback.sessionPlayer ?: Playback.exoPlayer
        }

    private fun ensureSession() {
        if (session != null) return
        val player = ownedPlayer()
        if (player == null) {
            stopSelf()
            return
        }
        // 必须由 Service 建 session，系统才会把它和媒体通知绑在一起。
        // R-423 补充：session id 用静态表注册，不 release 就永远占着 "mmusic"；系统回收服务后重建会抛
        // "Session ID must be unique" 把 App 带崩。这里防御性兜底（正常路径在 stopNow/onDestroy 已 release）。
        session = runCatching {
            MediaLibraryService.MediaLibrarySession.Builder(this, player, libraryCallback)
                // 单会话的稳定 id（阶段 6b）：锁屏/车机/脚本都按它识别“唯一的播放会话”
                .setId("mmusic")
                .build().also {
                    Playback.attachSession(it)
                    if (cn.mmusic.app.playback.PlaybackOwnership.isVideo) postNotification(true)
                }
        }.onFailure {
            android.util.Log.w("mMusic", "ensureSession 失败（旧会话未释放？）: ${it.message}")
        }.getOrNull()
    }

    // 影视播放器的状态监听：Media3 在 setPlayer 之后不一定会回调 onUpdateNotification，
    // 这里自己盯住新 player 的“开始播/切集”，保证通知/锁屏跟着变成片名+集数（阶段 6b）
    private var attachedVideoPlayer: androidx.media3.common.Player? = null
    private val videoListener = object : androidx.media3.common.Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (cn.mmusic.app.playback.PlaybackOwnership.isVideo) postNotification(isPlaying)
        }

        override fun onMediaItemTransition(
            mediaItem: androidx.media3.common.MediaItem?,
            reason: Int,
        ) {
            if (cn.mmusic.app.playback.PlaybackOwnership.isVideo) postNotification(true)
        }
    }

    /** 阶段 6b：影视接管会话（音频暂停，但**不销毁**会话/服务） */
    fun claimVideo(player: androidx.media3.common.Player) {
        mainHandler.removeCallbacks(stopRunnable)
        cn.mmusic.app.playback.PlaybackOwnership.kind = cn.mmusic.app.playback.PlaybackOwnerKind.VIDEO
        cn.mmusic.app.playback.PlaybackOwnership.videoPlayer = player
        if (attachedVideoPlayer !== player) {
            runCatching { attachedVideoPlayer?.removeListener(videoListener) }
            runCatching { player.addListener(videoListener) }
            attachedVideoPlayer = player
        }
        // 服务可能刚被 releaseVideo 停掉、会话已释放：这里补建会话（owner 已是 VIDEO，会用这个播放器）
        if (session == null) ensureSession()
        session?.let { s ->
            runCatching { s.setPlayer(player) }
        }
        postNotification(true)
    }

    /** 阶段 6b：影视让出会话 → 回到音频；没有音频内容就停服务（释放会话/通知） */
    fun releaseVideo(player: androidx.media3.common.Player) {
        // 只释放「自己」的影视会话：开第二个播放器时新旧页面的 DisposableEffect 顺序不固定，
        // 旧页面不能把新页面刚接管的会话让掉
        if (!cn.mmusic.app.playback.PlaybackOwnership.isVideo) return
        if (cn.mmusic.app.playback.PlaybackOwnership.videoPlayer !== player) return
        cn.mmusic.app.playback.PlaybackOwnership.kind = cn.mmusic.app.playback.PlaybackOwnerKind.AUDIO
        cn.mmusic.app.playback.PlaybackOwnership.videoPlayer = null
        runCatching { attachedVideoPlayer?.removeListener(videoListener) }
        attachedVideoPlayer = null
        val audio = Playback.sessionPlayer ?: Playback.exoPlayer
        if (audio != null && Playback.state.value.track != null) {
            session?.let { runCatching { it.setPlayer(audio) } }
            postNotification(false)
        } else {
            stopNow()
        }
    }

    private fun stopNow() {
        session?.let {
            Playback.detachSession(it)
            runCatching { it.release() }
        }
        session = null
        runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
        runCatching { getSystemService(NotificationManager::class.java)?.cancel(NOTIF_ID) }
        // 不立刻 stopSelf：紧接着可能有新页面 claimVideo（换片/开第二个播放器），
        // 立刻停服务会把刚建好的新会话一起销毁（导致媒体会话丢失）。延迟一点，会话还在就继续用。
        mainHandler.removeCallbacks(stopRunnable)
        mainHandler.postDelayed(stopRunnable, 500)
    }

    private val mainHandler = android.os.Handler(android.os.Looper.getMainLooper())
    private val stopRunnable = Runnable {
        if (session == null) stopSelf()
    }

    /** 兼容旧调用：影视接管时释放音乐 Session（阶段 6b 起影视改走 claimVideo，不再用这个） */
    fun stopForVideo() {
        session?.let {
            Playback.detachSession(it)
            runCatching { it.release() }
        }
        session = null
        stopForeground(STOP_FOREGROUND_REMOVE)
        getSystemService(NotificationManager::class.java)?.cancel(NOTIF_ID)
        stopSelf()
    }

    override fun onGetSession(
        controllerInfo: MediaSession.ControllerInfo,
    ): MediaLibraryService.MediaLibrarySession? {
        // R-617 SEC-102：exported MediaLibrarySession 不再把 session 交给任意已安装 App。
        // 自己（Playback 的 MediaController）、系统/车机/蓝牙/通知控制器放行。
        if (!isAllowedMediaController(
                controllerInfo.packageName,
                controllerInfo.uid,
                controllerInfo.isTrusted,
                packageName,
            )
        ) return null
        return session
    }

    override fun onUpdateNotification(session: MediaSession, startInForegroundRequired: Boolean) {
        postNotification(startInForegroundRequired)
    }

    private fun createChannel() {
        val nm = getSystemService(NotificationManager::class.java) ?: return
        val channel = NotificationChannel(CHANNEL_ID, "播放控制", NotificationManager.IMPORTANCE_LOW).apply {
            lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
            setShowBadge(false)
        }
        nm.deleteNotificationChannel("playback_lyrics")
        nm.createNotificationChannel(channel)
    }

    private fun postNotification(startInForegroundRequired: Boolean) {
        val s = session ?: return
        val player = s.player
        val video = cn.mmusic.app.playback.PlaybackOwnership.isVideo
        val track = Playback.state.value.track
        if (!video && (track == null || player.mediaItemCount == 0)) return
        if (video && player.currentMediaItem == null) return

        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentIntent(s.sessionActivity)
            .setOnlyAlertOnce(true)
            .setOngoing(player.isPlaying)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_TRANSPORT)
            .setStyle(
                androidx.media.app.NotificationCompat.MediaStyle()
                    .setMediaSession(s.sessionCompatToken)
                    .setShowActionsInCompactView(0, 1, 2),
            )
        if (video) {
            val mi = player.currentMediaItem
            builder
                .setContentTitle(mi?.mediaMetadata?.title?.toString().orEmpty().ifBlank { "正在播放" })
                .setContentText(mi?.mediaMetadata?.artist?.toString().orEmpty())
        } else {
            val lyric = Playback.currentLyricLine?.takeIf { it.isNotBlank() }
            builder
                .setContentTitle(track!!.name)
                .setContentText(lyric ?: track.artistsText)
                // 有歌词时把第二行完全让给歌词；部分系统/锁屏会优先显示 subText
                .setSubText(if (lyric != null) null else track.artistsText)
        }
        builder
            .addAction(
                NotificationCompat.Action(
                    android.R.drawable.ic_media_previous,
                    "上一首",
                    mediaAction(KeyEvent.KEYCODE_MEDIA_PREVIOUS, 1),
                ),
            )
            .addAction(
                NotificationCompat.Action(
                    if (player.isPlaying) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play,
                    if (player.isPlaying) "暂停" else "播放",
                    mediaAction(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, 2),
                ),
            )
            .addAction(
                NotificationCompat.Action(
                    android.R.drawable.ic_media_next,
                    "下一首",
                    mediaAction(KeyEvent.KEYCODE_MEDIA_NEXT, 3),
                ),
            )

        // R-250/R-510：锁屏/通知大图。本地视频的封面在 MediaItem.artworkData；
        // 音频通常走 track 封面 URL/本地缓存文件；影视如有 artworkUri 也一并展示。
        val embedded = player.currentMediaItem?.mediaMetadata?.artworkData
        if (embedded != null) {
            // R-510/R-513：影视与本地视频都优先使用内嵌 artData；系统锁屏/通知无需再联网取图。
            artworkForBytes(embedded)?.let { builder.setLargeIcon(it) }
        } else {
            val artUrl = player.currentMediaItem?.mediaMetadata?.artworkUri?.toString()
                ?: if (video) null else track?.al?.picUrl
            artworkFor(artUrl)?.let { builder.setLargeIcon(it) }
        }

        val notification = builder.build()
        runCatching {
            if (startInForegroundRequired || player.isPlaying) {
                startForeground(NOTIF_ID, notification)
            } else {
                val canNotify = android.os.Build.VERSION.SDK_INT < 33 ||
                    androidx.core.content.ContextCompat.checkSelfPermission(
                        this,
                        android.Manifest.permission.POST_NOTIFICATIONS,
                    ) == android.content.pm.PackageManager.PERMISSION_GRANTED
                if (canNotify) {
                    androidx.core.app.NotificationManagerCompat.from(this).notify(NOTIF_ID, notification)
                }
            }
        }
    }

    /** 解码 MediaItem.artworkData（本地封面字节），避免 ART_URI 指向 App 私有 cache 时系统读不到。 */
    private fun artworkForBytes(bytes: ByteArray?): android.graphics.Bitmap? {
        if (bytes == null || bytes.isEmpty()) return null
        val opts = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
        android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
        var sample = 1
        val edge = maxOf(opts.outWidth, opts.outHeight)
        while (edge > 0 && edge / sample > 512) sample *= 2
        return android.graphics.BitmapFactory.decodeByteArray(
            bytes,
            0,
            bytes.size,
            android.graphics.BitmapFactory.Options().apply { inSampleSize = sample },
        )
    }

    /** 取封面并缓存；加载完成后再刷一次通知 */
    private fun artworkFor(url: String?): android.graphics.Bitmap? {
        if (url.isNullOrBlank()) return artBitmap.takeIf { artKey == null }
        if (url == artKey) return artBitmap
        if (!artLoading) {
            artLoading = true
            artExecutor.execute {
                val bmp = runCatching {
                    val bytes = if (url.startsWith("http", ignoreCase = true)) {
                        val fixed = url.replaceFirst("http://", "https://")
                        val req = okhttp3.Request.Builder()
                            .url(fixed)
                            .header("User-Agent", "Mozilla/5.0 (Linux; Android 13) mMusic")
                            .apply {
                                if (url.contains("douban", ignoreCase = true)) {
                                    header("Referer", "https://movie.douban.com/")
                                }
                            }
                            .build()
                        cn.mmusic.app.data.api.Http.client.newCall(req).execute().use { r ->
                            if (!r.isSuccessful) return@runCatching null
                            r.body?.bytes() ?: return@runCatching null
                        }
                    } else {
                        val path = android.net.Uri.parse(url).path ?: return@runCatching null
                        java.io.File(path).readBytes()
                    }
                    val opts = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
                    var sample = 1
                    val edge = maxOf(opts.outWidth, opts.outHeight)
                    while (edge > 0 && edge / sample > 512) sample *= 2
                    android.graphics.BitmapFactory.decodeByteArray(
                        bytes,
                        0,
                        bytes.size,
                        android.graphics.BitmapFactory.Options().apply { inSampleSize = sample },
                    )
                }.getOrNull()
                artKey = url
                artBitmap = bmp
                artLoading = false
                android.os.Handler(mainLooper).post { runCatching { postNotification(false) } }
            }
        }
        return null
    }

    private fun mediaAction(keyCode: Int, requestCode: Int): PendingIntent {
        val intent = Intent(Intent.ACTION_MEDIA_BUTTON).apply {
            setClass(this@PlaybackService, androidx.media3.session.MediaButtonReceiver::class.java)
            putExtra(Intent.EXTRA_KEY_EVENT, KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
        }
        return PendingIntent.getBroadcast(
            this,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = Playback.session?.player
        if (player == null || !player.playWhenReady || player.mediaItemCount == 0) {
            // 必须走 stopNow：它先 release session；裸 stopSelf 会留下 "mmusic" id，重建服务时崩溃
            stopNow()
        }
    }

    override fun onDestroy() {
        mainHandler.removeCallbacks(stopRunnable)
        if (instance === this) instance = null
        // 系统回收服务（后台/暂停后被回收）时也要释放 session：MediaSession 的 id 在静态表里，
        // 不 release 就永远占着 "mmusic"，之后新建会话会抛 "Session ID must be unique"（R-423 实测到）
        session?.let {
            Playback.detachSession(it)
            runCatching { it.release() }
        }
        session = null
        super.onDestroy()
    }

    companion object {
        // 升级后必须换新 channel：系统不会修改已存在 channel 的锁屏可见性
        const val CHANNEL_ID = "playback_lyrics_v2"
        const val NOTIF_ID = 2001
        @Volatile private var instance: PlaybackService? = null

        /** 歌词行变化时让通知/锁屏刷新（影视 owner 时不刷音乐歌词） */
        fun refresh() {
            if (!cn.mmusic.app.playback.PlaybackOwnership.isVideo) instance?.postNotification(false)
        }

        fun stopForVideo() {
            instance?.stopForVideo()
        }

        /** 阶段 6b：影视接管单会话（服务没起就起，起了就切 player） */
        fun claimVideo(context: android.content.Context, player: androidx.media3.common.Player) {
            cn.mmusic.app.playback.PlaybackOwnership.kind = cn.mmusic.app.playback.PlaybackOwnerKind.VIDEO
            cn.mmusic.app.playback.PlaybackOwnership.videoPlayer = player
            val inst = instance
            if (inst != null) {
                inst.claimVideo(player)
            } else {
                runCatching { context.startService(Intent(context, PlaybackService::class.java)) }
            }
        }

        /**
         * 换片（已有一个播放器时开新的）：只让出「归属」，不释放会话/服务。
         * 新页面 claimVideo 会把同一个 session 的 player 换成新的；避免旧页面 onDispose 把会话停掉
         * 导致新播放器没有媒体会话（0.9.368 实测到的「第二个播放页媒体会话为空」）。
         */
        fun handOffVideo(player: androidx.media3.common.Player) {
            if (cn.mmusic.app.playback.PlaybackOwnership.videoPlayer === player) {
                cn.mmusic.app.playback.PlaybackOwnership.kind = cn.mmusic.app.playback.PlaybackOwnerKind.AUDIO
                cn.mmusic.app.playback.PlaybackOwnership.videoPlayer = null
            }
        }

        /** 阶段 6b：影视让出单会话（回到音频；没有音频内容就停服务）。只认自己的播放器 */
        fun releaseVideo(context: android.content.Context, player: androidx.media3.common.Player) {
            val inst = instance
            if (inst != null) {
                inst.releaseVideo(player)
            } else if (cn.mmusic.app.playback.PlaybackOwnership.videoPlayer === player) {
                cn.mmusic.app.playback.PlaybackOwnership.kind = cn.mmusic.app.playback.PlaybackOwnerKind.AUDIO
                cn.mmusic.app.playback.PlaybackOwnership.videoPlayer = null
            }
        }
    }
}
