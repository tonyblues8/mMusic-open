@file:androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])

package cn.mmusic.app.player

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.media3.common.AudioAttributes
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaController
import androidx.media3.session.MediaSession
import androidx.media3.session.setLegacyMetadataCover
import androidx.media3.session.SessionToken
import android.content.ComponentName
import androidx.core.content.ContextCompat
import android.content.Intent
import cn.mmusic.app.data.PlayHistory
import cn.mmusic.app.data.PlaybackSnapshot
import cn.mmusic.app.data.QualityLevels
import cn.mmusic.app.data.telemetry.CrashReporting
import cn.mmusic.app.data.Settings
import cn.mmusic.app.data.api.CookieStore
import cn.mmusic.app.data.api.NeteaseClient
import cn.mmusic.app.data.maccms.MaccmsAuth
import cn.mmusic.app.data.radio.RadioGateway
import cn.mmusic.app.data.radio.RadioTokenApi
import cn.mmusic.app.data.radio.RadioHistoryStore
import cn.mmusic.app.data.resume.ResumeRepository
import cn.mmusic.app.data.radio.RadioStation
import cn.mmusic.app.data.radio.toTrack
import cn.mmusic.app.data.api.SearchRepository
import cn.mmusic.app.data.chapters.ChapterRepository
import cn.mmusic.app.data.chapters.MediaChapter
import cn.mmusic.app.data.api.MvRepository
import cn.mmusic.app.data.ximalaya.listen.ListenApi
import cn.mmusic.app.data.ximalaya.listen.ListenFavoritesStore
import cn.mmusic.app.data.ximalaya.listen.ListenHistoryStore
import cn.mmusic.app.data.zjia.ZJiaHistoryEntry
import cn.mmusic.app.data.model.ArtistRef
import cn.mmusic.app.data.model.MvItem
import cn.mmusic.app.data.model.PlayableItem
import cn.mmusic.app.data.model.Track
import cn.mmusic.app.data.model.toHttps
import cn.mmusic.app.data.model.isDirect
import cn.mmusic.app.data.model.isNetease
import cn.mmusic.app.data.model.isRadio
import cn.mmusic.app.data.model.isXimalaya
import cn.mmusic.app.data.model.toLrcText
import cn.mmusic.app.data.model.toYrcText
import cn.mmusic.app.data.model.asPlayableAudioItems
import cn.mmusic.app.data.model.asPlayableVideoItems
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

data class PlayerUiState(
    val track: Track? = null,
    val isPlaying: Boolean = false,
    val loading: Boolean = false,
    val error: String? = null,
    val queueSize: Int = 0,
    /** 当前这首是不是视频文件（有画面） */
    val isVideo: Boolean = false,
    val index: Int = 0,
    val durationMs: Long = 0L,
    val bufferedMs: Long = 0L,
    /** true = 单曲循环，false = 顺序播放 */
    val repeatOne: Boolean = false,
    /** 实际取到的音质；与设置不一致说明被降级了 */
    val actualLevel: String? = null,
    /** 当前在线歌曲实际使用的播放地址（已去参/升级 https）；本地/视频为 null（R-259） */
    val playingUrl: String? = null,
    /** 降级提示 */
    val qualityHint: String? = null,
    /** 本地文件内嵌歌词（LRC 文本），在线歌曲为 null（R-233） */
    val localLyrics: String? = null,
    /** 本地文件内嵌逐字歌词（YRC 原文），没有则为 null（R-245） */
    val localYrc: String? = null,
    /** 当前媒体内嵌章节（R-558）；没有/还在检测时为空 */
    val chapters: List<MediaChapter> = emptyList(),
)


/**
 * 全局唯一的播放器。用单例是因为 ExoPlayer 必须活过页面销毁，否则一退出播放页就停。
 */
object Playback {
    const val MODULE_MUSIC = "music"
    const val MODULE_LISTEN = "listen"
    const val MODULE_RADIO = "radio"
    const val MODULE_ZJIA = "zjia"

    /** R-481：每个音频模块各保留一份最近播放队列；底部 tab 切换时按模块保存/恢复。 */
    private sealed interface AudioSession {
        val index: Int
        val positionMs: Long
        val resumeKey: String?
        val explicitContinuous: Boolean
        val repeatOne: Boolean

        data class Online(
            val tracks: List<Track>,
            override val index: Int,
            override val positionMs: Long,
            override val resumeKey: String?,
            override val explicitContinuous: Boolean,
            override val repeatOne: Boolean,
            val listen: Boolean,
            val listenLoadMore: (suspend () -> List<Track>)?,
        ) : AudioSession

        data class Local(
            val items: List<LocalItem>,
            override val index: Int,
            override val positionMs: Long,
            override val resumeKey: String?,
            override val explicitContinuous: Boolean,
            override val repeatOne: Boolean,
        ) : AudioSession
    }

    private val moduleSessions = mutableMapOf<String, AudioSession>()

    /** 人声消除处理器（R-164），跨播放器复用 */
    val vocalCancelProcessor = VocalCancelProcessor()

    /** 开关人声消除，返回新状态 */
    fun setVocalCancel(enabled: Boolean): Boolean {
        vocalCancelProcessor.enabled = enabled
        Settings.vocalCancel = enabled
        return enabled
    }
    private var player: ExoPlayer? = null
    /** 给共享画面层用：音乐侧的引擎（MV / 本地视频）(阶段 4 / D-46) */
    private val _playerFlow = MutableStateFlow<ExoPlayer?>(null)
    val playerFlow: StateFlow<ExoPlayer?> = _playerFlow
    /** MediaSession 专用包装：为 MV/本地队列补出标准下一首/上一首命令（外层播放器只有一个 item）。 */
    private var sessionPlayerImpl: Player? = null
    val sessionPlayer: Player? get() = sessionPlayerImpl ?: player
    private var client: NeteaseClient? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val json = Json { ignoreUnknownKeys = true; isLenient = true; coerceInputValues = true }

    private var queue: List<Track> = emptyList()

    private val _queue = MutableStateFlow<List<Track>>(emptyList())
    // 统一播放列表：音频和 MV/视频共用同一个 playlist/索引
    private val _playlist = MutableStateFlow<List<PlayableItem>>(emptyList())
    val playlist: StateFlow<List<PlayableItem>> = _playlist
    private val _playlistIndex = MutableStateFlow(0)
    val playlistIndex: StateFlow<Int> = _playlistIndex

    private var videoQueue: List<MvItem> = emptyList()
    private val _videoIndex = MutableStateFlow(0)
    val videoIndex: StateFlow<Int> = _videoIndex
    private val _videoReady = MutableStateFlow(false)
    val videoReady: StateFlow<Boolean> = _videoReady
    private var videoJob: Job? = null
    private var videoAutoPlay = true
    // 进入视频前保存音频队列现场，离开 MV 页时恢复，避免播放页残留 MV 名称/歌词
    private var audioJob: Job? = null
    private var audioResumeValid = false
    private var audioResumeIndex = 0
    private var audioResumePosition = 0L
    private var audioResumePlaying = false
    private var mvRepo: MvRepository? = null
    val queueTracks: StateFlow<List<Track>> = _queue

    /** 已解析过的播放地址，切歌时不用再走网络（锁屏/弱网时尤其重要） */
    // 解析器单独成类（R-178），Playback 只做播放器/队列编排
    private val resolver = TrackResolver(json) { client }
    /** 听书来源（R-463）；与网易共用同一个 ExoPlayer/MediaSession，只按 source 分流解析。 */
    private val listenApi = ListenApi()
    private var listenMode = false
    private var listenLoadMore: (suspend () -> List<Track>)? = null
    private var listenLoadJob: Job? = null
    private var listenLoadRunning = false
    private var pendingListenNext = false
    private var lastResolveError: String? = null
    private var retryCount = 0
    private var enqueuedStart = -1
    private var enqueuedEnd = -1
    /** 播放器窗口版本：每次 playAt/playQueue 重建窗口 +1，用来丢弃过期的异步补队列（R-261） */
    private var windowEpoch = 0
    /** 异步补队列任务；同一时间只允许一个，避免同一批被追加多次 */
    private var prefetchJob: kotlinx.coroutines.Job? = null
    /** 视频队列版本：连滑/换列表时丢弃过期的视频解析结果（R-262） */
    private var videoEpoch = 0
    /** 从本地歌曲点「播放 MV」时，回来要恢复本地队列，而不是在线队列（R-262） */
    private var audioResumeWasLocal = false
    private var audioResumeLocalIndex = 0
    private var audioResumeLocalPosition = 0L
    private var localMode = false

    /** 一次性塞进播放器队列的歌曲数（够撑过锁屏/弱网的空档） */
    private val WINDOW_SIZE = 3
    private var wakeLock: android.os.PowerManager.WakeLock? = null

    private val _history = MutableStateFlow<List<Track>>(emptyList())
    val historyTracks: StateFlow<List<Track>> = _history
    private var ticker: Job? = null
    private var snapshotTicks = 0
    private var lastSnapshotQueueSize = -1
    private var snapshotEnabled = true
    private var pendingAutoPlay = true

    private val _state = MutableStateFlow(PlayerUiState())
    val state: StateFlow<PlayerUiState> = _state

    private val _positionMs = MutableStateFlow(0L)
    val positionMs: StateFlow<Long> = _positionMs

    /** 当前歌词行，供通知栏/锁屏使用 */
    @Volatile
    var currentLyricLine: String? = null
        private set
    private var lyricTrackId: Long = -1
    private var lyricSourceXimalaya = false
    private var lyricSourceRadio = false
    private var lyricLines: List<cn.mmusic.app.data.model.LyricLine> = emptyList()
    private var lyricJob: Job? = null
    // 锁屏封面：缓存 bitmap，避免每次换歌词只留 artUri 导致系统把封面清空
    private val artCache = object : LinkedHashMap<String, Bitmap>(4, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Bitmap>?) = size > 6
    }
    private val artLoading = mutableSetOf<String>()
    private val artFailed = mutableSetOf<String>()
    private var lastArtBitmap: Bitmap? = null

    /** 由 PlaybackService 创建并挂到这里；系统据此显示通知/锁屏控制 */
    val exoPlayer: ExoPlayer? get() = player

    /** MV 直链模式（R-136）：复用同一个 ExoPlayer 与 MediaSession，锁屏和媒体通知才会出现 */
    private var videoMode = false
    val isVideoMode: Boolean get() = videoMode

    /** Z家 播放历史去重写入：同一 url/kind 且位置没变（<0.5s）不重复写盘。 */
    private var lastZJiaHistoryKey: String? = null
    private var lastZJiaHistoryMs: Long = -1L

    /** R-558：当前直链文件的章节检测任务；按 URL 去重，不阻塞播放。 */
    private var chapterJob: Job? = null
    private var chapterKey: String? = null

    /** R-557：当前 Z家直链音频/视频的历史进度；不动网易/听书历史。 */
    private fun saveZJiaHistoryNow(force: Boolean = false) {
        val ctx = appContext ?: return
        val entry = if (videoMode) {
            val item = videoQueue.getOrNull(_videoIndex.value) ?: return
            if (!item.isDirect) return
            ZJiaHistoryEntry.fromVideo(item, _positionMs.value, _state.value.durationMs)
        } else {
            val track = _state.value.track ?: return
            if (!track.isDirect) return
            ZJiaHistoryEntry.fromAudio(track, _positionMs.value, _state.value.durationMs)
        } ?: return
        val key = "${entry.kind.name}:${entry.url}"
        if (!force && key == lastZJiaHistoryKey &&
            kotlin.math.abs(entry.positionMs - lastZJiaHistoryMs) < 500L
        ) return
        ResumeRepository.saveZJiaHistory(ctx, entry)
        lastZJiaHistoryKey = key
        lastZJiaHistoryMs = entry.positionMs
    }

    /** R-558：直链音频/视频自动发现章节；仅文件源，不干扰网易/听书/电台流。 */
    private fun syncChapters() {
        val url = (if (videoMode) {
            videoQueue.getOrNull(_videoIndex.value)?.takeIf { it.isDirect }?.directUrl
        } else {
            _state.value.track?.takeIf { it.isDirect }?.directUrl
        })?.takeIf { it.isNotBlank() }
        if (url.isNullOrBlank()) {
            if (chapterKey != null) {
                chapterKey = null
                chapterJob?.cancel()
                chapterJob = null
                if (_state.value.chapters.isNotEmpty()) {
                    _state.value = _state.value.copy(chapters = emptyList())
                }
            }
            return
        }
        if (url == chapterKey) return
        chapterKey = url
        chapterJob?.cancel()
        if (_state.value.chapters.isNotEmpty()) {
            _state.value = _state.value.copy(chapters = emptyList())
        }
        chapterJob = scope.launch {
            val found = runCatching { ChapterRepository.load(url) }.getOrDefault(emptyList())
            if (chapterKey == url) {
                _state.value = _state.value.copy(chapters = found)
            }
        }
    }

    /**
     * 播放 MV：播放地址由 MvScreen 解析好再传进来。
     * 不参与歌曲队列/取流逻辑；播完由 MV 页自己推进到下一支（见 MvScreen 的 STATE_ENDED 处理）。
     */
    /** 统一队列入口：MV/视频整批交给 Playback，MvScreen 只负责渲染当前页。 */
    fun playVideoQueue(
        videos: List<MvItem>,
        startIndex: Int = 0,
        autoPlay: Boolean = true,
        startPositionMs: Long = 0L,
    ) {
        if (videos.isEmpty()) return
        saveZJiaHistoryNow(force = true)
        forceContinuous = false
        refreshContinuousMode()
        if (listenMode) saveListenHistoryPosition()
        if (!videoMode) {
            audioResumePlaying = player?.isPlaying == true
            audioResumeWasLocal = localMode
            audioResumeLocalIndex = _state.value.index
            audioResumeLocalPosition = player?.currentPosition ?: _positionMs.value
            if (!localMode && queue.isNotEmpty()) {
                audioResumeValid = true
                audioResumeIndex = _state.value.index.coerceIn(0, queue.lastIndex)
                audioResumePosition = player?.currentPosition ?: _positionMs.value
            }
        }
        audioJob?.cancel()
        audioJob = null
        listenLoadJob?.cancel()
        listenLoadJob = null
        listenLoadRunning = false
        // R-262：进视频模式时作废音频窗口的异步补队列，避免它往播放器里塞音频条目
        windowEpoch++
        prefetchJob?.cancel()
        prefetchJob = null
        enqueuedStart = -1
        enqueuedEnd = -1
        videoEpoch++
        val idx = startIndex.coerceIn(0, videos.lastIndex)
        videoQueue = videos
        videoAutoPlay = autoPlay
        PlaybackSnapshot.clear(appContext)
        videoMode = true
        _playlist.value = videos.asPlayableVideoItems()
        _playlistIndex.value = idx
        playVideoAtInternal(idx, autoPlay, startPositionMs.coerceAtLeast(0L))
    }

    /** 分页追加 MV 时只更新列表，不打断当前视频。 */
    fun updateVideoQueue(videos: List<MvItem>) {
        if (videos.isEmpty()) return
        videoQueue = videos
        _playlist.value = videos.asPlayableVideoItems()
        val idx = _videoIndex.value.coerceIn(0, videos.lastIndex)
        _videoIndex.value = idx
        _playlistIndex.value = idx
        if (videoMode) _state.value = _state.value.copy(queueSize = videos.size, index = idx)
    }

    fun playVideoAt(index: Int, autoPlay: Boolean = videoAutoPlay, startPositionMs: Long = 0L) {
        saveZJiaHistoryNow(force = true)
        playVideoAtInternal(index, autoPlay, startPositionMs)
    }

    private fun playVideoAtInternal(index: Int, autoPlay: Boolean, startPositionMs: Long) {
        val item = videoQueue.getOrNull(index) ?: return
        forceContinuous = false
        refreshContinuousMode()
        val epoch = ++videoEpoch
        videoMode = true
        videoAutoPlay = autoPlay
        ensureServiceRunning()
        acquireWakeLock()
        _videoIndex.value = index
        _playlistIndex.value = index
        _videoReady.value = false
        _state.value = _state.value.copy(
            track = Track(
                id = if (item.isVideo) (item.vid ?: item.name).hashCode().toLong() else item.id,
                name = item.name,
                ar = listOf(ArtistRef(name = item.artistName)),
                al = cn.mmusic.app.data.model.AlbumRef(picUrl = item.cover),
            ),
            isVideo = true,
            index = index,
            queueSize = videoQueue.size,
            loading = true,
            error = null,
            durationMs = 0L,
            playingUrl = null,
        )
        PlaybackService.refresh()
        audioJob?.cancel()
        audioJob = null
        videoJob?.cancel()
        videoJob = scope.launch {
            var url: String? = null
            for (attempt in 0..1) {
                if (item.isDirect) {
                    url = item.directUrl
                } else {
                    url = runCatching {
                        if (item.isVideo) {
                            mvRepo?.videoUrl(item.vid.orEmpty())
                                ?: item.vid?.toLongOrNull()?.let { mvRepo?.url(it) }
                        } else {
                            mvRepo?.url(item.id)
                        }
                    }.getOrNull()
                }
                if (!url.isNullOrBlank()) break
                if (attempt == 0) delay(600)
            }
            // R-262：连滑/换列表后，旧的解析结果不能再用
            if (!videoMode || videoEpoch != epoch || _videoIndex.value != index ||
                videoQueue.getOrNull(index)?.id != item.id
            ) {
                android.util.Log.d("mMusic", "video resolve 丢弃: idx=$index epoch=$epoch/$videoEpoch")
                return@launch
            }
            if (url.isNullOrBlank()) {
                _state.value = _state.value.copy(
                    loading = false,
                    error = if (item.isDirect) "文件暂时无法播放" else "拿不到视频地址",
                )
                return@launch
            }
            // R-640：网易 MV/视频 CDN 返回 http://，而 App 全局禁明文；
            // 保留签名 query，只升级 scheme（直接源不动，避免破坏只支持 http 的源）。
            if (!item.isDirect) url = url?.toHttps()
            val p = player ?: return@launch
            val metadata = MediaMetadata.Builder()
                .setTitle(item.name)
                .setArtist(item.artistName.orEmpty())
                .setArtworkUri(item.cover?.let { android.net.Uri.parse(it) })
                .build()
            p.setMediaItem(MediaItem.Builder().setUri(url).setMediaMetadata(metadata).build())
            p.prepare()
            if (startPositionMs > 0L) p.seekTo(startPositionMs)
            // 先 prepare 再让 MvScreen 挂 PlayerView，避免空 surface 闪一下
            _videoReady.value = true
            // R-260：MV/视频也把实际地址暴露给界面，供「复制播放地址」使用
            _state.value = _state.value.copy(loading = false, playingUrl = url)
            if (autoPlay) p.play()
        }
    }

    fun playMvDirect(url: String, id: Long, name: String, artist: String?, coverUrl: String?) {
        val p = player ?: return
        val playableUrl = url.toHttps()
        if (listenMode) saveListenHistoryPosition()
        PlaybackSnapshot.clear(appContext)
        windowEpoch++
        prefetchJob?.cancel()
        prefetchJob = null
        enqueuedStart = -1
        enqueuedEnd = -1
        videoEpoch++
        videoMode = true
        ensureServiceRunning()
        acquireWakeLock()
        _state.value = _state.value.copy(
            track = Track(id = id, name = name, ar = listOf(ArtistRef(name = artist))),
            isVideo = true,
            loading = false,
            error = null,
            index = 0,
            queueSize = 0,
            durationMs = 0L,
            playingUrl = playableUrl,
        )
        val metadata = androidx.media3.common.MediaMetadata.Builder()
            .setTitle(name)
            .setArtist(artist.orEmpty())
            .apply {
                coverUrl?.takeIf { it.isNotBlank() }?.let { setArtworkUri(android.net.Uri.parse(it)) }
            }
            .build()
        p.setMediaItem(MediaItem.Builder().setUri(playableUrl).setMediaMetadata(metadata).build())
        p.prepare()
        p.play()
    }

    /** 离开 MV 页时调用：退出视频模式并暂停 */
    fun stopMv() {
        if (!videoMode) return
        saveZJiaHistoryNow(force = true)
        videoMode = false
        videoEpoch++
        videoJob?.cancel()
        videoJob = null
        _videoReady.value = false
        player?.pause()
        releaseWakeLock()
        // 本地队列进 MV：回来要回本地队列（之前会错误地回到在线 queue 的索引）
        val wasLocal = audioResumeWasLocal
        audioResumeWasLocal = false
        if (wasLocal && localQueue.isNotEmpty()) {
            audioResumeValid = false
            playLocalQueue(
                localQueue,
                audioResumeLocalIndex.coerceIn(0, localQueue.lastIndex),
                autoPlay = audioResumePlaying,
                startPositionMs = audioResumeLocalPosition,
            )
            return
        }
        val resume = audioResumeValid
        if (resume && queue.isNotEmpty()) {
            audioResumeValid = false
            pendingAutoPlay = audioResumePlaying
            pendingSeekMs = audioResumePosition
            playAt(audioResumeIndex.coerceIn(0, queue.lastIndex))
        } else {
            _state.value = _state.value.copy(isVideo = false, isPlaying = false, playingUrl = null)
        }
    }

    fun attachSession(newSession: MediaSession) {
        session = newSession
    }

    fun detachSession(oldSession: MediaSession) {
        if (session === oldSession) session = null
    }

    /**
     * 进入影视播放：音乐暂停并停掉音乐 MediaSessionService。
     * 否则系统锁屏会继续把音乐 Session 当媒体按钮 Session，影视 Session 抢不过来。
     * 音乐队列/ExoPlayer 保留；回音乐模块真正播放时 ensureServiceRunning 会重建 Service/Session。
     */
    fun stopAudioSessionForVideo() {
        pauseForVideo()
        // 先让 Service 主动释放 Session/通知；仅 stopService 会被 MediaController 绑定留住
        PlaybackService.stopForVideo()
        session?.let { detachSession(it) }
        session = null
        val c = appContext ?: return
        runCatching { c.stopService(android.content.Intent(c, PlaybackService::class.java)) }
    }

    var session: MediaSession? = null
        private set
    private var appContext: Context? = null
    private var controllerFuture: com.google.common.util.concurrent.ListenableFuture<MediaController>? = null

    /**
     * 锁屏/车机读的是 MediaSession 的 metadata，不是通知 contentText。
     * 这里只更新底层 session metadata；同时带 bitmap 封面，避免只带 artUri 时系统短暂清空封面。
     */
    @android.annotation.SuppressLint("RestrictedApi")
    private fun updateMediaMetadataLyric(line: String?) {
        val s = session ?: return
        val track = _state.value.track ?: return
        if (videoMode) return
        // 阶段 6b：单会话归影视时不刷音乐歌词，否则会把片名/集数覆盖掉
        if (cn.mmusic.app.playback.PlaybackOwnership.isVideo) return
        val artUrl = track.al?.picUrl?.takeIf { it.isNotBlank() }
        var art = artUrl?.let { artCache[it] }
        if (art == null && artUrl != null) {
            if (!artFailed.contains(artUrl)) {
                loadArtwork(artUrl)
                return
            }
            art = lastArtBitmap
        }
        if (art != null) lastArtBitmap = art
        val builder = androidx.media3.session.legacy.MediaMetadataCompat.Builder()
            .putString(androidx.media3.session.legacy.MediaMetadataCompat.METADATA_KEY_TITLE, track.name)
            .putString(
                androidx.media3.session.legacy.MediaMetadataCompat.METADATA_KEY_ARTIST,
                (line ?: track.artistsText).orEmpty(),
            )
            .putString(
                androidx.media3.session.legacy.MediaMetadataCompat.METADATA_KEY_ALBUM,
                track.al?.name.orEmpty(),
            )
            .putLong(
                androidx.media3.session.legacy.MediaMetadataCompat.METADATA_KEY_DURATION,
                _state.value.durationMs,
            )
            .putString(
                androidx.media3.session.legacy.MediaMetadataCompat.METADATA_KEY_ART_URI,
                artUrl.orEmpty(),
            )
        if (art != null) {
            builder.putBitmap(androidx.media3.session.legacy.MediaMetadataCompat.METADATA_KEY_ART, art)
            builder.putBitmap(androidx.media3.session.legacy.MediaMetadataCompat.METADATA_KEY_ALBUM_ART, art)
        }
        runCatching { s.setLegacyMetadataCover(builder.build()) }
    }

    private fun loadArtwork(url: String) {
        if (url.isBlank() || artCache.containsKey(url) || !artLoading.add(url)) return
        scope.launch(Dispatchers.IO) {
            val bmp = runCatching { decodeArt(url) }.getOrNull()
            withContext(Dispatchers.Main) {
                artLoading.remove(url)
                if (bmp != null) {
                    artCache[url] = bmp
                    lastArtBitmap = bmp
                } else {
                    artFailed.add(url)
                }
                if (_state.value.track?.al?.picUrl == url) {
                    updateMediaMetadataLyric(currentLyricLine)
                }
            }
        }
    }

    private fun decodeArt(url: String): Bitmap? {
        val normalized = if (url.startsWith("http://")) "https://" + url.removePrefix("http://") else url
        val bytes = if (normalized.startsWith("file:", ignoreCase = true)) {
            // R-510：本地视频封面是 App 私有缓存 file://；此前误把它当 HttpURLConnection 强转，
            // 结果加载失败后沿用上一首歌的 lastArtBitmap，锁屏显示成“上一首的封面”。
            val path = android.net.Uri.parse(normalized).path ?: return null
            java.io.File(path).readBytes()
        } else {
            val conn = java.net.URL(normalized).openConnection() as java.net.HttpURLConnection
            conn.connectTimeout = 5000
            conn.readTimeout = 8000
            conn.inputStream.use { it.readBytes() }
        }
        if (bytes.isEmpty()) return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (bounds.outWidth / sample > 512 || bounds.outHeight / sample > 512) sample *= 2
        return BitmapFactory.decodeByteArray(
            bytes, 0, bytes.size,
            BitmapFactory.Options().apply { inSampleSize = sample },
        )
    }

    /** R-251：把歌词放进 MediaItem 元数据 extras，供车机/自定义控制端读取（系统 UI 不保证展示） */
    private fun buildLyricsBundle(): android.os.Bundle? {
        val remote = if (lyricLines.isNotEmpty()) {
            cn.mmusic.app.data.model.Lyrics(lyricLines, lyricLines.any { it.chars.isNotEmpty() })
        } else {
            null
        }
        val lrc = remote?.toLrcText()?.takeIf { it.isNotBlank() }
            ?: _state.value.localLyrics?.takeIf { it.isNotBlank() }
        val yrc = remote?.toYrcText()?.takeIf { it.isNotBlank() }
            ?: _state.value.localYrc?.takeIf { it.isNotBlank() }
        if (lrc == null && yrc == null) return null
        return android.os.Bundle().apply {
            lrc?.let { putString("cn.mmusic.lyrics.lrc", it) }
            yrc?.let { putString("cn.mmusic.lyrics.yrc", it) }
        }
    }

    private fun updateMediaMetadataLyrics() {
        runCatching {
            val p = player ?: return@runCatching
            val pos = p.currentMediaItemIndex
            if (pos < 0) return@runCatching
            val mi = p.getMediaItemAt(pos)
            val extras = buildLyricsBundle()
            android.util.Log.d(
                "mMusic",
                "media lyrics extras lrc=${extras?.getString("cn.mmusic.lyrics.lrc")?.length} yrc=${extras?.getString("cn.mmusic.lyrics.yrc")?.length}",
            )
            val meta = mi.mediaMetadata.buildUpon()
                .setExtras(extras ?: android.os.Bundle.EMPTY)
                .build()
            p.replaceMediaItem(pos, mi.buildUpon().setMediaMetadata(meta).build())
        }
    }

    private fun syncLyricLine() {
        val track = _state.value.track
        val ximalaya = track?.isXimalaya == true
        val radio = track?.isRadio == true
        val direct = track?.isDirect == true
        if (track?.id != lyricTrackId || ximalaya != lyricSourceXimalaya || radio != lyricSourceRadio) {
            lyricTrackId = track?.id ?: -1
            lyricSourceXimalaya = ximalaya
            lyricSourceRadio = radio
            lyricJob?.cancel()
            lyricLines = emptyList()
            currentLyricLine = null
            updateMediaMetadataLyric(null)
            val id = if (ximalaya || radio || direct) 0L else (track?.id ?: 0L)
            if (id > 0 && !videoMode) {
                val c = client ?: return
                lyricJob = scope.launch {
                    runCatching {
                        cn.mmusic.app.data.api.LyricRepository(c).load(id)
                    }.onSuccess { lyr ->
                        if (lyricTrackId == id) {
                            lyricLines = lyr.lines
                            updateMediaMetadataLyrics()
                        }
                    }
                }
            }
            PlaybackService.refresh()
        }
        if (lyricLines.isEmpty()) return
        val pos = _positionMs.value
        val line = lyricLines.lastOrNull { it.startMs <= pos }?.text?.takeIf { it.isNotBlank() }
        if (line != currentLyricLine) {
            currentLyricLine = line
            updateMediaMetadataLyric(line)
            PlaybackService.refresh()
        }
    }

    fun init(context: Context) {
        ListenFavoritesStore.init(context)
        ListenHistoryStore.init(context)
        if (player != null) return
        Settings.init(context)
        cn.mmusic.app.playback.PlaybackSpeed.init(context)
        PlayHistory.init(context)
        _history.value = PlayHistory.load()
        val c = NeteaseClient(CookieStore(context))
        client = c
        mvRepo = MvRepository(c)
        vocalCancelProcessor.enabled = Settings.vocalCancel
        val exo = cn.mmusic.app.playback.PlaybackEngines.buildAudio(
            context,
            VocalCancelRenderersFactory(context, vocalCancelProcessor),
        )
        // R-430：共享倍速（音乐/MV 用同一个播放器）
        cn.mmusic.app.playback.PlaybackSpeed.register { exo.setPlaybackSpeed(it) }
        // 拔耳机/断蓝牙时暂停，别直接外放
        runCatching { exo.setHandleAudioBecomingNoisy(true) }
        // R-417：连续播放 → 每首播完是否自动接下一个（关闭时停在这一首结尾）
        applyContinuousTo(exo)
        exo.setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                .build(),
            true,
        )
        // R-512：播放器本身同一时刻只挂一个 MV/视频 MediaItem，系统会据此认为“没有下一首”；
        // 用 ForwardingPlayer 把队列的下一首/上一首命令暴露给 MediaSession，锁屏控件才会出现，
        // 并把命令转给 Playback.next()/previous()（它们会解析下一个直链）。
        sessionPlayerImpl = object : ForwardingPlayer(exo) {
            override fun getAvailableCommands(): Player.Commands {
                // 始终要暴露上一首/下一首：MV/视频队列在 ExoPlayer 里是临时单条，
                // 若等切到 videoMode 才动态追加，已连接的锁屏 controller 可能拿不到新命令。
                val b = super.getAvailableCommands().buildUpon()
                b.add(Player.COMMAND_SEEK_TO_NEXT)
                b.add(Player.COMMAND_SEEK_TO_PREVIOUS)
                b.add(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM)
                b.add(Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)
                b.add(Player.COMMAND_SEEK_TO_NEXT_WINDOW)
                b.add(Player.COMMAND_SEEK_TO_PREVIOUS_WINDOW)
                return b.build()
            }

            override fun seekToNext() { this@Playback.next() }
            override fun seekToNextMediaItem() { this@Playback.next() }
            override fun seekToPrevious() { this@Playback.previous() }
            override fun seekToPreviousMediaItem() { this@Playback.previous() }
            override fun seekToNextWindow() { this@Playback.next() }
            override fun seekToPreviousWindow() { this@Playback.previous() }
        }
        _playerFlow.value = exo
        exo.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                _state.value = _state.value.copy(isPlaying = isPlaying)
                if (!isPlaying) {
                    saveListenHistoryPosition()
                    saveLocalResumePosition()
                    saveZJiaHistoryNow(force = true)
                }
                saveSnapshotPosition()
                // R-572：Media3 不保证在每次 isPlaying 变化时刷新媒体通知；
                // 显式刷新会让 PlaybackService 在真正播放时调用 startForeground，
                // 否则前台服务可能退化成普通服务，锁屏约 1-2 分钟后被系统 idle 停掉。
                PlaybackService.refresh()
            }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                if (videoMode) return
                if (localMode) {
                    val idx = player?.currentMediaItemIndex ?: 0
                    val item = localQueue.getOrNull(idx) ?: return
                    val currentLocal = localTrack(item, idx)
                    _state.value = _state.value.copy(
                        track = currentLocal,
                        index = idx,
                        queueSize = localQueue.size,
                        loading = false,
                        durationMs = 0L,
                        // 自动切歌到视频时，界面要跟着换成视频面板
                        isVideo = item.isVideo,
                    )
                    recordHistory(currentLocal)
                    enrichLocalFromTags(item, if (item.songId > 0) item.songId else -(idx + 1).toLong())
                    saveLocalResumePosition()
                    return
                }
                if (enqueuedStart < 0) return
                val p = player ?: return
                val playerIndex = p.currentMediaItemIndex
                val abs = enqueuedStart + playerIndex
                val expected = queue.getOrNull(abs)
                val mediaId = mediaItem?.mediaId
                // R-261：窗口条目和队列索引必须对得上；对不上就按播放器实际的 mediaId 找歌，
                // 只同步界面、不再补队列，避免「显示的」和「唱的」继续错下去
                if (expected == null || mediaId != expected.id.toString()) {
                    val actual = mediaId?.toLongOrNull()
                        ?.let { id -> queue.indexOfFirst { it.id == id } } ?: -1
                    android.util.Log.w(
                        "mMusic",
                        "播放器窗口错位: playerIndex=$playerIndex abs=$abs " +
                            "mediaId=$mediaId actual=$actual",
                    )
                    if (actual >= 0) {
                        val t = queue[actual]
                        _state.value = _state.value.copy(
                            track = t,
                            index = actual,
                            queueSize = queue.size,
                            loading = false,
                            durationMs = 0L,
                            isVideo = false,
                        )
                        recordHistory(t)
                        saveResumePoint(t)
                    }
                    return
                }
                val track = expected
                _state.value = _state.value.copy(
                    track = track,
                    index = abs,
                    queueSize = queue.size,
                    loading = false,
                    durationMs = 0L,
                    error = null,
                    isVideo = false,
                )
                recordHistory(track)
                saveResumePoint(track)
                appendMore(abs)
                saveSnapshotFull()
            }

            override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                android.util.Log.w("mMusic", "player error: ${error.errorCodeName} ${error.message}")
                val failure = cn.mmusic.app.playback.PlaybackFailures.classify(error)
                if (failure.kind == cn.mmusic.app.playback.PlaybackFailureKind.UNKNOWN) {
                    CrashReporting.captureNonFatal(error, "playback_unknown", mapOf("videoMode" to videoMode.toString()))
                }
                if (videoMode) {
                    _state.value = _state.value.copy(
                        error = cn.mmusic.app.playback.PlaybackFailures.describe(error),
                        loading = false,
                    )
                    return
                }
                // 锁屏/弱网下偶发的取流失败：重试当前这首，别直接停下
                val retried = _state.value
                if (retried.index in queue.indices && retryCount < 2) {
                    retryCount++
                    scope.launch {
                        kotlinx.coroutines.delay(2000)
                        // R-605：播放出错（常见 403 过期）时丢掉该歌的地址缓存，重试时重新解析。
                        queue.getOrNull(retried.index)?.takeIf { it.isNetease }?.let {
                            resolver.invalidate(it.id)
                        }
                        // R-620：电台网关 401（token 过期 / secret 轮换）→ 清 token 缓存，重试时重新申请。
                        if (queue.getOrNull(retried.index)?.isRadio == true &&
                            failure.kind == cn.mmusic.app.playback.PlaybackFailureKind.AUTH
                        ) {
                            cn.mmusic.app.data.radio.RadioTokenApi.clearCache()
                        }
                        playAt(retried.index)
                    }
                } else {
                    _state.value = _state.value.copy(
                        error = cn.mmusic.app.playback.PlaybackFailures.describe(error),
                        loading = false,
                    )
                    retryCount = 0
                }
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_READY) {
                    retryCount = 0
                    android.util.Log.d("mMusic", "player READY duration=${exo.duration}")
                    _state.value = _state.value.copy(
                        loading = false,
                        durationMs = exo.duration.coerceAtLeast(0),
                    )
                }
                if (playbackState == Player.STATE_ENDED) {
                    if (videoMode) {
                        // R-417：MV 自动下一支也跟「连续播放」；关了就让这一支停在结尾
                        if (autoContinueNow()) {
                            val next = _videoIndex.value + 1
                            if (next <= videoQueue.lastIndex) playVideoAt(next)
                        }
                        return
                    }
                    if (_state.value.repeatOne) {
                        exo.seekTo(0)
                        exo.play()
                    } else if (autoContinueNow()) {
                        next()
                    }
                    // 关闭「连续播放」：播完当前就停（不自动 next）
                }
            }
        })
        player = exo
        appContext = context.applicationContext
        connectController(context.applicationContext)
        ticker = scope.launch {
            while (isActive) {
                player?.let { p ->
                    _positionMs.value = p.currentPosition.coerceAtLeast(0)
                    if (p.duration > 0 && p.duration != _state.value.durationMs) {
                        _state.value = _state.value.copy(durationMs = p.duration)
                    }
                    val buffered = p.bufferedPosition.coerceAtLeast(0)
                    if (buffered != _state.value.bufferedMs) {
                        _state.value = _state.value.copy(bufferedMs = buffered)
                    }
                }
                syncLyricLine()
                syncChapters()
                snapshotTicks++
                if (snapshotTicks % 33 == 0) {  // ≈5s
                    saveSnapshotPosition()
                    saveListenHistoryPosition()
                    saveLocalResumePosition()
                    saveZJiaHistoryNow()
                }
                delay(150)
            }
        }
    }

    // ---------- 官方伴奏版（R-168 / 方案 A） ----------
    private var swappedOriginalUrl: String? = null

    /** 当前是不是正在播「换源后的官方伴奏」 */
    val hasSwappedSource: Boolean get() = swappedOriginalUrl != null

    /** 把当前媒体项的音频地址换掉：队列、封面、歌名都不变，只换声音（播放位置保留） */
    fun swapCurrentSource(newUrl: String): Boolean {
        val p = player ?: return false
        val track = _state.value.track ?: return false
        val idx = p.currentMediaItemIndex
        if (idx < 0) return false
        if (swappedOriginalUrl == null) {
            swappedOriginalUrl = p.currentMediaItem?.localConfiguration?.uri?.toString()
        }
        val pos = p.currentPosition
        runCatching {
            p.replaceMediaItem(idx, buildItem(track, newUrl))
            p.prepare()
            p.seekTo(pos)
            p.play()
        }.onFailure { return false }
        return true
    }

    /** 切回原曲（官方伴奏模式下再点一次图标） */
    fun restoreOriginalSource(): Boolean {
        val orig = swappedOriginalUrl ?: return false
        val p = player ?: return false
        val track = _state.value.track ?: return false
        val idx = p.currentMediaItemIndex
        if (idx < 0) return false
        val pos = p.currentPosition
        swappedOriginalUrl = null
        runCatching {
            p.replaceMediaItem(idx, buildItem(track, orig))
            p.prepare()
            p.seekTo(pos)
            p.play()
        }.onFailure { return false }
        return true
    }

    /**
     * 找官方伴奏版：按「歌名 + 伴奏 / instrumental」搜，命中要求标题含伴奏类关键词、
     * 时长和原曲相差 15 秒以内、标题包含原歌名前几个字，再解析出可播放地址。
     */
    suspend fun findInstrumentalUrl(track: Track): String? {
        val api = client ?: return null
        val repo = SearchRepository(api)
        val title = track.name.trim()
        if (title.isBlank()) return null
        val shortTitle = title.take(minOf(6, title.length))
        val queries = listOf(
            "$title ${track.artistsText} 伴奏",
            "$title 伴奏",
            "$title instrumental",
        )
        for (q in queries) {
            val hits = runCatching { repo.search(q, limit = 30) }.getOrNull().orEmpty()
            // 伴奏版时长常和原曲差几十秒，允许 45 秒误差，并按「最接近原曲时长」优先
            val pick = hits.asSequence()
                .filter { h ->
                    val n = h.name
                    val lower = n.lowercase()
                    val isInst = n.contains("伴奏") || n.contains("纯音乐") ||
                        lower.contains("instrumental") || lower.contains("off vocal") ||
                        lower.contains("inst") || lower.contains("karaoke")
                    val durOk = track.dt <= 0 || h.duration <= 0 ||
                        kotlin.math.abs(h.duration - track.dt) <= 45000
                    isInst && durOk && n.contains(shortTitle)
                }
                .sortedBy { h ->
                    if (track.dt > 0 && h.duration > 0) kotlin.math.abs(h.duration - track.dt) else 0L
                }
                .firstOrNull()
                ?: continue
            val url = runCatching { resolver.resolve(pick.id) }.getOrNull()?.first
            if (!url.isNullOrBlank()) {
                android.util.Log.d("mMusic", "instrumental hit: ${pick.name} (${pick.id})")
                return url
            }
        }
        return null
    }

    private var pendingSeekMs: Long = 0L

    /** 当前播放来源（用于列表续播，如 playlist:123 / artist:6452 / local） */
    var resumeContextKey: String? = null

    /**
     * 0.9.365 / R-417：显式整段播放（播放全部 / 电台）即使「连续播放」关闭也连续。
     * 普通点一首/一集传 false（跟 config 走）；「连续播放」总开关是唯一用户设置。
     */
    @Volatile private var forceContinuous = false

    /** 当前是否允许「播完自动接下一个」：显式整段 > 总开关 */
    private fun autoContinueNow(): Boolean = cn.mmusic.app.playback.ContinuousPolicy.autoContinue(
        explicitSession = forceContinuous,
        setting = cn.mmusic.app.data.config.AppConfig.defaults.continuousPlayback,
    )

    /**
     * 把「连续播放」落到播放器：开启 → 允许 ExoPlayer 自动接下一个（无缝）；
     * 关闭 → pauseAtEndOfMediaItems=true（每首/每支播完就停在结尾，不自动跳）。
     * 显式整段播放（forceContinuous）仍允许连续。
     */
    private fun applyContinuousTo(p: androidx.media3.common.Player) {
        runCatching {
            // 音乐模块 MV 队列由 Playback 自己在 STATE_ENDED 里推进，强制 false 保证能收到 ENDED；
            // 连续播放关闭时 listener 不会推进，效果仍是停在这一支。
            (p as? androidx.media3.exoplayer.ExoPlayer)?.pauseAtEndOfMediaItems =
                if (videoMode) false else cn.mmusic.app.playback.ContinuousPolicy.pauseAtEnd(autoContinueNow())
        }
    }

    /** 设置页切换「连续播放」后调用：让当前播放器立即生效 */
    fun refreshContinuousMode() {
        player?.let { applyContinuousTo(it) }
    }

    /** 听书章节进独立历史/续播（R-464）；在此之前不要污染音乐历史。 */
    private fun recordHistory(track: Track) {
        // Z家 直链走独立历史（R-557），不污染网易音乐历史。
        if (track.isDirect) {
            saveZJiaHistoryNow(force = true)
            return
        }
        // FG-02：本地音频/视频也进最近播放；必须先于听书/电台分类，避免被来源分支吞掉
        if (track.localUri != null) {
            PlayHistory.record(track)
            _history.value = PlayHistory.load()
            return
        }
        if (track.isRadio) {
            track.radioStation?.let { RadioHistoryStore.record(appContext, it) }
            return
        }
        if (track.isXimalaya) {
            ListenHistoryStore.recordStart(track)
            return
        }
        PlayHistory.record(track)
        _history.value = PlayHistory.load()
    }

    /** 听书进度：故意不走音乐快照/续播，只写本地听书历史。 */
    private fun saveListenHistoryPosition() {
        val track = _state.value.track ?: return
        if (!track.isXimalaya || localMode || videoMode) return
        ListenHistoryStore.savePosition(track, _positionMs.value, _state.value.durationMs)
    }

    private fun saveResumePoint(track: Track) {
        if (track.isXimalaya || track.isRadio || track.isDirect) return
        // 位置始终记录（便于重新开启「连续播放」后接着听）；是否自动应用由总开关决定
        val key = resumeContextKey ?: return
        val idx = queue.indexOfFirst { it.id == track.id }
        cn.mmusic.app.data.resume.ResumeRepository.saveMusic(
            key, track.id, if (idx >= 0) idx else 0, _positionMs.value, track.name,
        )
    }

    /**
     * R-476：本地队列与在线列表共用 ResumeRepository，按条目 + 毫秒进度保存。
     * 之前 local 模式只写开始时的 index/0，播放过程从不更新，切走/杀进程后续播自然失效。
     */
    private fun saveLocalResumePosition() {
        if (videoMode || !localMode) return
        val key = resumeContextKey ?: return
        if (localQueue.isEmpty()) return
        val idx = (player?.currentMediaItemIndex ?: _state.value.index)
            .coerceIn(0, localQueue.lastIndex)
        val item = localQueue.getOrNull(idx) ?: return
        val pos = (player?.currentPosition ?: _positionMs.value).coerceAtLeast(0)
        cn.mmusic.app.data.resume.ResumeRepository.saveMusic(
            key,
            if (item.songId > 0) item.songId else 0L,
            idx,
            pos,
            item.title,
        )
    }

    /**
     * R-481：当前正在占用音频播放器的模块（music / listen）。本地队列也归音乐模块；
     * 视频 MV 模式不属于音频模块，不参与音频队列恢复。
     */
    fun currentAudioModule(): String? {
        if (videoMode) return null
        if (localMode) return MODULE_MUSIC
        if (queue.isNotEmpty()) {
            if (queue.first().isDirect) return MODULE_ZJIA
            if (queue.first().isRadio) return MODULE_RADIO
            return if (listenMode || queue.first().isXimalaya) MODULE_LISTEN else MODULE_MUSIC
        }
        val t = _state.value.track ?: return null
        return when {
            t.isDirect -> MODULE_ZJIA
            t.isRadio -> MODULE_RADIO
            t.isXimalaya -> MODULE_LISTEN
            else -> MODULE_MUSIC
        }
    }

    /** 切走音频模块前保存当前模块的完整队列/条目/进度（暂停态恢复，不自动出声）。 */
    fun saveCurrentModuleSession() {
        if (videoMode) return
        val module = currentAudioModule() ?: return
        val pos = (player?.currentPosition ?: _positionMs.value).coerceAtLeast(0)
        if (localMode && localQueue.isNotEmpty()) {
            val idx = _state.value.index.coerceIn(0, localQueue.lastIndex)
            moduleSessions[module] = AudioSession.Local(
                items = localQueue.toList(),
                index = idx,
                positionMs = pos,
                resumeKey = resumeContextKey,
                explicitContinuous = forceContinuous,
                repeatOne = _state.value.repeatOne,
            )
        } else if (queue.isNotEmpty()) {
            val idx = _state.value.index.coerceIn(0, queue.lastIndex)
            moduleSessions[module] = AudioSession.Online(
                tracks = queue.toList(),
                index = idx,
                positionMs = pos,
                resumeKey = resumeContextKey,
                explicitContinuous = forceContinuous,
                repeatOne = _state.value.repeatOne,
                listen = listenMode,
                listenLoadMore = listenLoadMore,
            )
        }
    }

    /** 切回音频模块时恢复它自己的播放队列；只恢复为暂停态，是否出声由用户再点播放。 */
    fun restoreModuleSession(module: String): Boolean {
        if (videoMode) return false
        val session = moduleSessions[module] ?: return false
        when (session) {
            is AudioSession.Online -> playQueue(
                tracks = session.tracks,
                index = session.index,
                startPositionMs = session.positionMs,
                resumeKey = session.resumeKey,
                autoPlay = false,
                explicitContinuous = session.explicitContinuous,
                listenLoadMore = if (session.listen) session.listenLoadMore else null,
            )
            is AudioSession.Local -> playLocalQueue(
                items = session.items,
                index = session.index,
                autoPlay = false,
                resumeKey = session.resumeKey,
                startPositionMs = session.positionMs,
                explicitContinuous = session.explicitContinuous,
            )
        }
        applyRepeatOne(session.repeatOne)
        return true
    }

    private fun applyRepeatOne(value: Boolean) {
        runCatching {
            player?.repeatMode = if (value) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
        }
        _state.value = _state.value.copy(repeatOne = value)
    }

    // 用 playWhenReady 而不是 isPlaying：切歌缓冲时 isPlaying 会短暂为 false，
    // 但用户意图仍是播放，快照不能因此被记成暂停
    private fun snapshotPlaying(): Boolean = player?.playWhenReady == true

    private fun saveSnapshotFull(playing: Boolean? = null) {
        val ctx = appContext ?: return
        if (listenMode || !snapshotEnabled || queue.isEmpty() || localMode || videoMode) return
        if (queue.any { it.isRadio }) return
        val idx = _state.value.index.coerceIn(0, queue.lastIndex)
        PlaybackSnapshot.saveQueue(
            ctx, queue, idx, _positionMs.value, playing ?: snapshotPlaying(),
            _state.value.repeatOne, resumeContextKey, queue.getOrNull(idx)?.name.orEmpty(),
        )
        lastSnapshotQueueSize = queue.size
    }

    private fun saveSnapshotPosition() {
        val ctx = appContext ?: return
        if (listenMode || !snapshotEnabled || queue.isEmpty() || localMode || videoMode) return
        if (queue.any { it.isRadio }) return
        PlaybackSnapshot.savePosition(ctx, _positionMs.value, snapshotPlaying())
    }

    /** 冷启动恢复（ST-05）：只恢复「上次正在播放」且 24h 内的在线列表。 */
    fun restoreSnapshotIfNeeded(context: android.content.Context): Boolean {
        // R-417：关闭「连续播放」时冷启动不恢复上次播放（干净启动）
        if (!cn.mmusic.app.data.config.AppConfig.defaults.continuousPlayback) return false
        init(context)
        if ((player?.mediaItemCount ?: 0) > 0 || queue.isNotEmpty()) return false
        val s = PlaybackSnapshot.load(context) ?: return false
        // 任何状态都恢复成暂停态：队列/曲目/进度/播放模式还原，但不自动出声
        playQueue(s.tracks, s.index, s.positionMs, s.contextKey, autoPlay = false)
        if (s.repeatOne) {
            runCatching { player?.repeatMode = androidx.media3.common.Player.REPEAT_MODE_ONE }
            _state.value = _state.value.copy(repeatOne = true)
        }
        android.util.Log.d("mMusic", "restored snapshot: ${s.title} #${s.index} @${s.positionMs}ms")
        return true
    }

    /** 全球电台入口（R-514）：走同一个 ExoPlayer/MediaSession/通知，不新建播放器。 */
    fun playRadioStation(station: RadioStation) {
        if (station.stationUuid.isBlank() || station.streamUrl.isBlank()) return
        // R-620：全球电台只对已登录 mMusic 账号的用户开放（token 也绑 uid）。
        if (!MaccmsAuth.isLoggedIn) {
            android.widget.Toast.makeText(
                appContext,
                "请先登录 mMusic 账号后再收听全球电台（我的 → 登录 mMusic 账号）",
                android.widget.Toast.LENGTH_LONG,
            ).show()
            return
        }
        playQueue(
            tracks = listOf(station.toTrack()),
            index = 0,
            autoPlay = true,
            explicitContinuous = false,
            resumeKey = null,
        )
    }

    fun playQueue(
        tracks: List<Track>,
        index: Int,
        startPositionMs: Long = 0L,
        resumeKey: String? = null,
        autoPlay: Boolean = true,
        /** true = 用户显式整段播放（播放全部/电台）：即使「连续播放」关闭也连续 */
        explicitContinuous: Boolean = false,
        /** 听书：当前页播完后再取下一页章节（R-463）。非听书队列传 null。 */
        listenLoadMore: (suspend () -> List<Track>)? = null,
    ) {
        if (tracks.isEmpty()) return
        // 新队列替换前先记下当前 Z家 直链的进度
        saveZJiaHistoryNow(force = true)
        if (listenMode) saveListenHistoryPosition()
        forceContinuous = explicitContinuous
        refreshContinuousMode()
        // 直链来源（Z家）不进入网易音乐的冷启动快照/历史；只走当前会话与模块内队列。
        val direct = tracks.firstOrNull()?.isDirect == true
        snapshotEnabled = !direct
        listenMode = tracks.firstOrNull()?.isXimalaya == true
        listenLoadJob?.cancel()
        listenLoadJob = null
        listenLoadRunning = false
        pendingListenNext = false
        this.listenLoadMore = if (listenMode) listenLoadMore else null
        if (listenMode) {
            // 听书续播在 R-464 单独做；此前不要把音乐冷启动快照覆盖成听书队列。
            PlaybackSnapshot.clear(appContext)
        }
        pendingAutoPlay = autoPlay
        resumeContextKey = resumeKey
        pendingSeekMs = startPositionMs.coerceAtLeast(0)
        queue = tracks
        _queue.value = tracks
        videoJob?.cancel()
        videoJob = null
        audioResumeValid = false
        videoQueue = emptyList()
        _videoIndex.value = 0
        _videoReady.value = false
        videoMode = false
        _playlist.value = tracks.asPlayableAudioItems()
        _playlistIndex.value = index.coerceIn(0, tracks.lastIndex)
        playAt(index)
        saveSnapshotFull(playing = autoPlay)
    }

    /** 听书入口：强制连播（章节队列），并允许播到当前页末尾时再加载下一页。 */
    fun playListenQueue(
        tracks: List<Track>,
        index: Int,
        loadMore: (suspend () -> List<Track>)? = null,
        startPositionMs: Long = 0L,
    ) {
        playQueue(
            tracks = tracks,
            index = index,
            startPositionMs = startPositionMs,
            explicitContinuous = true,
            listenLoadMore = loadMore,
        )
    }

    /**
     * 队列里可能有只有 id 和歌名、没有专辑封面的 Track（百科、相似歌曲等入口）。
     * 这里统一用 /song/detail 补齐封面/艺人/时长，保证播放页一定有图。
     */
    private fun enrichCover(songId: Long, index: Int) {
        val c = client ?: return
        if (queue.getOrNull(index)?.isXimalaya == true) return
        if (queue.getOrNull(index)?.isRadio == true) return
        if (queue.getOrNull(index)?.isDirect == true) return
        scope.launch {
            runCatching {
                json.decodeFromString<SongDetailEnvelope>(
                    c.get("/song/detail", mapOf("ids" to songId.toString())),
                ).songs.firstOrNull()
            }.getOrNull()?.let { d ->
                val current = queue.getOrNull(index) ?: return@let
                if (!current.al?.picUrl.isNullOrBlank()) return@let
                val fixed = current.copy(
                    al = d.al ?: current.al,
                    ar = d.ar.ifEmpty { current.ar },
                    dt = if (d.dt > 0) d.dt else current.dt,
                    mv = if (d.mv > 0) d.mv else current.mv,
                )
                queue = queue.toMutableList().also { it[index] = fixed }
                _queue.value = queue
                if (_state.value.index == index) {
                    _state.value = _state.value.copy(track = fixed)
                }
                // 同步更新 ExoPlayer 当前媒体项的封面元数据
                runCatching {
                    val p = player ?: return@runCatching
                    val pos = p.currentMediaItemIndex
                    val item = p.getMediaItemAt(pos)
                    if (item.mediaId == songId.toString()) {
                        val newMeta = item.mediaMetadata.buildUpon()
                            .setArtist(fixed.artistsText)
                            .setAlbumTitle(fixed.al?.name)
                            .setArtworkUri(fixed.al?.picUrl?.let { android.net.Uri.parse(it) })
                            .build()
                        p.replaceMediaItem(pos, item.buildUpon().setMediaMetadata(newMeta).build())
                    }
                }
            }
        }
    }

    private var localTagsJob: kotlinx.coroutines.Job? = null

    /** R-235：给本地队列补上文件标签（队列面板要显示封面/歌手），最多处理前 80 条 */
    private fun loadLocalQueueTags() {
        localTagsJob?.cancel()
        localTagsJob = scope.launch {
            val ctx = appContext ?: return@launch
            localQueue.take(80).forEachIndexed { i, item ->
                val key = if (item.songId > 0) item.songId.toString() else item.uri.toString().hashCode().toString()
                val cached = cn.mmusic.app.data.local.LocalCoverStore.cached(ctx, key)
                val tags = cn.mmusic.app.data.local.LocalTagCache.get(item.uri.toString())
                    ?: if (cached == null) {
                        runCatching { cn.mmusic.app.data.local.LocalTagCache.getOrLoad(ctx, item.uri) }.getOrNull()
                    } else {
                        null
                    }
                val cover = cached ?: tags?.coverBytes?.let {
                    cn.mmusic.app.data.local.LocalCoverStore.save(ctx, key, it)
                }
                if (tags == null && cover == null) return@forEachIndexed
                val list = _queue.value.toMutableList()
                val cur = list.getOrNull(i) ?: return@forEachIndexed
                val artistList = tags?.artist?.split("/", "、", ",")
                    ?.map { it.trim() }?.filter { it.isNotBlank() }
                    ?.map { cn.mmusic.app.data.model.ArtistRef(name = it) }
                    ?.takeIf { it.isNotEmpty() }
                list[i] = cur.copy(
                    name = tags?.title ?: cur.name,
                    ar = artistList ?: cur.ar,
                    al = cn.mmusic.app.data.model.AlbumRef(
                        id = cur.al?.id ?: 0,
                        name = tags?.album ?: cur.al?.name,
                        picUrl = cover ?: cur.al?.picUrl,
                    ),
                )
                _queue.value = list
            }
        }
    }

    /**
     * R-233：本地播放优先读文件标签（标题/演唱者/专辑/封面/歌词/网易 id），
     * 缺什么再按 id 去网易补；断网也能显示封面与歌词。
     */
    private fun enrichLocalFromTags(item: LocalItem, expectedId: Long) {
        scope.launch {
            val ctx = appContext ?: return@launch
            val tags = runCatching {
                cn.mmusic.app.data.local.LocalTagReader.read(ctx, item.uri)
            }.getOrNull()
            val current = _state.value.track ?: return@launch
            if (current.id != expectedId) return@launch

            val coverUrl = tags?.coverBytes?.let {
                cn.mmusic.app.data.local.LocalCoverStore.save(ctx, localCoverKey(item), it)
            }
            val artistList = tags?.artist?.split("/", "、", ",")
                ?.map { it.trim() }
                ?.filter { it.isNotBlank() }
                ?.map { cn.mmusic.app.data.model.ArtistRef(name = it) }
                ?.takeIf { it.isNotEmpty() }
            val updated = current.copy(
                id = if (expectedId > 0) expectedId else (tags?.songId?.takeIf { it > 0 } ?: expectedId),
                name = tags?.title ?: current.name,
                ar = artistList ?: current.ar,
                al = cn.mmusic.app.data.model.AlbumRef(
                    id = current.al?.id ?: 0,
                    name = tags?.album ?: current.al?.name,
                    picUrl = coverUrl ?: current.al?.picUrl,
                ),
            )
            android.util.Log.d(
                "mMusic",
                "local tags ${item.title}: id=${tags?.songId} lyrics=${tags?.lyrics?.length} cover=${tags?.coverBytes?.size}",
            )
            _state.value = _state.value.copy(
                track = updated,
                localLyrics = tags?.lyrics,
                localYrc = tags?.yrc,
            )
            runCatching {
                val p = player ?: return@runCatching
                val pos = p.currentMediaItemIndex
                val mi = p.getMediaItemAt(pos)
                val meta = mi.mediaMetadata.buildUpon()
                    .setTitle(updated.name)
                    .setArtist(updated.artistsText)
                    .setAlbumTitle(updated.al?.name)
                    .setArtworkUri(updated.al?.picUrl?.let { android.net.Uri.parse(it) })
                    .apply {
                        // R-250：锁屏/通知栏用 artworkData（本地封面是 App 私有 cache 文件，系统进程读不到 file://）
                        tags?.coverBytes?.takeIf { it.isNotEmpty() }?.let {
                            setArtworkData(it, androidx.media3.common.MediaMetadata.PICTURE_TYPE_FRONT_COVER)
                        }
                    }
                    .setExtras(buildLyricsBundle() ?: android.os.Bundle.EMPTY)
                    .build()
                p.replaceMediaItem(pos, mi.buildUpon().setMediaMetadata(meta).build())
            }
            // R-510：本地封面 file:// 现在可直接解码，立即刷新锁屏/系统媒体 metadata，
            // 避免沿用上一首的 legacy artwork。
            runCatching { updateMediaMetadataLyric(currentLyricLine) }
            // R-510/R-511：本地视频的 `_<数字>` 是 MV/视频 id，不是歌曲 id；
            // 绝不能拿它走 /song/detail，否则《自由的你_34813617.mp4》会被写成《鸟の诗》/Lia 的歌。
            if (item.isVideo) {
                val videoKey = item.videoId ?: item.songId.takeIf { it > 0 }?.toString()
                if (videoKey != null) backfillLocalVideoTags(ctx, item, expectedId, videoKey)
                return@launch
            }
            // R-483：按本地文件来源分流。听书没有歌词，不能因歌词为空再用网易 id 去补；
            // 听书缺标题/歌手/专辑/封面走喜马拉雅 baseInfo，音乐缺封面/艺人/歌词才走网易。
            val isXimalaya = item.source == Track.SOURCE_XIMALAYA
            val needRemote = if (isXimalaya) {
                tags?.title.isNullOrBlank() || tags?.artist.isNullOrBlank() ||
                    tags?.album.isNullOrBlank() || updated.al?.picUrl.isNullOrBlank()
            } else {
                // 音乐文件缺标题/歌手/专辑/封面/歌词任一，都按网易 id 补一次
                tags?.title.isNullOrBlank() || tags?.artist.isNullOrBlank() ||
                    tags?.album.isNullOrBlank() || updated.al?.picUrl.isNullOrBlank() ||
                    updated.ar.isEmpty() || tags?.lyrics.isNullOrBlank()
            }
            val id = updated.id
            android.util.Log.d(
                "mMusic",
                "local enrich ${item.title}: source=${item.source} id=$id need=$needRemote " +
                    "tagTitle=${tags?.title} tagArtist=${tags?.artist} tagAlbum=${tags?.album} " +
                    "tagCover=${tags?.coverBytes?.size}",
            )
            if (needRemote && id > 0) {
                if (isXimalaya) backfillXimalayaLocalTags(ctx, item, id)
                else backfillLocalTags(ctx, item, id)
            }
        }
    }

    /**
     * 本地文件如果文件名带 songId（下载时命名成「歌名_id」），
     * 用 /song/detail 把封面、艺人、时长补上，播放页就能正常显示。
     */
    /** R-250：读本地封面字节，塞进 MediaMetadata.artworkData，锁屏/通知/车机都能显示 */
    private fun localArtworkBytes(item: LocalItem): ByteArray? {
        val ctx = appContext ?: return null
        val key = localCoverKey(item)
        val uriStr = cn.mmusic.app.data.local.LocalCoverStore.cached(ctx, key)
        android.util.Log.d("mMusic", "local artwork key=$key cached=$uriStr")
        uriStr ?: return null
        val path = android.net.Uri.parse(uriStr).path ?: return null
        return runCatching { java.io.File(path).readBytes().takeIf { it.isNotEmpty() } }
            .onSuccess { android.util.Log.d("mMusic", "local artwork bytes=${it?.size}") }
            .getOrNull()
    }

    private val backfillTried = java.util.Collections.synchronizedSet(mutableSetOf<String>())
    private val backfillToastShown = java.util.Collections.synchronizedSet(mutableSetOf<String>())

    /**
     * R-510/R-511：本地视频只走 MV/视频详情（绝不走歌曲详情）。
     * 只更新当前播放会话/锁屏元数据与封面缓存，不重写几 GB 的视频文件；文件标签由 SAF 补标签修复。
     */
    private fun backfillLocalVideoTags(
        ctx: android.content.Context,
        item: LocalItem,
        expectedId: Long,
        videoKey: String,
    ) {
        val c = client ?: return
        if (!isNetworkAvailable()) return
        if (!backfillTried.add(item.uri.toString())) return
        val mvId = videoKey.toLongOrNull() ?: 0L
        val vid = videoKey.takeIf { it.toLongOrNull() == null }
        scope.launch(Dispatchers.IO) {
            val remote = runCatching { MvRepository(c).meta(mvId, vid) }.getOrNull() ?: return@launch
            if (remote.title.isBlank() && remote.cover.isNullOrBlank()) return@launch
            val cover = fetchCoverBytes(remote.cover)
            val coverPath = cover?.let {
                cn.mmusic.app.data.local.LocalCoverStore.save(ctx, localCoverKey(item), it)
            }
            withContext(Dispatchers.Main) {
                val current = _state.value.track ?: return@withContext
                if (current.id != expectedId) return@withContext
                val artists = remote.artist.takeIf { it.isNotBlank() }
                    ?.let { listOf(cn.mmusic.app.data.model.ArtistRef(name = it)) }
                    ?: current.ar
                val updated = current.copy(
                    name = remote.title.ifBlank { current.name },
                    ar = artists,
                    al = cn.mmusic.app.data.model.AlbumRef(
                        id = current.al?.id ?: 0,
                        name = current.al?.name,
                        picUrl = coverPath ?: current.al?.picUrl,
                    ),
                )
                _state.value = _state.value.copy(track = updated)
                runCatching {
                    val p = player ?: return@runCatching
                    val pos = p.currentMediaItemIndex
                    val mi = p.getMediaItemAt(pos)
                    val meta = mi.mediaMetadata.buildUpon()
                        .setTitle(updated.name)
                        .setArtist(updated.artistsText)
                        .setAlbumTitle(updated.al?.name)
                        .setArtworkUri(updated.al?.picUrl?.let { android.net.Uri.parse(it) })
                        .apply {
                            cover?.takeIf { it.isNotEmpty() }?.let {
                                setArtworkData(
                                    it,
                                    androidx.media3.common.MediaMetadata.PICTURE_TYPE_FRONT_COVER,
                                )
                            }
                        }
                        .build()
                    p.replaceMediaItem(pos, mi.buildUpon().setMediaMetadata(meta).build())
                }
                runCatching { updateMediaMetadataLyric(null) }
                PlaybackService.refresh()
            }
        }
    }

    private fun localCoverKey(item: LocalItem): String =
        if (item.songId > 0) item.songId.toString() else item.uri.toString().hashCode().toString()

    private fun fetchCoverBytes(url: String?): ByteArray? {
        val fixed = url?.replace("http://", "https://")?.takeIf { it.isNotBlank() } ?: return null
        return runCatching {
            cn.mmusic.app.data.api.Http.client.newCall(
                okhttp3.Request.Builder()
                    .url(fixed)
                    .header("User-Agent", "Mozilla/5.0")
                    .build(),
            ).execute().use { r ->
                if (!r.isSuccessful) return@runCatching null
                val raw = r.body?.bytes() ?: return@runCatching null
                cn.mmusic.app.data.local.CoverUtil.compress(raw)
            }
        }.getOrNull()
    }

    /**
     * R-244：本地文件缺「封面 / 歌词」时，从网易补数据并**写回文件**，
     * 以后离线播放、其他播放器也能直接看到；写入失败则只更新当前界面。
     */
    private fun backfillLocalTags(ctx: android.content.Context, item: LocalItem, songId: Long) {
        val c = client ?: return
        if (!isNetworkAvailable()) return
        val key = item.uri.toString()
        if (!backfillTried.add(key)) return
        // 封面下载/写文件是阻塞 IO，必须切到 IO 线程（scope 默认是 Main）
        scope.launch(kotlinx.coroutines.Dispatchers.IO) {
            val detail = runCatching {
                json.decodeFromString<SongDetailEnvelope>(
                    c.get("/song/detail", mapOf("ids" to songId.toString())),
                ).songs.firstOrNull()
            }.getOrNull() ?: return@launch
            val lyricsObj = runCatching {
                cn.mmusic.app.data.api.LyricRepository(c).load(songId)
            }.getOrNull()
            val lrc = lyricsObj?.toLrcText()?.take(60_000)
            val yrc = lyricsObj?.toYrcText()
            val coverUrl = detail.al?.picUrl?.replace("http://", "https://")
            val coverResult = runCatching {
                if (coverUrl == null) return@runCatching null
                cn.mmusic.app.data.api.Http.client.newCall(
                    okhttp3.Request.Builder().url(coverUrl).header("User-Agent", "Mozilla/5.0").build(),
                ).execute().use { r ->
                    if (!r.isSuccessful) return@runCatching null
                    val raw = r.body?.bytes() ?: return@runCatching null
                    cn.mmusic.app.data.local.CoverUtil.compress(raw)
                }
            }
            val cover = coverResult.getOrNull()
            val meta = cn.mmusic.app.player.MediaTagger.Meta(
                title = detail.name.ifBlank { item.title },
                artist = detail.artistsText.ifBlank { item.artist },
                album = detail.al?.name,
                lyrics = lrc?.takeIf { it.isNotBlank() },
                cover = cover,
                neteaseId = songId,
                yrc = yrc,
            )
            val writeResult = cn.mmusic.app.data.local.LocalTagWriter.writeResult(ctx, item.uri, meta)
            android.util.Log.d(
                "mMusic",
                "backfill tags $songId: result=$writeResult cover=${cover?.size} lyrics=${lrc?.length}",
            )
            if (writeResult == cn.mmusic.app.data.local.LocalTagWriter.WriteResult.OK) {
                runCatching {
                    cn.mmusic.app.data.local.LocalTagReader.read(ctx, item.uri)
                }.getOrNull()?.let { cn.mmusic.app.data.local.LocalTagCache.put(key, it) }
                // 重新读新标签刷新界面（此时封面/歌词已存在，不会再次 backfill）
                enrichLocalFromTags(item, songId)
            } else {
                // 只有确实是写入权限被系统拒绝时才说“不是本应用下载”；格式/标签失败分开提示
                showBackfillWriteFailure(ctx, key, writeResult, "封面/歌词")
                val cur = _state.value.track ?: return@launch
                if (cur.id == songId) {
                    val fixed = cur.copy(
                        al = detail.al ?: cur.al,
                        ar = detail.ar.ifEmpty { cur.ar },
                        dt = if (detail.dt > 0) detail.dt else cur.dt,
                    )
                    _state.value = _state.value.copy(
                        track = fixed,
                        localLyrics = lrc?.takeIf { it.isNotBlank() } ?: _state.value.localLyrics,
                        localYrc = yrc ?: _state.value.localYrc,
                    )
                    runCatching {
                        val p = player ?: return@runCatching
                        val pos = p.currentMediaItemIndex
                        val mi = p.getMediaItemAt(pos)
                        val meta = mi.mediaMetadata.buildUpon()
                            .setTitle(fixed.name)
                            .setArtist(fixed.artistsText)
                            .setAlbumTitle(fixed.al?.name)
                            .setArtworkUri(fixed.al?.picUrl?.let { android.net.Uri.parse(it) })
                            .apply {
                                cover?.takeIf { it.isNotEmpty() }?.let {
                                    setArtworkData(it, androidx.media3.common.MediaMetadata.PICTURE_TYPE_FRONT_COVER)
                                }
                            }
                            .build()
                        p.replaceMediaItem(pos, mi.buildUpon().setMediaMetadata(meta).build())
                    }
                }
            }
        }
    }

    /**
     * R-483：听书本地文件缺失 tag/封面时，按喜马拉雅章节 id 取 baseInfo 元数据并写回；
     * 不查网易、不请求歌词。只有来源确实是喜马拉雅（文件名 `_xm_`/或来源标记）才走这里。
     */
    private fun backfillXimalayaLocalTags(ctx: android.content.Context, item: LocalItem, trackId: Long) {
        if (!isNetworkAvailable()) return
        val key = item.uri.toString()
        if (!backfillTried.add(key)) return
        scope.launch(kotlinx.coroutines.Dispatchers.IO) {
            val metaCall = runCatching { listenApi.trackMeta(trackId) }
            val remote = metaCall.getOrNull()
            if (remote == null) {
                android.util.Log.w(
                    "mMusic",
                    "backfill ximalaya meta failed $trackId: ${metaCall.exceptionOrNull()?.message}",
                )
                return@launch
            }
            val current = runCatching {
                cn.mmusic.app.data.local.LocalTagReader.read(ctx, item.uri)
            }.getOrNull()
            val coverUrl = remote.cover.replace("http://", "https://").takeIf { it.isNotBlank() }
            val cover = runCatching {
                if (coverUrl == null) return@runCatching null
                cn.mmusic.app.data.api.Http.client.newCall(
                    okhttp3.Request.Builder().url(coverUrl)
                        .header("User-Agent", "Mozilla/5.0")
                        .header("Referer", "https://www.ximalaya.com/")
                        .build(),
                ).execute().use { r ->
                    if (!r.isSuccessful) return@runCatching null
                    val raw = r.body?.bytes() ?: return@runCatching null
                    cn.mmusic.app.data.local.CoverUtil.compress(raw)
                }
            }.getOrNull()
            val finalCover = current?.coverBytes?.takeIf { it.isNotEmpty() } ?: cover
            val meta = cn.mmusic.app.player.MediaTagger.Meta(
                title = current?.title?.takeIf { it.isNotBlank() }
                    ?: remote.title.ifBlank { item.title },
                artist = current?.artist?.takeIf { it.isNotBlank() }
                    ?: remote.artist.ifBlank { item.artist },
                album = current?.album?.takeIf { it.isNotBlank() }
                    ?: remote.album.takeIf { it.isNotBlank() },
                lyrics = current?.lyrics,
                cover = finalCover,
                yrc = current?.yrc,
            )
            val writeResult = cn.mmusic.app.data.local.LocalTagWriter.writeResult(ctx, item.uri, meta)
            android.util.Log.d(
                "mMusic",
                "backfill ximalaya tags $trackId: result=$writeResult " +
                    "title=${remote.title} cover=${cover?.size}",
            )
            if (writeResult == cn.mmusic.app.data.local.LocalTagWriter.WriteResult.OK) {
                runCatching {
                    cn.mmusic.app.data.local.LocalTagReader.read(ctx, item.uri)
                }.getOrNull()?.let { cn.mmusic.app.data.local.LocalTagCache.put(key, it) }
                enrichLocalFromTags(item, trackId)
            } else {
                showBackfillWriteFailure(ctx, key, writeResult, "章节信息/封面")
                // 写入失败也先把当前界面补上（不改文件）
                val cur = _state.value.track ?: return@launch
                if (cur.id == trackId) {
                    val fixed = cur.copy(
                        name = remote.title.ifBlank { cur.name },
                        ar = if (remote.artist.isNotBlank()) {
                            listOf(cn.mmusic.app.data.model.ArtistRef(name = remote.artist))
                        } else {
                            cur.ar
                        },
                        al = if (remote.album.isNotBlank()) {
                            (cur.al ?: cn.mmusic.app.data.model.AlbumRef()).copy(name = remote.album)
                        } else {
                            cur.al
                        },
                    )
                    _state.value = _state.value.copy(track = fixed)
                }
            }
        }
    }

    private fun showBackfillWriteFailure(
        ctx: android.content.Context,
        key: String,
        result: cn.mmusic.app.data.local.LocalTagWriter.WriteResult,
        what: String,
    ) {
        if (!backfillToastShown.add(key)) return
        val msg = when (result) {
            cn.mmusic.app.data.local.LocalTagWriter.WriteResult.NO_WRITE_ACCESS ->
                "已取到${what}，但该文件不是本应用下载的，系统不允许写入文件"
            cn.mmusic.app.data.local.LocalTagWriter.WriteResult.UNSUPPORTED_FORMAT ->
                "已取到${what}，但该格式暂不支持写回标签（支持 MP3/FLAC/M4A/MP4）"
            cn.mmusic.app.data.local.LocalTagWriter.WriteResult.TAG_FAILED ->
                "已取到${what}，但标签写入失败（文件格式或标签写入器异常）"
            else ->
                "已取到${what}，但写入文件失败（读写异常）"
        }
        android.os.Handler(android.os.Looper.getMainLooper()).post {
            android.widget.Toast.makeText(ctx, msg, android.widget.Toast.LENGTH_LONG).show()
        }
    }

    private fun isNetworkAvailable(): Boolean {
        val ctx = appContext ?: return true
        return runCatching {
            val cm = ctx.getSystemService(android.content.Context.CONNECTIVITY_SERVICE)
                as? android.net.ConnectivityManager
            val net = cm?.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(net) ?: return false
            caps.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET)
        }.getOrDefault(true)
    }

    private fun playAt(index: Int) {
        val track = queue.getOrNull(index) ?: return
        saveZJiaHistoryNow(force = true)
        audioJob?.cancel()
        audioJob = null
        // R-261：新的一次起播会重建播放器窗口，之前排队的补队列任务全部作废
        windowEpoch++
        prefetchJob?.cancel()
        prefetchJob = null
        enqueuedStart = index
        enqueuedEnd = index
        _state.value = _state.value.copy(
            track = track,
            index = index,
            queueSize = queue.size,
            loading = true,
            error = null,
            durationMs = 0L,
            isVideo = false,
        )
        _positionMs.value = 0
        acquireWakeLock()
        localMode = false
        if (_state.value.localLyrics != null) {
            _state.value = _state.value.copy(localLyrics = null)
        }
        // 没有封面的（例如从百科/相似歌曲这类只拿到 id+歌名的入口进队列）统一补一次详情
        if (!track.isXimalaya && !track.isRadio && !track.isDirect && track.al?.picUrl.isNullOrBlank()) enrichCover(track.id, index)
        lastResolveError = null
        val epoch = windowEpoch
        audioJob = scope.launch {
            // 先把当前这首解析出来立刻开播，剩下的在后台补，不让用户干等
            val first = resolveWithRetry(track)
            if (first == null) {
                // 拿不到地址时把旧音频也停掉，避免界面显示新歌、耳朵里还是上一首（R-261）
                runCatching {
                    player?.pause()
                    player?.clearMediaItems()
                }
                enqueuedStart = -1
                enqueuedEnd = -1
                _state.value = _state.value.copy(
                    loading = false,
                    error = when {
                        track.isXimalaya -> lastResolveError?.takeIf { it.isNotBlank() } ?: "拿不到听书播放地址"
                        track.isRadio -> lastResolveError?.takeIf { it.isNotBlank() } ?: "拿不到电台播放地址"
                        track.isDirect -> "文件暂时无法播放"
                        else -> "拿不到播放地址（无版权或未登录）"
                    },
                    playingUrl = null,
                )
                return@launch
            }
            if (!isActive) return@launch
            // 期间用户又切歌了：这次的解析结果作废
            if (windowEpoch != epoch) return@launch
            val (url, level) = first
            recordHistory(track)
            saveResumePoint(track)
            val requested = Settings.quality
            val plain = track.isXimalaya || track.isRadio || track.isDirect
            _state.value = _state.value.copy(
                actualLevel = if (plain) null else level,
                playingUrl = url,
                qualityHint = if (!plain && level != requested) {
                    "已降级为${QualityLevels.label(level)}（${QualityLevels.label(requested)}不可用）"
                } else null,
            )
            ensureServiceRunning()
            enqueuedStart = index
            enqueuedEnd = index
            android.util.Log.d("mMusic", "play ${track.id} 从 $index 起播")
            player?.apply {
                setMediaItem(buildItem(track, url))
                prepare()
                if (pendingAutoPlay) play()
                if (pendingSeekMs > 0) {
                    seekTo(pendingSeekMs)
                    pendingSeekMs = 0L
                }
            }
            // 起播之后再补后面几首进队列
            val rest = resolveBatch(index + 1, WINDOW_SIZE - 1)
            if (rest.isNotEmpty() && windowEpoch == epoch) {
                enqueuedEnd = rest.last().first
                player?.addMediaItems(rest.map { it.second })
                android.util.Log.d("mMusic", "队列窗口补到 $index..$enqueuedEnd")
            }
        }
    }

    private suspend fun resolveWithRetry(track: Track): Pair<String, String>? {
        repeat(3) { attempt ->
            val result = runCatching { resolveUrl(track) }
            val r = result.getOrNull()
            if (r != null) return r
            if (track.isXimalaya || track.isRadio) {
                lastResolveError = result.exceptionOrNull()?.message?.takeIf { it.isNotBlank() }
                    ?: if (track.isXimalaya) "拿不到听书播放地址" else "拿不到电台播放地址"
            }
            if (attempt < 2) {
                android.util.Log.w("mMusic", "resolve ${track.id} failed, retry ${attempt + 1}")
                kotlinx.coroutines.delay(1000)
            }
        }
        return null
    }

    /** 解析 [from, from+want) 的播放地址，做成 MediaItem；失败就停在能解析到的地方 */
    private suspend fun resolveBatch(from: Int, want: Int): List<Pair<Int, MediaItem>> {
        val result = mutableListOf<Pair<Int, MediaItem>>()
        var i = from
        while (i < queue.size && result.size < want) {
            val track = queue[i]
            val r = resolveWithRetry(track) ?: break
            result += i to buildItem(track, r.first)
            i++
        }
        return result
    }

    private fun buildItem(track: Track, url: String): MediaItem {
        val metadata = MediaMetadata.Builder()
            .setTitle(track.name)
            .setArtist(track.artistsText)
            .setAlbumTitle(track.al?.name)
            .setArtworkUri(track.al?.picUrl?.let { android.net.Uri.parse(it) })
            .build()
        return MediaItem.Builder()
            .setUri(url)
            .setMediaId(track.id.toString())
            .setMediaMetadata(metadata)
            .apply { track.mimeType?.takeIf { it.isNotBlank() }?.let { setMimeType(it) } }
            .build()
    }

    /** 快播到窗口末尾时，往后补几首，保证自动切歌永远有下家 */
    private fun appendMore(currentAbs: Int) {
        if (localMode || videoMode || enqueuedStart < 0) return
        if (currentAbs < enqueuedEnd - 1) return
        if (enqueuedEnd >= queue.lastIndex) {
            // 听书章节队列：当前页的章节都排完了，向专辑下一页取（R-463）
            if (listenMode && listenLoadMore != null) loadMoreListenQueue(currentAbs)
            return
        }
        val from = enqueuedEnd + 1
        val expectedEnd = enqueuedEnd
        val expectedCount = expectedEnd - enqueuedStart + 1
        val epoch = windowEpoch
        // 同一时间只跑一个补队列任务：否则快速点下一首时同一批会被追加多次，窗口直接错位（R-261）
        prefetchJob?.cancel()
        prefetchJob = scope.launch {
            val batch = resolveBatch(from, WINDOW_SIZE)
            if (batch.isEmpty()) return@launch
            if (windowEpoch != epoch || localMode) {
                android.util.Log.d("mMusic", "预取丢弃（窗口已重建）: $from..${batch.last().first}")
                return@launch
            }
            val p = player
            if (p == null || enqueuedEnd != expectedEnd || p.mediaItemCount != expectedCount) {
                android.util.Log.w(
                    "mMusic",
                    "预取丢弃（窗口已变化）: epoch=$epoch/$windowEpoch " +
                        "end=$expectedEnd/$enqueuedEnd count=${p?.mediaItemCount}/$expectedCount",
                )
                return@launch
            }
            enqueuedEnd = batch.last().first
            p.addMediaItems(batch.map { it.second })
            android.util.Log.d("mMusic", "预取补到 $from..$enqueuedEnd")
        }
    }

    /** 听书：当前页排完后异步取下一页并追加到同一队列；旧窗口/切换来源后丢弃结果。 */
    private fun loadMoreListenQueue(currentAbs: Int) {
        val loader = listenLoadMore ?: return
        if (!listenMode || listenLoadRunning) return
        val epoch = windowEpoch
        listenLoadRunning = true
        listenLoadJob = scope.launch {
            try {
                val more = loader()
                if (!isActive) return@launch
                if (!listenMode || windowEpoch != epoch) return@launch
                if (more.isEmpty()) {
                    listenLoadMore = null
                    pendingListenNext = false
                    return@launch
                }
                val newQueue = queue + more
                queue = newQueue
                _queue.value = newQueue
                _playlist.value = newQueue.asPlayableAudioItems()
                _state.value = _state.value.copy(queueSize = newQueue.size)
                android.util.Log.d("mMusic", "listen queue +${more.size} -> ${newQueue.size}")
                if (pendingListenNext) {
                    pendingListenNext = false
                    next()
                }
                appendMore(currentAbs)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.w("mMusic", "listen load more failed: ${e.message}")
            } finally {
                listenLoadRunning = false
            }
        }
    }

    /** 播放器窗口是否和 queue/enqueued 完全对齐（媒体 id 逐一比对） */
    private fun windowAligned(expectedCount: Int): Boolean {
        val p = player ?: return false
        if (localMode || enqueuedStart < 0) return false
        if (p.mediaItemCount != expectedCount) return false
        for (i in 0 until expectedCount) {
            val expected = queue.getOrNull(enqueuedStart + i) ?: return false
            if (p.getMediaItemAt(i).mediaId != expected.id.toString()) return false
        }
        return true
    }

    private suspend fun resolveUrl(track: Track): Pair<String, String>? = when {
        track.isDirect -> track.directUrl?.takeIf { it.isNotBlank() }?.let { it to "direct" }
        track.isXimalaya -> {
            // baseInfo 的密文地址由 ListenPlayUrl 用官方 dws 同源的 AES key 解密
            listenApi.trackPlayUrl(track.id) to "ximalaya"
        }
        track.isRadio -> track.radioStation?.let { station ->
            if (!MaccmsAuth.isLoggedIn) error("请先登录 mMusic 账号后再收听全球电台")
            val token = if (RadioGateway.needsGateway(station)) {
                RadioTokenApi.token(appContext ?: error("应用未初始化"), station.stationUuid)
            } else ""
            val url = RadioGateway.playableUrl(station, token)
            if (url.isBlank()) null else url to "radio"
        }
        else -> resolver.resolve(track.id)
    }

    /** 从队列里移除某一首（队列弹层用） */
    fun removeFromQueue(index: Int) {
        if (index !in queue.indices) return
        val newQueue = queue.toMutableList().also { it.removeAt(index) }
        queue = newQueue
        _queue.value = newQueue
        if (newQueue.isEmpty()) {
            player?.stop()
            _state.value = _state.value.copy(track = null, isPlaying = false, queueSize = 0, index = 0)
            return
        }
        val currentIndex = _state.value.index
        when {
            index < currentIndex -> _state.value = _state.value.copy(index = currentIndex - 1, queueSize = newQueue.size)
            index == currentIndex -> playAt(currentIndex.coerceAtMost(newQueue.lastIndex))
            else -> _state.value = _state.value.copy(queueSize = newQueue.size)
        }
    }

    fun setQuality(level: String) {
        Settings.quality = level
        // 缓存里存的是旧档位的地址，不清掉切换音质等于没切
        resolver.clear()
        // 立刻用新音质重放当前这首
        val track = _state.value.track ?: return
        val index = _state.value.index
        if (index in queue.indices) playAt(index)
    }

    /**
     * 必须连一个 MediaController：Media3 只在「有控制器连着」时才给 MediaSessionService 发媒体通知。
     * 只把 ExoPlayer 塞进 Service 是不会出通知的（踩过一次）。
     */
    private fun connectController(context: Context) {
        if (controllerFuture != null) return
        val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
        val future = MediaController.Builder(context, token).buildAsync()
        controllerFuture = future
        future.addListener(
            {
                runCatching { future.get() }
                    .onSuccess { android.util.Log.d("mMusic", "media controller connected") }
                    .onFailure { android.util.Log.w("mMusic", "controller connect failed: ${it.message}") }
            },
            androidx.core.content.ContextCompat.getMainExecutor(context),
        )
    }

    /** 锁屏后 CPU 别睡，否则切歌那一刻协程跑不起来 */
    private fun acquireWakeLock() {
        if (wakeLock?.isHeld == true) return
        val ctx = appContext ?: return
        val pm = ctx.getSystemService(android.content.Context.POWER_SERVICE) as? android.os.PowerManager ?: return
        runCatching {
            wakeLock = pm.newWakeLock(android.os.PowerManager.PARTIAL_WAKE_LOCK, "mMusic:playback").apply {
                setReferenceCounted(false)
                acquire(6 * 60 * 60 * 1000L)
            }
        }
    }

    private fun releaseWakeLock() {
        runCatching { wakeLock?.let { if (it.isHeld) it.release() } }
        wakeLock = null
    }

    /** 拉起前台服务，保证退到后台后不被系统回收、通知栏常驻 */
    private fun ensureServiceRunning() {
        val context = appContext ?: return
        runCatching {
            // 用 startService 而不是 startForegroundService：前台由 MediaSessionService 在开始播放时自己切换，
            // 用 startForegroundService 反而会被 5 秒内必须先 startForeground 的规则告死。
            context.startService(Intent(context, PlaybackService::class.java))
            android.util.Log.d("mMusic", "PlaybackService start requested")
        }.onFailure {
            android.util.Log.w("mMusic", "start PlaybackService failed: ${it.message}")
        }
    }

    /** 播 MV / 视频前先把音乐停掉，避免音视频同时出声 */
    /** 评论语音结束后恢复主播放器（音频/视频都适用） */
    fun resumeAfterVoice() {
        val p = player ?: return
        acquireWakeLock()
        pendingAutoPlay = true
        if (!p.isPlaying) p.play()
    }

    /** R-478：底部 tab 切换统一暂停当前音频；与 pauseForVideo 同一动作，入口语义更明确。 */
    fun pauseForTabSwitch() = pauseForVideo()

    fun pauseForVideo() {
        val p = player ?: return
        // R-583：缓冲态 playWhenReady=true 但 isPlaying=false 时也必须暂停，否则进入视频后音频还会起播。
        if (p.playWhenReady || p.isPlaying) {
            p.playWhenReady = false
            p.pause()
            releaseWakeLock()
            _state.value = _state.value.copy(isPlaying = false)
        }
    }

    /**
     * R-583：Z家视频启动前，若当前是 Z家直链音频，彻底停掉它；
     * 其他来源音乐保持影视播放器原有的暂停语义。
     */
    fun stopDirectAudioForVideo() {
        val current = _state.value.track
        if (current?.isDirect != true) {
            pauseForVideo()
            return
        }
        saveZJiaHistoryNow(force = true)
        val p = player ?: return
        audioJob?.cancel()
        audioJob = null
        prefetchJob?.cancel()
        prefetchJob = null
        p.playWhenReady = false
        p.pause()
        p.stop()
        p.clearMediaItems()
        queue = emptyList()
        _queue.value = emptyList()
        pendingAutoPlay = false
        enqueuedStart = -1
        enqueuedEnd = -1
        _state.value = _state.value.copy(
            track = null,
            isPlaying = false,
            queueSize = 0,
            index = 0,
            playingUrl = null,
        )
        releaseWakeLock()
        android.util.Log.d("mMusic", "ZJiaSwitch: stopped direct audio before video")
    }

    /** 共享错误条上的「重试」：当前歌曲/当前 MV 重新起播（R-430） */
    fun retryCurrent() {
        if (player == null) return
        if (videoMode) {
            playVideoAt(_videoIndex.value)
            return
        }
        val idx = _state.value.index
        retryCount = 0
        _state.value = _state.value.copy(error = null)
        if (idx in queue.indices) playAt(idx)
    }

    fun togglePlayPause() {
        val p = player ?: return
        if (p.isPlaying) {
            pendingAutoPlay = false
            p.pause()
            releaseWakeLock()
            saveListenHistoryPosition()
            saveLocalResumePosition()
        } else {
            acquireWakeLock()
            pendingAutoPlay = true
            snapshotEnabled = true
            // 影视播放会释放音乐 Service/Session；从暂停恢复时必须重建，否则锁屏没有 Session
            ensureServiceRunning()
            if (p.mediaItemCount > 0) p.play()
        }
    }

    fun next() {
        if (videoMode) {
            if (_videoIndex.value < videoQueue.lastIndex) playVideoAt(_videoIndex.value + 1)
            return
        }
        val p = player
        if (localMode) {
            // 本地队列是用 setMediaItems 一次性灌进 ExoPlayer 的，
            // 切歌必须用它的 index 导航，不能重建单条 MediaItem（否则列表就没了）
            if (p == null || p.mediaItemCount == 0) return
            if (p.hasNextMediaItem()) {
                p.seekToNextMediaItem()
            } else {
                p.seekTo(0, 0)
            }
            p.play()
            return
        }
        if (queue.isEmpty()) return
        if (listenMode && _state.value.index >= queue.lastIndex) {
            if (listenLoadMore != null) {
                pendingListenNext = true
                if (!listenLoadRunning) loadMoreListenQueue(_state.value.index)
            }
            return
        }
        val expectedCount = (enqueuedEnd - enqueuedStart + 1).coerceAtLeast(1)
        if (windowAligned(expectedCount) && p != null && p.hasNextMediaItem()) {
            p.seekToNextMediaItem()
            p.play()
        } else {
            // 窗口没对齐（快速连点/补队列丢过）就重建，别拿错位的 index 去 seek（R-261）
            playAt((_state.value.index + 1) % queue.size)
        }
    }

    /** 下一首播放：插到当前曲目后面 */
    private var localQueue: List<LocalItem> = emptyList()

    /** 把整个本地目录当成播放队列 */
    /** 本地文件条目；songId > 0 时可以用接口补封面/歌词/评论 */
    data class LocalItem(
        val uri: android.net.Uri,
        val title: String,
        val artist: String,
        val songId: Long = 0,
        val isVideo: Boolean = false,
        /** 视频封面临时地址（按 id 查网易补全；离线时为 null，用默认封面） */
        val coverUrl: String? = null,
        /** R-483：本地文件来源；听书 `_xm_` 文件回写时走喜马拉雅接口，音乐走网易 */
        val source: String = Track.SOURCE_NETEASE,
        /** R-510/R-511：视频文件名里的网易 id（数字 MV id 或 32 位 hex vid）；音频为 null */
        val videoId: String? = null,
        /** FG-02：本地时长，供最近播放展示；未知为 0 */
        val durationMs: Long = 0,
    )

    fun playLocalQueue(
        items: List<LocalItem>,
        index: Int,
        autoPlay: Boolean = true,
        resumeKey: String? = null,
        /** 从 MV 返回本地播放时，恢复到原进度（R-262） */
        startPositionMs: Long = 0L,
        /** true = 用户显式「播放全部」（连续播放关闭也连续） */
        explicitContinuous: Boolean = false,
    ) {
        forceContinuous = explicitContinuous
        refreshContinuousMode()
        if (listenMode) saveListenHistoryPosition()
        listenMode = false
        listenLoadMore = null
        listenLoadJob?.cancel()
        listenLoadJob = null
        listenLoadRunning = false
        pendingListenNext = false
        PlaybackSnapshot.clear(appContext)
        resumeContextKey = resumeKey
        if (resumeKey != null) {
            items.getOrNull(index.coerceIn(0, (items.size - 1).coerceAtLeast(0)))?.let {
                cn.mmusic.app.data.resume.ResumeRepository.saveMusic(
                    resumeKey, 0L, index, startPositionMs.coerceAtLeast(0), it.title,
                )
            }
        }
        if (items.isEmpty()) return
        localQueue = items
        localMode = true
        windowEpoch++
        prefetchJob?.cancel()
        prefetchJob = null
        enqueuedStart = -1
        enqueuedEnd = -1
        acquireWakeLock()
        ensureServiceRunning()
        val mediaItems = items.map { item ->
            val coverPath = item.coverUrl ?: appContext?.let {
                cn.mmusic.app.data.local.LocalCoverStore.cached(it, localCoverKey(item))
            }
            val meta = MediaMetadata.Builder().setTitle(item.title).setArtist(item.artist)
                .apply {
                    coverPath?.let { setArtworkUri(android.net.Uri.parse(it)) }
                    localArtworkBytes(item)?.let {
                        setArtworkData(it, androidx.media3.common.MediaMetadata.PICTURE_TYPE_FRONT_COVER)
                    }
                }
                .build()
            MediaItem.Builder().setUri(item.uri).setMediaMetadata(meta).build()
        }
        val first = items[index]
        _queue.value = items.mapIndexed { i, item -> localTrack(item, i) }
        val firstCover = first.coverUrl ?: appContext?.let {
            cn.mmusic.app.data.local.LocalCoverStore.cached(it, localCoverKey(first))
        }
        _state.value = _state.value.copy(
            playingUrl = null,
            track = localTrack(first, index).let { t ->
                // R-206/R-510：下载视频按 id 查到的封面或本地封面缓存，供播放页/小播放条/锁屏使用
                if (firstCover != null) t.copy(al = cn.mmusic.app.data.model.AlbumRef(picUrl = firstCover)) else t
            },
            index = index,
            queueSize = items.size,
            loading = false,
            error = null,
            isVideo = first.isVideo,
        )
        _positionMs.value = startPositionMs.coerceAtLeast(0)
        player?.apply {
            setMediaItems(mediaItems, index, startPositionMs.coerceAtLeast(0))
            prepare()
            if (autoPlay) play()
        }
        _state.value = _state.value.copy(isPlaying = autoPlay)
        loadLocalQueueTags()
        enrichLocalFromTags(
            first,
            if (first.songId > 0) first.songId else -(index + 1).toLong(),
        )
    }

    private fun localTrack(item: LocalItem, index: Int): Track = Track(
        id = if (item.songId > 0) item.songId else -(index + 1).toLong(),
        name = item.title,
        ar = if (item.artist.isBlank()) emptyList() else listOf(cn.mmusic.app.data.model.ArtistRef(name = item.artist)),
        al = item.coverUrl?.let { cn.mmusic.app.data.model.AlbumRef(picUrl = it) },
        dt = item.durationMs,
        localUri = item.uri.toString(),
        source = item.source,
        localVideo = item.isVideo,
        localVideoId = item.videoId,
    )

    private fun playLocalAt(index: Int) {
        val item = localQueue.getOrNull(index) ?: return
        val track = localTrack(item, index)
        _queue.value = localQueue.mapIndexed { i, item -> localTrack(item, i) }
        _state.value = _state.value.copy(
            track = track,
            index = index,
            queueSize = localQueue.size,
            loading = true,
            error = null,
            isVideo = item.isVideo,
        )
        ensureServiceRunning()
        val localMeta = MediaMetadata.Builder().setTitle(item.title).setArtist(item.artist)
            .apply {
                localArtworkBytes(item)?.let {
                    setArtworkData(it, androidx.media3.common.MediaMetadata.PICTURE_TYPE_FRONT_COVER)
                }
            }
            .build()
        val mediaItem = MediaItem.Builder()
            .setUri(item.uri)
            .setMediaMetadata(localMeta)
            .build()
        player?.apply {
            setMediaItem(mediaItem)
            prepare()
            play()
        }
        _state.value = _state.value.copy(loading = false)
        recordHistory(track)
        loadLocalQueueTags()
        enrichLocalFromTags(item, if (item.songId > 0) item.songId else -(index + 1).toLong())
    }

    /** 播放本地文件（下载后 / 系统媒体库里的音频） */
    fun playLocal(uri: android.net.Uri, title: String, artist: String) {
        if (listenMode) saveListenHistoryPosition()
        PlaybackSnapshot.clear(appContext)
        localMode = false
        listenMode = false
        listenLoadMore = null
        listenLoadJob?.cancel()
        listenLoadJob = null
        listenLoadRunning = false
        pendingListenNext = false
        if (_state.value.localLyrics != null) {
            _state.value = _state.value.copy(localLyrics = null)
        }
        localQueue = emptyList()
        val track = Track(
            id = -1,
            name = title,
            ar = if (artist.isBlank()) emptyList() else listOf(cn.mmusic.app.data.model.ArtistRef(name = artist)),
            al = null,
            localUri = uri.toString(),
        )
        _state.value = _state.value.copy(track = track, loading = true, error = null)
        ensureServiceRunning()
        val item = MediaItem.Builder()
            .setUri(uri)
            .setMediaMetadata(
                MediaMetadata.Builder().setTitle(title).setArtist(artist).build(),
            )
            .build()
        player?.apply {
            setMediaItem(item)
            prepare()
            play()
        }
        recordHistory(track)
    }

    fun insertNext(track: Track) {
        val newQueue = queue.toMutableList()
        val at = (_state.value.index + 1).coerceAtMost(newQueue.size)
        newQueue.add(at, track)
        queue = newQueue
        _queue.value = newQueue
        _state.value = _state.value.copy(queueSize = newQueue.size)
        // 光改列表没用：真正在放的是播放器的 playlist，得把它也插进去
        val p = player ?: return
        if (localMode || videoMode || enqueuedStart < 0) return
        val epoch = windowEpoch
        val expectedEnd = enqueuedEnd
        val expectedCount = expectedEnd - enqueuedStart + 1
        scope.launch {
            val resolved = resolveWithRetry(track) ?: return@launch
            // R-261：解析期间窗口被重建/又补过队列，就别再插了，否则 index 对应关系会错
            if (windowEpoch != epoch || localMode || enqueuedEnd != expectedEnd ||
                p.mediaItemCount != expectedCount
            ) {
                android.util.Log.w("mMusic", "insertNext 丢弃（窗口已变化）")
                return@launch
            }
            val insertAt = p.currentMediaItemIndex + 1
            if (insertAt in 0..p.mediaItemCount) {
                p.addMediaItem(insertAt, buildItem(track, resolved.first))
                enqueuedEnd += 1
            }
        }
    }

    /** 批量「下一首播放」：保持选中顺序整段插到当前曲目后面 */
    fun insertNextAll(tracks: List<Track>) {
        if (tracks.isEmpty()) return
        val newQueue = queue.toMutableList()
        val at = (_state.value.index + 1).coerceAtMost(newQueue.size)
        newQueue.addAll(at, tracks)
        queue = newQueue
        _queue.value = newQueue
        _state.value = _state.value.copy(queueSize = newQueue.size)
        val p = player ?: return
        if (localMode || videoMode || enqueuedStart < 0) return
        val epoch = windowEpoch
        val expectedEnd = enqueuedEnd
        val expectedCount = expectedEnd - enqueuedStart + 1
        scope.launch {
            var index = p.currentMediaItemIndex + 1
            for (t in tracks) {
                val resolved = resolveWithRetry(t) ?: continue
                if (windowEpoch != epoch || localMode || enqueuedEnd != expectedEnd ||
                    p.mediaItemCount != expectedCount
                ) {
                    android.util.Log.w("mMusic", "insertNextAll 丢弃（窗口已变化）")
                    return@launch
                }
                if (index in 0..p.mediaItemCount) {
                    p.addMediaItem(index, buildItem(t, resolved.first))
                    enqueuedEnd += 1
                    index += 1
                }
            }
        }
    }

    fun jumpTo(index: Int) {
        if (localMode) {
            val p = player ?: return
            if (index !in 0 until p.mediaItemCount) return
            p.seekTo(index, 0)
            p.play()
            // 立刻把 UI 切过去，不用等 onMediaItemTransition
            localQueue.getOrNull(index)?.let { item ->
                _state.value = _state.value.copy(
                    track = Track(
                        id = if (item.songId > 0) item.songId else -(index + 1).toLong(),
                        name = item.title,
                        al = item.coverUrl?.let { cn.mmusic.app.data.model.AlbumRef(picUrl = it) },
                    ),
                    index = index,
                    isPlaying = true,
                )
            }
            return
        }
        if (!localMode && enqueuedStart >= 0 && index in enqueuedStart..enqueuedEnd) {
            val expectedCount = (enqueuedEnd - enqueuedStart + 1).coerceAtLeast(1)
            val p = player
            if (p != null && windowAligned(expectedCount) &&
                p.getMediaItemAt(index - enqueuedStart).mediaId == queue[index].id.toString()
            ) {
                p.seekTo(index - enqueuedStart, 0)
                p.play()
                return
            }
            android.util.Log.w("mMusic", "jumpTo 窗口错位，重建: index=$index")
        }
        playAt(index)
    }

    /** 把播放器的视频画面输出绑定到界面上的 SurfaceView（本地视频用） */
    fun bindVideoSurface(view: android.view.SurfaceView?) {
        runCatching { player?.setVideoSurfaceView(view) }
    }

    fun toggleRepeatMode() {
        // 播放器队列模式下的单曲循环交给 ExoPlayer，切歌由它自己处理
        runCatching {
            player?.repeatMode = if (_state.value.repeatOne) {
                androidx.media3.common.Player.REPEAT_MODE_OFF
            } else {
                androidx.media3.common.Player.REPEAT_MODE_ONE
            }
        }
        _state.value = _state.value.copy(repeatOne = !_state.value.repeatOne)
    }

    fun previous() {
        if (videoMode) {
            if (_videoIndex.value > 0) playVideoAt(_videoIndex.value - 1)
            return
        }
        val p = player
        if (localMode) {
            if (p == null || p.mediaItemCount == 0) return
            // 「上一首」就是切上一首，不做"先回开头"的二次语义，避免用户以为按钮没反应
            if (p.hasPreviousMediaItem()) {
                p.seekToPreviousMediaItem()
            } else {
                p.seekTo(p.mediaItemCount - 1, 0)
            }
            p.play()
            return
        }
        if (queue.isEmpty()) return
        val expectedCount = (enqueuedEnd - enqueuedStart + 1).coerceAtLeast(1)
        if (windowAligned(expectedCount) && p != null) {
            if (p.hasPreviousMediaItem()) {
                p.seekToPreviousMediaItem()
            } else {
                p.seekTo(p.mediaItemCount - 1, 0)
            }
            p.play()
            return
        }
        val index = if (_state.value.index - 1 < 0) queue.lastIndex else _state.value.index - 1
        playAt(index)
    }

    /** 清除缓存时调用：停掉快照写入并删除快照，直到下次显式播放。 */
    fun clearSnapshotCache(context: android.content.Context) {
        snapshotEnabled = false
        PlaybackSnapshot.clear(context)
    }

    fun clearUrlCache() = resolver.clear()

    fun seekTo(positionMs: Long) {
        player?.seekTo(positionMs.coerceAtLeast(0))
        _positionMs.value = positionMs
        saveSnapshotPosition()
        saveLocalResumePosition()
    }
}

@kotlinx.serialization.Serializable
private data class SongDetailEnvelope(
    val code: Int = 0,
    val songs: List<Track> = emptyList(),
)
