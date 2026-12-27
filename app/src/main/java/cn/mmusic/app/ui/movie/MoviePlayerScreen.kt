package cn.mmusic.app.ui.movie

import cn.mmusic.app.data.telemetry.CrashReporting
import cn.mmusic.app.ui.components.SkinIcon

import cn.mmusic.app.ui.theme.LocalElderMode

import android.app.Activity
import android.content.Context
import android.net.Uri
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.os.Handler
import android.view.WindowManager
import android.os.Looper
import android.os.SystemClock
import android.view.ViewGroup
import androidx.activity.compose.BackHandler
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.FormatListNumbered
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.media3.common.MediaMetadata
import androidx.media3.session.MediaSession
import cn.mmusic.app.player.Playback
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.PlayerView
import cn.mmusic.app.data.movie.MovieDetail
import cn.mmusic.app.data.movie.MovieItem
import cn.mmusic.app.data.movie.MovieRepository
import cn.mmusic.app.data.movie.MovieSource
import cn.mmusic.app.data.movie.MovieEpisode
import cn.mmusic.app.data.movie.DanmakuMessage
import cn.mmusic.app.data.movie.DanmakuStore
import cn.mmusic.app.data.movie.MovieFavoriteStore
import cn.mmusic.app.data.movie.DanmakuPage
import cn.mmusic.app.data.movie.DanmakuRepository
import cn.mmusic.app.data.chapters.ChapterRepository
import cn.mmusic.app.data.chapters.MediaChapter
import cn.mmusic.app.ui.components.ChapterSheet
import cn.mmusic.app.ui.player.ThinSeekBar
import cn.mmusic.app.ui.player.PlaybackErrorBar
import cn.mmusic.app.ui.player.SpeedDialog
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToLong


/** R-513：影视海报下载（豆瓣需要 Referer/UA），供锁屏 MediaSession 内嵌 artworkData。 */
private fun fetchMoviePosterBytes(url: String): ByteArray? {
    val fixed = url.takeIf { it.isNotBlank() }?.replaceFirst("http://", "https://") ?: return null
    return runCatching {
        val req = okhttp3.Request.Builder()
            .url(fixed)
            .header("User-Agent", "Mozilla/5.0 (Linux; Android 13) mMusic")
            .header("Referer", "https://movie.douban.com/")
            .build()
        cn.mmusic.app.data.api.Http.client.newCall(req).execute().use { r ->
            if (!r.isSuccessful) return@runCatching null
            val raw = r.body?.bytes() ?: return@runCatching null
            cn.mmusic.app.data.local.CoverUtil.compress(raw)
        }
    }.getOrNull()
}

/** R-423 + R-438：播放中长按进入全屏的按住时长（用户 2026-12-16 要求 1.5 秒，原 3 秒；系统默认约 0.5 秒） */
private const val FULLSCREEN_LONG_PRESS_MS = 1500L

private data class ActorEntry(val name: String, val works: List<MovieItem>, val pic: String)

private fun Context.findActivity(): Activity? {
    var c = this
    while (c is ContextWrapper) {
        if (c is Activity) return c
        c = c.baseContext
    }
    return null
}

@OptIn(ExperimentalMaterial3Api::class)
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
fun MoviePlayerScreen(
    item: MovieItem,
    onBack: () -> Unit,
    onOpenPlayer: (MovieItem) -> Unit,
    onOpenActor: (String) -> Unit = {},
    onOpenComments: () -> Unit = {},
    /** R-581：Z家直链视频模式，传入当前目录队列；为空时保持原影视行为。 */
    zjia: cn.mmusic.app.data.zjia.ZJiaMovieSeed? = null,
    /** R-581：Z家评论按当前集完整直链打开。 */
    onOpenCommentsFor: ((String) -> Unit)? = null,
    startEpisode: Int = 0,
    startPositionMs: Long = -1L,
    minimized: Boolean = false,
    onMinimize: () -> Unit = {},
    // 影视 tab 是否是当前 tab：不是的时候释放影视 MediaSession，把锁屏/媒体键还给音乐
    tabActive: Boolean = true,
) {
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val repo = remember { MovieRepository() }
    val danmakuRepo = remember { DanmakuRepository(context) }
    val zjDanmakuRepo = remember { cn.mmusic.app.data.zjia.ZJiaDanmakuApi(context) }
    val scope = rememberCoroutineScope()
    val playerToken = remember { Any() }
    val exo = remember { VideoSession.ensure(context, playerToken) }
    // R-430：共享倍速（影视播放器单独应用）
    val speed by cn.mmusic.app.playback.PlaybackSpeed.speed.collectAsState()
    var showSpeedDialog by remember { mutableStateOf(false) }

    // 阶段 6b：单会话 + 归属切换。影视播放时由 PlaybackService 的 MediaSession 指向影视播放器
    // （音频暂停但不再销毁会话）；切走影视 tab / 关闭播放页 → 让出会话（回到音频或停服务）。
    // R-509：暂停后锁屏/后台，PlaybackService 可能被系统回收；回到前台时必须重新 claim，
    // 否则会话/通知丢失，用户点播放也可能仍处于无会话状态。
    val lifecycle = androidx.compose.ui.platform.LocalLifecycleOwner.current.lifecycle
    DisposableEffect(exo, tabActive, lifecycle) {
        val resumeObserver = object : LifecycleEventObserver {
            override fun onStateChanged(source: LifecycleOwner, event: Lifecycle.Event) {
                if (event == Lifecycle.Event.ON_RESUME && tabActive) {
                    runCatching {
                        cn.mmusic.app.player.PlaybackService.claimVideo(context, exo)
                    }
                }
            }
        }
        if (tabActive) {
            Playback.pauseForVideo()
            cn.mmusic.app.player.PlaybackService.claimVideo(context, exo)
            lifecycle.addObserver(resumeObserver)
        }
        onDispose {
            if (tabActive) lifecycle.removeObserver(resumeObserver)
            cn.mmusic.app.player.PlaybackService.releaseVideo(context, exo)
        }
    }

    LaunchedEffect(Unit) {
        cn.mmusic.app.playback.PlaybackSpeed.init(context)
    }
    LaunchedEffect(exo, speed) {
        runCatching { exo.setPlaybackSpeed(speed) }
    }

    // R-417 + R-423：影视「播完自动下一集」跟「连续播放」；关闭时每集播完停在结尾。
    // 订阅配置状态：设置页改开关（含小窗播放中）立刻生效，不用重开播放器/重启 App。
    val appState by cn.mmusic.app.data.config.AppConfig.state.collectAsState()
    val continuousNow = appState.resolved.defaults.continuousPlayback
    LaunchedEffect(exo, continuousNow) {
        runCatching { exo.pauseAtEndOfMediaItems = cn.mmusic.app.playback.ContinuousPolicy.pauseAtEnd(continuousNow) }
    }

    var detail by remember { mutableStateOf<MovieDetail?>(null) }
    var sourceIndex by remember { mutableStateOf(0) }
    var episodeIndex by remember { mutableStateOf(0) }
    // R-584：队列重建后触发当前项海报更新，避免在 playSource 里给每一集塞 artworkData。
    var mediaQueueRevision by remember { mutableStateOf(0) }
    var expanded by remember { mutableStateOf(false) }
    var fullscreen by remember { mutableStateOf(false) }
    // 阶段 8：自动重试/换源计数 + 错误动作 + 自动换源提示
    var retryCount by remember { mutableStateOf(0) }
    var sourceSwitches by remember { mutableStateOf(0) }
    var errorAction by remember { mutableStateOf("重试") }
    var autoNote by remember { mutableStateOf<String?>(null) }

    val density = androidx.compose.ui.platform.LocalDensity.current
    // R-435：按片 id 重置滚动位置。之前 rememberLazyListState 是 saveable 的，
    // 换片/重新打开时会沿用上一部影片（甚至上次进程）的滚动位置，新片停在「相关演员」，
    // 这既影响用户（看不到选集/简介），也让 verify_data 从页面中部开始收集、抓不到上面的简介。
    val listState = remember(item.id) { androidx.compose.foundation.lazy.LazyListState() }
    val haptics = androidx.compose.ui.platform.LocalHapticFeedback.current
    // R-424：页面内容区下拉小窗的手势/回弹参数（阈值比视频区的 80dp 更长）
    val pullThresholdPx = with(density) { 140.dp.toPx() }
    val maxPullPx = with(density) { 200.dp.toPx() }
    var pullOffset by remember { mutableStateOf(0f) }
    // 画面由 AppRoot 顶层的唯一 Surface 渲染；这里只上报 16:9 占位框的位置，
    // 最小化/全屏都只是这个矩形在变，页面自己的播放状态不动。
    var holeRect by remember { mutableStateOf(Rect.Zero) }
    LaunchedEffect(holeRect, fullscreen, minimized) {
        if (minimized || holeRect.width <= 0f || holeRect.height <= 0f) return@LaunchedEffect
        if (fullscreen) VideoLayoutState.showFullscreen(holeRect) else VideoLayoutState.showPage(holeRect)
    }
    DisposableEffect(Unit) {
        onDispose { VideoLayoutState.hide() }
    }

    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var isPlaying by remember { mutableStateOf(false) }
    // R-509：用户真正暂停的起始时间（用于久置后刷新可能过期的播放地址）
    var lastPausedAt by remember { mutableStateOf(0L) }
    var positionMs by remember { mutableStateOf(0L) }
    var durationMs by remember { mutableStateOf(0L) }
    var sliderDragging by remember { mutableStateOf(false) }
    var sliderValue by remember { mutableStateOf(0f) }
    var related by remember { mutableStateOf<List<MovieItem>>(emptyList()) }
    var actors by remember { mutableStateOf<List<ActorEntry>>(emptyList()) }
    var selectedActor by remember { mutableStateOf<ActorEntry?>(null) }
    var introDoneFor by remember { mutableStateOf(-1) }
    var danmakuEnabled by remember { mutableStateOf(true) }
    var danmakuText by remember { mutableStateOf("") }
    var danmakuList by remember { mutableStateOf<List<DanmakuMessage>>(emptyList()) }
    var danmakuPosition by remember { mutableStateOf(0L) }
    var danmakuSending by remember { mutableStateOf(false) }
    var danmakuDeletingId by remember { mutableStateOf<Long?>(null) }
    var danmakuById by remember { mutableStateOf<Map<Long, DanmakuMessage>>(emptyMap()) }
    var danmakuVersion by remember { mutableStateOf(0L) }
    var danmakuCenter by remember { mutableStateOf(-1L) }
    var danmakuLoadingWindow by remember { mutableStateOf(false) }
    var showDanmakuPanel by remember { mutableStateOf(false) }
    // R-601：「我的弹幕」= 整集我发出的弹幕（不是当前 ±30s 窗口内）。
    var myDanmakuAll by remember { mutableStateOf<List<DanmakuMessage>>(emptyList()) }
    var myDanmakuLoading by remember { mutableStateOf(false) }
    // R-599：Z家直链视频补章节入口（复用公共 ChapterSheet + ChapterRepository；普通 Maccms 影视不加载）。
    var chapters by remember { mutableStateOf<List<MediaChapter>>(emptyList()) }
    var showChapters by remember { mutableStateOf(false) }
    val danmakuSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val danmakuFocus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(showDanmakuPanel) {
        if (showDanmakuPanel) {
            delay(220)
            danmakuFocus.requestFocus()
            keyboard?.show()
        }
    }
    // R-599：Z家直链视频当前集的内嵌章节；换集/换源重新探测，切集时关闭章节列表。
    val currentChapterUrl = detail?.sources?.getOrNull(sourceIndex)?.episodes?.getOrNull(episodeIndex)?.url
    LaunchedEffect(currentChapterUrl, zjia != null) {
        showChapters = false
        chapters = emptyList()
        if (zjia != null && !currentChapterUrl.isNullOrBlank()) {
            chapters = runCatching { ChapterRepository.load(currentChapterUrl) }.getOrDefault(emptyList())
        }
    }
    var synopsisExpanded by remember { mutableStateOf(false) }
    var episodeAscending by remember { mutableStateOf(true) }
    var favorite by remember {
        mutableStateOf(if (zjia == null) MovieFavoriteStore.isFavorite(context, item.id) else false)
    }
    val zjFavorites by cn.mmusic.app.data.zjia.ZJiaFavoriteStore.favorites.collectAsState()
    val zjFavoriteItem = zjia?.items?.getOrNull(episodeIndex)
    val zjFavoriteUrl = zjFavoriteItem?.directUrl.orEmpty()
    val favoriteShown = if (zjia == null) favorite else
        zjFavorites.any { it.isVideo && it.url == zjFavoriteUrl }
    LaunchedEffect(Unit) { cn.mmusic.app.data.zjia.ZJiaFavoriteStore.init(context) }
    val directDetail = remember(zjia, item.id) {
        zjia?.let { seed ->
            val episodes = seed.items.mapNotNull { mv ->
                val url = mv.directUrl?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                MovieEpisode(name = mv.name.ifBlank { "未命名视频" }, url = url)
            }
            MovieDetail(
                id = item.id,
                name = item.name,
                pic = item.pic,
                sources = if (episodes.isEmpty()) emptyList() else listOf(MovieSource("Z家", episodes)),
            )
        }
    }
    // [上次保存位置, 上次保存时间, 上次保存的时长]
    val directSaveMark = remember { longArrayOf(-1L, 0L, 0L) }
    fun saveDirectProgress(force: Boolean = false) {
        val seed = zjia ?: return
        val item = seed.items.getOrNull(episodeIndex) ?: return
        val pos = exo.currentPosition.coerceAtLeast(0L)
        val now = SystemClock.elapsedRealtime()
        val dur = exo.duration.takeIf { it > 0L } ?: 0L
        if (!force && now - directSaveMark[1] < 5000L && abs(pos - directSaveMark[0]) < 5000L && dur <= directSaveMark[2]) return
        val entry = cn.mmusic.app.data.zjia.ZJiaHistoryEntry.fromVideo(
            item,
            pos,
            dur,
        ) ?: return
        cn.mmusic.app.data.resume.ResumeRepository.saveZJiaHistory(context, entry)
        directSaveMark[0] = pos
        directSaveMark[1] = now
        directSaveMark[2] = dur
    }

    // 从历史/继续观看进入时传入的 MovieItem 只有 id/name/pic/typeId；
    // 详情 API 返回后再用完整字段补齐简介、演员、年份等呈现项。
    val shownItem = remember(item, detail) {
        detail?.let {
            MovieItem(
                id = it.id, name = it.name, pic = it.pic,
                year = it.year, area = it.area, remarks = it.remarks,
                actor = it.actor, clazz = it.clazz, blurb = it.blurb,
                serial = item.serial, typeId = if (it.typeId > 0) it.typeId else item.typeId,
            )
        } ?: item
    }

    // R-591：普通影视走影视收藏，Z家直链视频走 Z家本机收藏（不跨模块写）。
    fun toggleFavorite() {
        val now: Boolean = if (zjia != null) {
            val current = zjia.items.getOrNull(episodeIndex) ?: return
            val entry = cn.mmusic.app.data.zjia.ZJiaFavoriteEntry.fromVideo(current) ?: return
            cn.mmusic.app.data.zjia.ZJiaFavoriteStore.toggle(context, entry)
        } else {
            val added = MovieFavoriteStore.toggle(context, shownItem)
            favorite = added
            added
        }
        android.widget.Toast.makeText(
            context,
            if (now) "已收藏" else "已取消收藏",
            android.widget.Toast.LENGTH_SHORT,
        ).show()
    }
    // R-513：影视锁屏/通知封面。豆瓣等海报需要 Referer，系统 MediaSession 不能带着取；
    // 这里先以同一套请求头下载成 artworkData，锁屏显示电影海报而不是默认图标。
    var posterData by remember(item.id) { mutableStateOf<ByteArray?>(null) }
    // R-585：竖屏视频按画面比例放大页面播放区，避免塞在固定 16:9 里只剩一条。
    var videoRatio by remember { mutableStateOf(16f / 9f) }
    var controlsVisible by remember { mutableStateOf(true) }
    var skipDialogOpen by remember { mutableStateOf(false) }
    var seeking by remember { mutableStateOf(false) }
    var seekTargetMs by remember { mutableStateOf(0L) }
    var seekDeltaMs by remember { mutableStateOf(0L) }
    var wasPlayingBeforeSeek by remember { mutableStateOf(false) }

    suspend fun mergeDanmaku(page: DanmakuPage) {
        if (danmakuVersion != 0L && page.version != danmakuVersion) {
            danmakuById = emptyMap()
        }
        danmakuVersion = page.version
        val map = danmakuById.toMutableMap()
        page.messages.forEach { map[it.id] = it }
        danmakuById = map
        danmakuList = map.values.sortedBy { it.timeMs }
    }

    suspend fun loadDanmakuWindow(episode: Int, center: Long, force: Boolean = false) {
        if (danmakuLoadingWindow && !force) return
        danmakuLoadingWindow = true
        val from = (center - 30_000L).coerceAtLeast(0L)
        val to = center + 60_000L
        val zjUrl = zjia?.items?.getOrNull(episode)?.directUrl?.takeIf { it.isNotBlank() }
        val page = if (zjUrl != null) {
            zjDanmakuRepo.load(
                cn.mmusic.app.data.zjia.ZJiaCommentKey.of(zjUrl),
                fromMs = from,
                toMs = to,
            )
        } else {
            danmakuRepo.load(item.id, episode, fromMs = from, toMs = to)
        }
        if (page == null) {
            if (danmakuById.isEmpty()) {
                danmakuList = if (zjUrl != null) {
                    DanmakuStore.load(context, cn.mmusic.app.data.zjia.ZJiaMediaRules.stableId(zjUrl), 0)
                } else {
                    DanmakuStore.load(context, item.id, episode)
                }
            }
            danmakuLoadingWindow = false
            return
        }
        mergeDanmaku(page)
        danmakuCenter = center
        danmakuLoadingWindow = false
    }

    suspend fun loadDanmakuNew(episode: Int) {
        val after = danmakuById.keys.maxOrNull() ?: 0L
        val zjUrl = zjia?.items?.getOrNull(episode)?.directUrl?.takeIf { it.isNotBlank() }
        val page = if (zjUrl != null) {
            zjDanmakuRepo.load(cn.mmusic.app.data.zjia.ZJiaCommentKey.of(zjUrl), afterId = after)
        } else {
            danmakuRepo.load(item.id, episode, afterId = after)
        }
        if (page != null) mergeDanmaku(page)
    }

    /** R-601：拉整集弹幕（按 after_id 翻完 limit=200 的页），筛出我发的弹幕。 */
    suspend fun loadMyDanmaku(episode: Int) {
        myDanmakuLoading = true
        val all = mutableListOf<DanmakuMessage>()
        var after = 0L
        try {
            while (true) {
                val page = if (zjia != null) {
                    val zjUrl = zjia.items.getOrNull(episode)?.directUrl
                        ?.takeIf { it.isNotBlank() } ?: break
                    zjDanmakuRepo.load(
                        cn.mmusic.app.data.zjia.ZJiaCommentKey.of(zjUrl),
                        afterId = after,
                        limit = 200,
                    )
                } else {
                    danmakuRepo.load(item.id, episode, afterId = after, limit = 200)
                } ?: break
                all += page.messages
                val next = cn.mmusic.app.data.movie.nextDanmakuCursor(
                    page.messages.size,
                    page.messages.maxOfOrNull { it.id } ?: 0L,
                    after,
                ) ?: break
                after = next
            }
            myDanmakuAll = cn.mmusic.app.data.movie.ownDanmakuOf(all)
        } finally {
            myDanmakuLoading = false
        }
    }

    LaunchedEffect(showDanmakuPanel, episodeIndex) {
        if (showDanmakuPanel) loadMyDanmaku(episodeIndex) else myDanmakuAll = emptyList()
    }

    fun ordered(src: MovieSource) = if (episodeAscending) src.episodes else src.episodes.reversed()

    fun nextEpisodeIndex(src: MovieSource): Int? {
        val order = ordered(src)
        val cur = src.episodes.getOrNull(episodeIndex) ?: return null
        val pos = order.indexOf(cur)
        return order.getOrNull(pos + 1)?.let { src.episodes.indexOf(it) }
    }

    fun saveProgress() {
        if (zjia != null) {
            saveDirectProgress(force = true)
            return
        }
        val s = detail?.sources?.getOrNull(sourceIndex) ?: return
        if (s.episodes.isEmpty()) return
        val mediaIdx = exo.currentMediaItemIndex.coerceAtLeast(0)
        val original = ordered(s).getOrNull(mediaIdx)?.let { s.episodes.indexOf(it) } ?: mediaIdx
        cn.mmusic.app.data.resume.ResumeRepository.saveMovie(context, shownItem, sourceIndex, original, exo.currentPosition, exo.duration.coerceAtLeast(0L))
    }

    fun playSource(src: MovieSource, startIndex: Int, startPosition: Long = 0L) {
        val eps = src.episodes
        if (eps.isEmpty()) {
            error = "这一源没有可用剧集"
            loading = false
            return
        }
        val index = startIndex.coerceIn(0, eps.lastIndex)
        episodeIndex = index
        introDoneFor = -1
        loading = true
        error = null
        // 阶段 8：首帧/重缓冲指标从本次起播算起
        cn.mmusic.app.playback.PlaybackMetrics.beginPlay()
        val order = ordered(src)
        val mediaIndex = order.indexOfFirst { it === src.episodes[index] }.coerceAtLeast(0)
        runCatching {
            val items = order.map { ep ->
                val md = MediaMetadata.Builder()
                    .setTitle(shownItem.name)
                    .setArtist(ep.name)
                    .setMediaType(MediaMetadata.MEDIA_TYPE_MOVIE)
                    .apply {
                        val pic = shownItem.pic
                        if (pic.isNotBlank()) setArtworkUri(Uri.parse(pic))
                    }
                    .build()
                MediaItem.Builder()
                    .setUri(ep.url)
                    .setMediaMetadata(md)
                    .build()
            }
            exo.setMediaItems(items, mediaIndex, startPosition.coerceAtLeast(0L))
            mediaQueueRevision += 1
            exo.prepare()
            exo.playWhenReady = true
            exo.play()
            if (zjia == null) {
                cn.mmusic.app.data.resume.ResumeRepository.saveMovie(context, shownItem, sourceIndex, index, startPosition.coerceAtLeast(0L), exo.duration.coerceAtLeast(0L))
            } else {
                saveDirectProgress(force = true)
            }
        }.onFailure {
            // 不把异常原始 message 甩给用户（可能含 URI/技术词）
            error = cn.mmusic.app.playback.PlaybackFailures.MSG_UNKNOWN
        }.also { loading = false }
    }

    fun openComments() {
        if (zjia != null) {
            val url = detail?.sources?.getOrNull(sourceIndex)?.episodes?.getOrNull(episodeIndex)?.url
            if (!url.isNullOrBlank()) onOpenCommentsFor?.invoke(url)
        } else {
            onOpenComments()
        }
    }

    // R-513：海报代码下载完成后更新当前已入队的剧集 metadata（首播时 playSource 可能已先执行）。
    LaunchedEffect(item.id, shownItem.pic) {
        posterData = withContext(Dispatchers.IO) {
            fetchMoviePosterBytes(shownItem.pic)
        }
    }

    // R-584：所有影视播放（含普通 Maccms 影视）都只更新当前集海报；禁止按队列逐集 replaceMediaItem。
    // 队列重建（换集/换源）和换集后各触发一次，保证锁屏封面跟随当前集。
    LaunchedEffect(posterData, episodeIndex, mediaQueueRevision) {
        val bytes = posterData ?: return@LaunchedEffect
        runCatching {
            val i = exo.currentMediaItemIndex.coerceAtLeast(0)
            if (i < exo.mediaItemCount) {
                val mi = exo.getMediaItemAt(i)
                val md = mi.mediaMetadata.buildUpon()
                    .setArtworkData(bytes, androidx.media3.common.MediaMetadata.PICTURE_TYPE_FRONT_COVER)
                    .build()
                exo.replaceMediaItem(i, mi.buildUpon().setMediaMetadata(md).build())
            }
        }
    }

    val saveLatest by rememberUpdatedState { saveProgress() }
    val currentDetail by rememberUpdatedState(detail)
    val currentSourceIndex by rememberUpdatedState(sourceIndex)
    val currentAscending by rememberUpdatedState(episodeAscending)

    // 阶段 8：播放失败 → 重试 / 自动换源 / 放弃（人话+动作）；全部走纯策略 PlaybackPolicy
    val currentOnError by rememberUpdatedState<(androidx.media3.common.PlaybackException) -> Unit> { pe ->
        cn.mmusic.app.playback.PlaybackMetrics.onBufferingEnd()
        val failure = cn.mmusic.app.playback.PlaybackFailures.classify(pe)
        if (failure.kind == cn.mmusic.app.playback.PlaybackFailureKind.UNKNOWN) {
            CrashReporting.captureNonFatal(pe, "movie_playback_unknown", mapOf("sourceIndex" to sourceIndex.toString()))
        }
        val curDetail = currentDetail
        val curSrcIdx = currentSourceIndex
        val nextIdx = curDetail?.sources?.indices?.firstOrNull {
            it > curSrcIdx && curDetail.sources[it].episodes.isNotEmpty()
        }
        val policy = cn.mmusic.app.playback.policy.RetryPolicy.from(
            cn.mmusic.app.data.config.AppConfig.defaults,
        )
        when (val decision = cn.mmusic.app.playback.policy.PlaybackPolicy.decide(
            failure, retryCount, sourceSwitches, policy, nextIdx,
        )) {
            is cn.mmusic.app.playback.policy.PlaybackDecision.Retry -> {
                retryCount = decision.attempt
                error = null
                loading = true
                Handler(Looper.getMainLooper()).postDelayed({
                    val src = detail?.sources?.getOrNull(sourceIndex)
                    if (src != null && src.episodes.isNotEmpty()) {
                        playSource(src, episodeIndex.coerceIn(0, src.episodes.lastIndex), 0L)
                    }
                }, decision.delayMs)
            }
            is cn.mmusic.app.playback.policy.PlaybackDecision.SwitchSource -> {
                val src = curDetail?.sources?.getOrNull(decision.nextSourceIndex)
                if (src != null && src.episodes.isNotEmpty()) {
                    sourceSwitches += 1
                    retryCount = 0
                    sourceIndex = decision.nextSourceIndex
                    error = null
                    autoNote = "已自动换源：${src.name}"
                    Handler(Looper.getMainLooper()).postDelayed({ autoNote = null }, 4000)
                    playSource(src, episodeIndex.coerceIn(0, src.episodes.lastIndex), 0L)
                } else {
                    error = failure.userMessage
                    errorAction = if (failure.actionLabel == "换源") "换源" else "重试"
                }
            }
            is cn.mmusic.app.playback.policy.PlaybackDecision.GiveUp -> {
                error = failure.userMessage
                errorAction = if (failure.actionLabel == "换源") "换源" else "重试"
            }
        }
    }
    val playerListener = remember {
        object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                val src = currentDetail?.sources?.getOrNull(currentSourceIndex)
                val mediaIdx = exo.currentMediaItemIndex.coerceAtLeast(0)
                val original = if (src != null) {
                    val order = if (currentAscending) src.episodes else src.episodes.reversed()
                    order.getOrNull(mediaIdx)?.let { src.episodes.indexOf(it) } ?: mediaIdx
                } else mediaIdx
                episodeIndex = original
                introDoneFor = -1
                scope.launch { loadDanmakuWindow(original, 0L, true) }
                // R-418：片头秒数按模块存，秒数 > 0 即生效（没有全局开关）
                val skip = cn.mmusic.app.data.SkipSettings.intro(
                    context,
                    cn.mmusic.app.data.SkipModule.MOVIE,
                )
                if (skip > 0) {
                    Handler(Looper.getMainLooper()).postDelayed({
                        cn.mmusic.app.playback.SkipPolicy.introSeekTarget(exo.currentPosition, skip)?.let { exo.seekTo(it) }
                    }, 250L)
                }
            }

            override fun onVideoSizeChanged(videoSize: VideoSize) {
                if (videoSize.width > 0 && videoSize.height > 0) {
                    videoRatio = videoSize.width * videoSize.pixelWidthHeightRatio / videoSize.height
                }
            }

            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
                if (playing) {
                    lastPausedAt = 0L
                } else if (!exo.playWhenReady && exo.playbackState != Player.STATE_ENDED) {
                    if (lastPausedAt == 0L) lastPausedAt = SystemClock.elapsedRealtime()
                }
            }

            override fun onPlayerError(playbackError: androidx.media3.common.PlaybackException) {
                loading = false
                // 阶段 8：策略化处理（重试/换源/放弃）；人话由 PlaybackPolicy 决定（C-82）
                currentOnError(playbackError)
            }

            override fun onRenderedFirstFrame() {
                cn.mmusic.app.playback.PlaybackMetrics.onFirstFrame()
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                // 阶段 8：起播之后的缓冲算「重缓冲」；READY 之后重试计数清零
                when (playbackState) {
                    Player.STATE_BUFFERING -> cn.mmusic.app.playback.PlaybackMetrics.onBufferingStart()
                    Player.STATE_READY -> {
                        cn.mmusic.app.playback.PlaybackMetrics.onBufferingEnd()
                        retryCount = 0
                    }
                    Player.STATE_ENDED -> cn.mmusic.app.playback.PlaybackMetrics.onBufferingEnd()
                }
                // 自动连播（默认由 config.json / 设置页控制，D-47）
                // R-417：自动连播下一集由「连续播放」总开关决定；关闭时播完本集就停
                if (playbackState == Player.STATE_ENDED && cn.mmusic.app.playback.ContinuousPolicy.autoNextEpisode(
                        exo.hasNextMediaItem(),
                        cn.mmusic.app.data.config.AppConfig.defaults.continuousPlayback,
                    )
                ) {
                    exo.seekToNextMediaItem()
                    exo.play()
                }
            }
        }
    }

    LaunchedEffect(item.id) {
        if (zjia != null) {
            val d = directDetail
            val src = d?.sources?.firstOrNull()
            if (d == null || src == null || src.episodes.isEmpty()) {
                loading = false
                error = "没有可用播放源"
                return@LaunchedEffect
            }
            detail = d
            related = emptyList()
            actors = emptyList()
            favorite = false
            sourceIndex = 0
            val eIdx = startEpisode.coerceIn(0, src.episodes.lastIndex)
            episodeIndex = eIdx
            danmakuById = emptyMap()
            danmakuVersion = 0L
            danmakuCenter = -1L
            danmakuList = emptyList()
            playSource(src, eIdx, startPositionMs.coerceAtLeast(0L))
            return@LaunchedEffect
        }
        // 阶段 8 + R-417：换片重置自动策略；关闭「连续播放」时不自动续播
        // （从「继续观看/历史」带集数/进度显式进入时仍续播）
        retryCount = 0
        sourceSwitches = 0
        errorAction = "重试"
        autoNote = null
        val explicitContinue = startEpisode > 0 || startPositionMs >= 0L
        val hist = if (cn.mmusic.app.playback.ContinuousPolicy.autoResume(
                setting = cn.mmusic.app.data.config.AppConfig.defaults.continuousPlayback,
                explicitEntry = explicitContinue,
            )
        ) {
            cn.mmusic.app.data.resume.ResumeRepository.movie(context)
        } else null
        val d = repo.detail(item.id)
        detail = d
        val relatedTypeId = d?.typeId?.takeIf { it > 0 } ?: item.typeId
        related = runCatching { repo.list(relatedTypeId, 1, 8) }.getOrDefault(emptyList()).filter { it.id != item.id }
        val actorText = d?.actor.orEmpty().ifBlank { item.actor }
        val actorNames = actorText.split("/", "、", "，", ",", "／")
            .flatMap { part ->
                val t = part.trim()
                // 站点里偶发「王俊凯 瞿颖 许昕」这种没有逗号、只用空格分隔的中文演员串。
                // 只在整段都是中文/间隔号时按空格拆，避免把 "Sam Rockwell" 拆成两个人。
                if (t.matches(Regex("^[\\u3400-\\u9FFF·]+(\\s+[\\u3400-\\u9FFF·]+)+$"))) {
                    t.split(Regex("\\s+"))
                } else {
                    listOf(t)
                }
            }
            .map { it.trim() }.filter { it.isNotBlank() }.distinct().take(6)
        // 先显示演员名，再并发补头像/作品；作品搜索失败也不再把演员整条丢掉。
        actors = actorNames.map { ActorEntry(it, emptyList(), "") }
        coroutineScope {
            actorNames.forEach { name ->
                launch {
                    val pic = runCatching { repo.actorPic(name) }.getOrNull().orEmpty()
                    actors = actors.map { if (it.name == name) it.copy(pic = pic) else it }
                    val works = runCatching { repo.actorWorks(name) }.getOrDefault(emptyList())
                    actors = actors.map { if (it.name == name) it.copy(works = works) else it }
                }
            }
        }
        val first = d?.sources?.firstOrNull()
        if (first == null || first.episodes.isEmpty()) {
            loading = false
            error = "没有可用播放源"
        } else {
            val same = hist?.item?.id == item.id
            val sIdx = if (same) hist.sourceIndex.coerceIn(0, d.sources.lastIndex) else 0
            val src = d.sources.getOrNull(sIdx) ?: first
            val eIdx = when {
                same -> hist.episodeIndex.coerceIn(0, src.episodes.lastIndex)
                startEpisode in src.episodes.indices -> startEpisode
                else -> 0
            }
            val pos = when {
                same -> {
                    // R-596：同片续播用 store 里的最新位置；显式入口时旧历史 durationMs=0 也不能丢掉位置。
                    if (startPositionMs >= 0) {
                        cn.mmusic.app.data.resume.VideoResumePolicy.explicitResumeMs(hist.positionMs, hist.durationMs)
                    } else {
                        cn.mmusic.app.data.resume.VideoResumePolicy.resumeMs(hist.positionMs, hist.durationMs)
                    }
                }
                startPositionMs >= 0 -> startPositionMs
                else -> 0L
            }
            sourceIndex = sIdx
            danmakuById = emptyMap()
            danmakuVersion = 0L
            danmakuCenter = -1L
            danmakuList = emptyList()
            loadDanmakuWindow(eIdx, pos)
            playSource(src, eIdx, pos)
        }
    }

    // 全屏时系统返回先退全屏，再返回上一页
    BackHandler(enabled = fullscreen) { fullscreen = false }

    DisposableEffect(exo) {
        // R-509：如果布局/监听注册晚于播放器已起播，先同步一次，避免图标与真实状态相反。
        isPlaying = exo.isPlaying
        exo.addListener(playerListener)
        onDispose { exo.removeListener(playerListener) }
    }

    val screenHDp = LocalConfiguration.current.screenHeightDp.dp
    val screenWDp = LocalConfiguration.current.screenWidthDp.dp

    // 固定顶部播放器 + 下方可滚动内容
    Column(
        Modifier
            .fillMaxSize()
            // R-422：播放中长按页面任意处 → 全屏（与点击全屏控件同逻辑）。
            // 用 Final pass 观察：按钮/可点击行在 Main pass 消费了下压 → 跳过（不抢它们的交互）。
            .pointerInput(fullscreen) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Final)
                    // 用 playWhenReady（想播放）而不是 isPlaying：缓冲时也算「正在播放」，手势不会时灵时不灵
                    if (down.isConsumed || !exo.playWhenReady || fullscreen) return@awaitEachGesture
                    // 视频画面区由画面自己的手势处理（长按 1.5 秒全屏 / 点击显隐控件），这里只管内容区
                    if (holeRect.height > 0f && down.position.y < holeRect.height) return@awaitEachGesture
                    var moved = false
                    var consumed = false
                    val fired = withTimeoutOrNull(FULLSCREEN_LONG_PRESS_MS) {
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Final)
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (change.isConsumed) {
                                consumed = true
                                return@withTimeoutOrNull false
                            }
                            if (!change.pressed) return@withTimeoutOrNull false
                            if ((change.position - down.position).getDistance() > viewConfiguration.touchSlop) {
                                moved = true
                                return@withTimeoutOrNull false
                            }
                        }
                        false
                    }
                    if (fired == null && !moved && !consumed) {
                        haptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                        fullscreen = true
                        controlsVisible = false
                    }
                }
            },
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .then(
                    when {
                        fullscreen -> Modifier.fillMaxSize()
                        // R-585：竖屏按画面比例放大，横屏保持 16:9；竖屏高度封顶，给剧集列表留空间。
                        videoRatio < 1f -> Modifier.fillMaxWidth().height(
                            minOf(screenWDp / videoRatio, screenHDp * 0.78f)
                        )
                        else -> Modifier.aspectRatio(16f / 9f)
                    }
                )
                .onGloballyPositioned { holeRect = it.boundsInRoot() }
                .pointerInput(fullscreen) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                        var totalY = 0f
                        var triggered = false
                        do {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            totalY += change.position.y - change.previousPosition.y
                            if (!fullscreen && !triggered && totalY > 80 * density.density) {
                                triggered = true
                                // R-438：视频区下拉进入悬浮窗时给一个轻触反馈
                                haptics.performHapticFeedback(
                                    androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove,
                                )
                                onMinimize()
                            }
                        } while (event.changes.any { it.pressed })
                    }
                },
        ) {
            DanmakuOverlay(
                messages = danmakuList,
                positionMs = danmakuPosition,
                enabled = danmakuEnabled,
                modifier = Modifier.fillMaxSize(),
            )
            // 视频手势：水平拖 = 快进/快退；点击 = 显示/隐藏控件
            Box(
                Modifier.fillMaxSize()
                    .pointerInput(exo) {
                        var startX = 0f
                        var startPos = 0L
                        var lastX = 0f
                        var lastAt = 0L
                        var velocity = 0f
                        detectHorizontalDragGestures(
                            onDragStart = { offset ->
                                startX = offset.x
                                lastX = offset.x
                                lastAt = SystemClock.uptimeMillis()
                                startPos = exo.currentPosition.coerceAtLeast(0L)
                                seekTargetMs = startPos
                                seekDeltaMs = 0L
                                wasPlayingBeforeSeek = exo.isPlaying
                                if (exo.isPlaying) exo.pause()
                                seeking = true
                                controlsVisible = true
                            },
                            onHorizontalDrag = { change, _ ->
                                change.consume()
                                val now = SystemClock.uptimeMillis()
                                val dt = (now - lastAt).coerceAtLeast(1L)
                                velocity = (change.position.x - lastX) / dt
                                lastX = change.position.x
                                lastAt = now
                                val width = size.width.coerceAtLeast(1).toFloat()
                                val duration = exo.duration.takeIf { it > 0 } ?: 0L
                                val baseWindow = if (duration > 0) duration.coerceAtMost(10 * 60_000L) else 10 * 60_000L
                                val speedFactor = 1f + (abs(velocity) / 2.2f).coerceAtMost(2.2f)
                                val dx = change.position.x - startX
                                val delta = (dx / width * baseWindow * speedFactor).roundToLong()
                                seekDeltaMs = delta
                                seekTargetMs = (startPos + delta).coerceIn(0L, if (duration > 0) duration else Long.MAX_VALUE)
                            },
                            onDragEnd = {
                                seeking = false
                                exo.seekTo(seekTargetMs)
                                if (wasPlayingBeforeSeek) exo.play()
                            },
                            onDragCancel = {
                                seeking = false
                                if (wasPlayingBeforeSeek) exo.play()
                            },
                        )
                    }
                    // R-422/R-423/R-438：点击 = 显隐控件；长按 1.5 秒 = 全屏（combinedClickable 用系统 ~0.5s 长按阈值，改不了）
                    .pointerInput(fullscreen) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            var released = false
                            var moved = false
                            val timedOut = withTimeoutOrNull(FULLSCREEN_LONG_PRESS_MS) {
                                while (true) {
                                    val ev = awaitPointerEvent()
                                    val ch = ev.changes.firstOrNull { it.id == down.id }
                                        ?: run { moved = true; return@withTimeoutOrNull false }
                                    if (!ch.pressed) { released = true; return@withTimeoutOrNull false }
                                    if ((ch.position - down.position).getDistance() > viewConfiguration.touchSlop) {
                                        moved = true
                                        return@withTimeoutOrNull false
                                    }
                                }
                                false
                            }
                            if (timedOut == null) {
                                if (!moved && exo.playWhenReady && !fullscreen) {
                                    haptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                                    fullscreen = true
                                    controlsVisible = false
                                }
                            } else if (released && !moved) {
                                controlsVisible = !controlsVisible
                            }
                        }
                    },
            )
            if (controlsVisible) {
            Box(
                Modifier.fillMaxWidth().height(72.dp).background(
                    Brush.verticalGradient(listOf(Color(0xCC000000), Color.Transparent)),
                ),
            )
            if (seeking) {
                // 放在控件图标上方，别被圆形按钮压住
                Box(
                    Modifier.align(Alignment.Center).offset(y = if (fullscreen) -92.dp else -62.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        Modifier.background(Color.Black.copy(alpha = 0.68f), RoundedCornerShape(14.dp)).padding(horizontal = 18.dp, vertical = 12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            if (seekDeltaMs >= 0) "快进 +${formatTime(seekDeltaMs)}" else "快退 -${formatTime(-seekDeltaMs)}",
                            color = Color.White,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(formatTime(seekTargetMs), color = Color.White.copy(alpha = 0.8f), fontSize = 12.sp)
                    }
                }
            }
            // 全屏时视频下方标题栏不可见，只保留一个返回/收藏浮层
            if (fullscreen) {
                Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Spacer(Modifier.weight(1f))
                    IconButton(onClick = { fullscreen = false }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, "退出全屏", tint = Color.White)
                    }
                    IconButton(onClick = { openComments() }) {
                        Icon(Icons.Outlined.ChatBubbleOutline, "评论", tint = Color.White)
                    }
                    if (chapters.isNotEmpty()) {
                        IconButton(onClick = { showChapters = true }) {
                            Icon(Icons.Default.FormatListNumbered, "章节", tint = Color.White)
                        }
                    }
                    IconButton(onClick = { toggleFavorite() }) {
                        SkinIcon(
                            slot = "movie-favorite",
                            fallback = if (favoriteShown) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                            contentDescription = if (favoriteShown) "取消收藏" else "收藏",
                            tint = if (favoriteShown) MaterialTheme.colorScheme.secondary else Color.White,
                            modifier = Modifier.size(24.dp),
                        )
                    }
                }
            }
            // 大圆形控件：弹幕 / 片头 / 播放暂停 / 全屏 / 片尾 / 下一集
            // 全屏时整体放大一档（手机横屏看得清、也更好点）
            val elder = LocalElderMode.current
            val ctlSize = if (fullscreen) (if (elder) 72.dp else 64.dp) else (if (elder) 50.dp else 46.dp)
            val ctlIcon = if (fullscreen) (if (elder) 36.dp else 32.dp) else (if (elder) 26.dp else 23.dp)
            val ctlText = if (fullscreen) (if (elder) 23.sp else 21.sp) else (if (elder) 17.sp else 15.sp)
            Row(
                Modifier.align(Alignment.Center),
                horizontalArrangement = Arrangement.spacedBy(if (fullscreen) (if (elder) 12.dp else 14.dp) else (if (elder) 4.dp else 8.dp)),
            ) {
                cn.mmusic.app.ui.player.CircleControl(text = "弹", size = ctlSize, textSize = ctlText, slot = "movie-danmaku", onClick = { showDanmakuPanel = true; controlsVisible = false })
                cn.mmusic.app.ui.player.SkipIntroButton(
                    module = cn.mmusic.app.data.SkipModule.MOVIE,
                    size = ctlSize,
                    textSize = ctlText,
                    slot = "movie-intro",
                    onDialogOpen = { skipDialogOpen = true },
                    onDialogClose = { skipDialogOpen = false },
                )
                cn.mmusic.app.ui.player.CircleControl(
                    icon = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                    description = if (isPlaying) "暂停" else "播放",
                    size = ctlSize, iconSize = ctlIcon,
                    slot = if (isPlaying) "movie-pause" else "movie-play",
                    onClick = {
                        if (exo.isPlaying) {
                            exo.pause()
                        } else {
                            // R-509：恢复播放前确保会话/服务仍在（暂停久置后可能已被系统回收）。
                            if (tabActive) {
                                runCatching {
                                    cn.mmusic.app.player.PlaybackService.claimVideo(context, exo)
                                }
                            }
                            val resumePos = exo.currentPosition.coerceAtLeast(0L)
                            val pausedFor = lastPausedAt.takeIf { it > 0L }?.let {
                                SystemClock.elapsedRealtime() - it
                            } ?: 0L
                            lastPausedAt = 0L
                            if (pausedFor >= 30_000L) {
                                // 长时间暂停后，原来的直链/分段地址可能过期；重新取详情并用新地址
                                // 从原进度恢复。快速暂停仍走下面的原位恢复路径。
                                val sIdx = sourceIndex
                                val eIdx = episodeIndex
                                scope.launch {
                                    if (zjia != null) {
                                        if (exo.playbackState == Player.STATE_IDLE) runCatching { exo.prepare() }
                                        if (exo.playWhenReady && !exo.isPlaying) runCatching { exo.pause() }
                                        VideoSession.textureView?.let { texture ->
                                            runCatching { exo.setVideoTextureView(texture) }
                                        }
                                        if (resumePos > 0) runCatching { exo.seekTo(resumePos) }
                                        exo.play()
                                        return@launch
                                    }
                                    val fresh = runCatching { repo.detail(item.id) }.getOrNull()
                                    val src = fresh?.sources?.getOrNull(sIdx) ?: fresh?.sources?.firstOrNull()
                                    if (src != null && src.episodes.isNotEmpty()) {
                                        detail = fresh
                                        playSource(
                                            src,
                                            eIdx.coerceIn(0, src.episodes.lastIndex),
                                            resumePos,
                                        )
                                        return@launch
                                    }
                                    // 刷新失败时退回原位恢复，不让用户的播放点击静默丢失。
                                    if (exo.playbackState == Player.STATE_IDLE) runCatching { exo.prepare() }
                                    if (exo.playWhenReady && !exo.isPlaying) runCatching { exo.pause() }
                                    VideoSession.textureView?.let { texture ->
                                        runCatching { exo.setVideoTextureView(texture) }
                                    }
                                    if (resumePos > 0) runCatching { exo.seekTo(resumePos) }
                                    exo.play()
                                }
                            } else {
                                if (exo.playbackState == Player.STATE_IDLE) {
                                    runCatching { exo.prepare() }
                                }
                                // 长时间暂停/锁屏后可能是 playWhenReady 残留 true 但被系统抑制：
                                // 先短暂停在原位置，再重新绑定纹理并 play，避免点击无反应/黑屏。
                                if (exo.playWhenReady && !exo.isPlaying) {
                                    runCatching { exo.pause() }
                                }
                                VideoSession.textureView?.let { texture ->
                                    runCatching { exo.setVideoTextureView(texture) }
                                }
                                if (resumePos > 0) runCatching { exo.seekTo(resumePos) }
                                exo.play()
                            }
                        }
                        controlsVisible = false
                    },
                )
                cn.mmusic.app.ui.player.CircleControl(
                    icon = if (fullscreen) Icons.Default.FullscreenExit else Icons.Default.Fullscreen,
                    description = if (fullscreen) "退出全屏" else "全屏",
                    size = ctlSize, iconSize = ctlIcon,
                    slot = if (fullscreen) "movie-exit-fullscreen" else "movie-fullscreen",
                    onClick = { fullscreen = !fullscreen; controlsVisible = false },
                )
                cn.mmusic.app.ui.player.SkipOutroButton(
                    module = cn.mmusic.app.data.SkipModule.MOVIE,
                    size = ctlSize,
                    textSize = ctlText,
                    slot = "movie-outro",
                    onDialogOpen = { skipDialogOpen = true },
                    onDialogClose = { skipDialogOpen = false },
                )
                cn.mmusic.app.ui.player.CircleControl(
                    icon = Icons.Default.SkipNext,
                    description = "下一集",
                    size = ctlSize, iconSize = ctlIcon,
                    slot = "movie-next",
                    enabled = detail?.sources?.getOrNull(sourceIndex)?.let { nextEpisodeIndex(it) != null } == true,
                    onClick = {
                        val src = detail?.sources?.getOrNull(sourceIndex) ?: return@CircleControl
                        val next = nextEpisodeIndex(src) ?: return@CircleControl
                        playSource(src, next)
                        danmakuById = emptyMap(); danmakuVersion = 0L; danmakuCenter = -1L
                        scope.launch { loadDanmakuWindow(next, 0L, true) }
                        controlsVisible = false
                    },
                )
            }
            Column(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xCC000000))))
                    .padding(horizontal = 10.dp, vertical = 6.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(formatTime(if (sliderDragging) sliderValue.toLong() else positionMs), color = Color.White, fontSize = 11.sp)
                    Text(" / ${formatTime(durationMs)}", color = Color.White.copy(alpha = 0.7f), fontSize = 11.sp)
                    Spacer(Modifier.weight(1f))
                    // R-430：共享倍速入口（能力表：影视支持倍速）
                    if (cn.mmusic.app.playback.PlayerCapabilities.supportsSpeed(cn.mmusic.app.playback.PlayerModule.MOVIE)) {
                        Text(
                            text = cn.mmusic.app.playback.PlaybackSpeed.label(speed),
                            color = Color.White,
                            fontSize = 11.sp,
                            modifier = Modifier
                                .clickable { showSpeedDialog = true }
                                .padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                }
                ThinSeekBar(
                    value = if (sliderDragging) sliderValue else positionMs.toFloat(),
                    valueRange = 0f..durationMs.coerceAtLeast(1L).toFloat(),
                    onValueChange = {
                        sliderDragging = true
                        sliderValue = it
                    },
                    onFinished = {
                        exo.seekTo(sliderValue.toLong())
                        sliderDragging = false
                    },
                    onInteractionStart = {
                        controlsVisible = true
                        sliderDragging = true
                    },
                    modifier = Modifier.fillMaxWidth(),
                    activeColor = Color.White,
                    activeBrush = Brush.horizontalGradient(listOf(MaterialTheme.colorScheme.secondary, Color(0xFFFFEB3B), Color(0xFF4CAF50), Color(0xFF2196F3))),
                    trackColor = Color.White.copy(alpha = 0.3f),
                )
            }
            }
            if (loading) CircularProgressIndicator(Modifier.align(Alignment.Center), color = Color.White)
        }

        if (!fullscreen) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.background)
                    .padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    shownItem.name,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = onBack, modifier = Modifier.size(40.dp)) {
                    Icon(
                        Icons.AutoMirrored.Filled.ArrowBack,
                        "返回",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(onClick = { openComments() }, modifier = Modifier.size(40.dp)) {
                    Icon(
                        Icons.Outlined.ChatBubbleOutline,
                        "评论",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (chapters.isNotEmpty()) {
                    IconButton(onClick = { showChapters = true }, modifier = Modifier.size(40.dp)) {
                        Icon(
                            Icons.Default.FormatListNumbered,
                            "章节",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                IconButton(onClick = { toggleFavorite() }, modifier = Modifier.size(40.dp)) {
                    SkinIcon(
                        slot = "movie-favorite",
                        fallback = if (favoriteShown) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                        contentDescription = if (favoriteShown) "取消收藏" else "收藏",
                        tint = if (favoriteShown) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(24.dp),
                    )
                }
            }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                // R-424：下拉提示区——列表被拉下时露出；没拉到位松手会回弹，提示随 offset 淡出
                Box(
                    Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background),
                    contentAlignment = Alignment.TopCenter,
                ) {
                    val pullAlpha = (pullOffset / pullThresholdPx).coerceIn(0f, 1f)
                    Row(
                        Modifier.alpha(pullAlpha).padding(top = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Default.KeyboardArrowDown, null, tint = MaterialTheme.colorScheme.secondary)
                        Text(
                            if (pullOffset >= pullThresholdPx) "松手进入悬浮窗播放" else "下拉进入悬浮窗播放",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 13.sp,
                        )
                    }
                }
                LazyColumn(
                    Modifier
                        .fillMaxSize()
                        // 手势要在 graphicsLayer 外层：否则列表被自己下移后，按在该节点坐标系里的位移会被抵消（拉不动）
                        .pointerInput(fullscreen) {
                            awaitEachGesture {
                                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                                if (!exo.playWhenReady || fullscreen) return@awaitEachGesture
                                if (listState.firstVisibleItemIndex != 0 || listState.firstVisibleItemScrollOffset != 0) {
                                    return@awaitEachGesture
                                }
                                var totalY = 0f
                                var totalX = 0f
                                var pulling = false
                                var cancelled = false
                                // R-438：页面内容区下拉时轻触开始 + 过阈值时再给一次阈值反馈
                                var pullHapticStarted = false
                                var pullHapticThreshold = false
                                do {
                                    val event = awaitPointerEvent(PointerEventPass.Initial)
                                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                    if (!pulling && change.isConsumed) { cancelled = true; break }
                                    totalY += change.position.y - change.previousPosition.y
                                    totalX += change.position.x - change.previousPosition.x
                                    if (!pulling) {
                                        if (totalY > viewConfiguration.touchSlop && abs(totalY) > abs(totalX)) {
                                            pulling = true
                                        } else if (totalY < -viewConfiguration.touchSlop || abs(totalX) > viewConfiguration.touchSlop) {
                                            cancelled = true
                                            break
                                        }
                                    }
                                    if (pulling) {
                                        change.consume()
                                        pullOffset = (totalY - viewConfiguration.touchSlop).coerceIn(0f, maxPullPx)
                                        if (!pullHapticStarted) {
                                            pullHapticStarted = true
                                            haptics.performHapticFeedback(
                                                androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove,
                                            )
                                        }
                                        if (!pullHapticThreshold && pullOffset >= pullThresholdPx) {
                                            pullHapticThreshold = true
                                            haptics.performHapticFeedback(
                                                androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress,
                                            )
                                        }
                                    }
                                } while (event.changes.any { it.pressed })
                                if (pulling && !cancelled) {
                                    if (pullOffset >= pullThresholdPx) {
                                        onMinimize()
                                        pullOffset = 0f
                                    } else {
                                        // 回弹；提示区在回弹过程中随 offset 淡出
                                        val startOffset = pullOffset
                                        scope.launch {
                                            animate(
                                                initialValue = startOffset,
                                                targetValue = 0f,
                                                animationSpec = spring(
                                                    dampingRatio = Spring.DampingRatioMediumBouncy,
                                                    stiffness = Spring.StiffnessMediumLow,
                                                ),
                                            ) { v, _ -> pullOffset = v }
                                        }
                                    }
                                } else if (!pulling) {
                                    pullOffset = 0f
                                }
                            }
                        }
                        // 整块（含背景）一起下移，才能露出后面的提示区
                        .graphicsLayer { translationY = pullOffset }
                        .background(MaterialTheme.colorScheme.background),
                    state = listState,
                    contentPadding = PaddingValues(bottom = 24.dp),
                ) {
                    item {
                        Column(Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
                            Text(
                                listOf(shownItem.year, shownItem.area, shownItem.clazz, shownItem.remarks).filter { it.isNotBlank() }.joinToString(" · "),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            // 阶段 8：失败时给「人话 + 一个动作」（C-82）；自动换源成功会有短提示
                            error?.let { msg ->
                                // R-430：共享错误条（人话 + 动作）；动作仍是页面自己的「重试/换源」
                                PlaybackErrorBar(
                                    message = msg,
                                    actionLabel = errorAction,
                                    modifier = Modifier.padding(top = 6.dp),
                                    onAction = {
                                        if (errorAction == "换源") {
                                            val d = detail
                                            val idx = d?.sources?.indices?.firstOrNull {
                                                it > sourceIndex && d.sources[it].episodes.isNotEmpty()
                                            } ?: d?.sources?.indices?.firstOrNull {
                                                d.sources[it].episodes.isNotEmpty() && it != sourceIndex
                                            }
                                            if (idx != null) {
                                                retryCount = 0
                                                sourceSwitches = 0
                                                error = null
                                                autoNote = null
                                                sourceIndex = idx
                                                episodeIndex = 0
                                                d?.sources?.getOrNull(idx)?.let { playSource(it, 0) }
                                                danmakuById = emptyMap(); danmakuVersion = 0L; danmakuCenter = -1L
                                                scope.launch { loadDanmakuWindow(0, 0L, true) }
                                            }
                                        } else {
                                            retryCount = 0
                                            detail?.sources?.getOrNull(sourceIndex)?.let { src ->
                                                playSource(src, episodeIndex.coerceIn(0, (src.episodes.size - 1).coerceAtLeast(0)), 0L)
                                            }
                                        }
                                    },
                                )
                            }
                            autoNote?.let { note ->
                                Text(note, color = MaterialTheme.colorScheme.primary, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
                            }
                        }
                    }
                    // R-590：Z家直链只有一个内部合成源，不展示「播放源」行
                    if (zjia == null) item {
                        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("播放源", fontWeight = FontWeight.SemiBold, modifier = Modifier.width(56.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                detail?.sources?.forEachIndexed { i, s ->
                                    Text(
                                        s.name,
                                        fontSize = 12.sp,
                                        color = if (i == sourceIndex) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier
                                            .background(if (i == sourceIndex) MaterialTheme.colorScheme.secondary.copy(alpha = 0.12f) else Color.Transparent, RoundedCornerShape(12.dp))
                                            .clickable {
                                                if (i != sourceIndex) {
                                                    retryCount = 0
                                                    sourceSwitches = 0
                                                    autoNote = null
                                                    sourceIndex = i
                                                    episodeIndex = 0
                                                    expanded = false
                                                    playSource(s, 0)
                                                    danmakuById = emptyMap(); danmakuVersion = 0L; danmakuCenter = -1L
                                                    scope.launch { loadDanmakuWindow(0, 0L, true) }
                                                }
                                            }
                                            .padding(horizontal = 10.dp, vertical = 6.dp),
                                    )
                                }
                            }
                        }
                    }
                    item {
                        Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("选集", fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                                val epCount = detail?.sources?.getOrNull(sourceIndex)?.episodes?.size ?: 0
                                if (epCount > 1) {
                                    Text(
                                        if (episodeAscending) "升序 ↑" else "降序 ↓",
                                        fontSize = 12.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.clickable {
                                            val src = detail?.sources?.getOrNull(sourceIndex)
                                            episodeAscending = !episodeAscending
                                            if (src != null && src.episodes.isNotEmpty()) {
                                                playSource(src, episodeIndex, exo.currentPosition)
                                            }
                                        }.padding(horizontal = 10.dp),
                                    )
                                }
                                Text(
                                    if (expanded) "收起" else "展开更多",
                                    fontSize = 12.sp,
                                    color = MaterialTheme.colorScheme.secondary,
                                    modifier = Modifier.clickable { expanded = !expanded },
                                )
                            }
                            Spacer(Modifier.height(8.dp))
                            val source = detail?.sources?.getOrNull(sourceIndex)
                            val eps = source?.episodes.orEmpty()
                            val ordered = if (episodeAscending) eps else eps.reversed()
                            val visible = if (expanded) ordered else ordered.take(8)
                            if (zjia != null) {
                                visible.forEach { ep ->
                                    val idx = eps.indexOf(ep)
                                    val selected = idx == episodeIndex
                                    Row(
                                        Modifier
                                            .fillMaxWidth()
                                            .background(
                                                if (selected) MaterialTheme.colorScheme.secondary
                                                else MaterialTheme.colorScheme.surfaceVariant,
                                                RoundedCornerShape(8.dp),
                                            )
                                            .clickable {
                                                if (source != null) {
                                                    playSource(source, idx)
                                                    danmakuById = emptyMap(); danmakuVersion = 0L; danmakuCenter = -1L
                                                    scope.launch { loadDanmakuWindow(idx, 0L, true) }
                                                }
                                            }
                                            .padding(horizontal = 12.dp, vertical = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            ep.name,
                                            fontSize = 14.sp,
                                            color = if (selected) Color.White else MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f),
                                        )
                                        if (selected) {
                                            Text("播放中", fontSize = 12.sp, color = Color.White)
                                        }
                                    }
                                    Spacer(Modifier.height(6.dp))
                                }
                            } else {
                                visible.chunked(4).forEach { row ->
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        row.forEach { ep ->
                                            val idx = eps.indexOf(ep)
                                            val selected = idx == episodeIndex
                                            Text(
                                                ep.name,
                                                fontSize = 12.sp,
                                                color = if (selected) Color.White else MaterialTheme.colorScheme.onSurface,
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .background(if (selected) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(8.dp))
                                                    .clickable {
                                                        if (source != null) {
                                                            playSource(source, idx)
                                                            danmakuById = emptyMap(); danmakuVersion = 0L; danmakuCenter = -1L
                                                            scope.launch { loadDanmakuWindow(idx, 0L, true) }
                                                        }
                                                    }
                                                    .padding(vertical = 10.dp),
                                                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                                maxLines = 1,
                                            )
                                        }
                                        repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
                                    }
                                    Spacer(Modifier.height(8.dp))
                                }
                            }
                            if (source != null && nextEpisodeIndex(source) != null) {
                                Text(
                                    "下一集 ›",
                                    color = MaterialTheme.colorScheme.secondary,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            val next = nextEpisodeIndex(source) ?: return@clickable
                                            playSource(source, next)
                                            danmakuById = emptyMap(); danmakuVersion = 0L; danmakuCenter = -1L
                                            scope.launch { loadDanmakuWindow(next, 0L, true) }
                                        }
                                        .padding(vertical = 10.dp),
                                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                )
                            }
                        }
                    }
                    if (shownItem.blurb.isNotBlank()) {
                        item {
                            val canExpand = shownItem.blurb.length > 80
                            Column(Modifier.padding(16.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text("简介", fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                                    if (canExpand) {
                                        Text(
                                            if (synopsisExpanded) "收起" else "展开",
                                            color = MaterialTheme.colorScheme.secondary,
                                            fontSize = 12.sp,
                                            modifier = Modifier.clickable { synopsisExpanded = !synopsisExpanded },
                                        )
                                    }
                                }
                                Text(
                                    shownItem.blurb,
                                    fontSize = 12.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = if (synopsisExpanded) Int.MAX_VALUE else 3,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                    if (actors.isNotEmpty()) {
                        item {
                            val activeActor = selectedActor?.takeIf { sel -> actors.any { it.name == sel.name } } ?: actors.first()
                            Column {
                                Text("相关演员", fontWeight = FontWeight.SemiBold, fontSize = 16.sp, modifier = Modifier.padding(start = 16.dp, top = 4.dp, bottom = 8.dp))
                                LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    items(actors, key = { it.name }) { actor ->
                                        val active = actor.name == activeActor.name
                                        Row(
                                            Modifier.width(152.dp).height(72.dp)
                                                .clip(RoundedCornerShape(24.dp))
                                                .background(if (active) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.surfaceVariant)
                                                .clickable { selectedActor = actor }
                                                .padding(9.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Box(Modifier.size(52.dp).clip(CircleShape), contentAlignment = Alignment.Center) {
                                                if (actor.pic.isNotBlank()) {
                                                    MovieCover(actor.pic, contentDescription = actor.name, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                                                } else {
                                                    Box(
                                                        Modifier.fillMaxSize().background(if (active) Color.White.copy(alpha = 0.2f) else MaterialTheme.colorScheme.secondary.copy(alpha = 0.15f)),
                                                        contentAlignment = Alignment.Center,
                                                    ) {
                                                        Icon(Icons.Default.Person, null, tint = if (active) Color.White else MaterialTheme.colorScheme.secondary, modifier = Modifier.size(28.dp))
                                                    }
                                                }
                                            }
                                            Spacer(Modifier.width(8.dp))
                                            Text(
                                                actor.name,
                                                color = if (active) Color.White else MaterialTheme.colorScheme.onSurface,
                                                fontSize = 14.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }
                                }
                                Text(
                                    "查看${activeActor.name}的资料 ›",
                                    color = MaterialTheme.colorScheme.secondary,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier
                                        .clickable { onOpenActor(activeActor.name) }
                                        .padding(start = 16.dp, top = 6.dp),
                                )
                                if (activeActor.works.isNotEmpty()) {
                                    Text(
                                        "${activeActor.name}的相关影片",
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 15.sp,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.padding(start = 16.dp, top = 14.dp, bottom = 8.dp),
                                    )
                                    LazyRow(
                                        contentPadding = PaddingValues(horizontal = 16.dp),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        items(activeActor.works.take(12), key = { it.id }) { m ->
                                            MoviePosterCard(m, Modifier.width(112.dp), 160.dp, titleFontSize = 12.sp) { onOpenPlayer(m) }
                                        }
                                    }
                                }
                            }
                        }
                    }
                    if (related.isNotEmpty()) {
                        item {
                            Column {
                                Text("相关推荐", fontWeight = FontWeight.SemiBold, fontSize = 16.sp, modifier = Modifier.padding(start = 16.dp, top = 4.dp, bottom = 8.dp))
                                LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    items(related, key = { it.id }) { m ->
                                        Column(Modifier.width(112.dp).clickable { onOpenPlayer(m) }) {
                                            MovieCover(m.pic, contentDescription = m.name, modifier = Modifier.fillMaxWidth().height(160.dp), contentScale = ContentScale.Crop)
                                            Text(m.name, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
                                        }
                                    }
                                }
                                Spacer(Modifier.height(8.dp))
                            }
                        }
                    }
                }
            }
        }
    }

    LaunchedEffect(controlsVisible, isPlaying, showDanmakuPanel, sliderDragging, seeking, skipDialogOpen) {
        // 用「想播放」（playWhenReady）而不是 isPlaying：缓冲时也算播放中，控件不会一直挂在画面上
        // （也让「点画面唤出控件→点控件」的节奏保持稳定；暂停时才常驻控件）
        // R-437：片头/片尾设置弹窗开着时不自动隐藏（弹窗挂在控制层里，控制层收起会把它一起销毁）
        if (MovieControlsAutoHide.shouldSchedule(
                controlsVisible, isPlaying || exo.playWhenReady, showDanmakuPanel,
                sliderDragging, seeking, skipDialogOpen,
            )
        ) {
            delay(2000)
            if (!sliderDragging && !seeking && !skipDialogOpen) controlsVisible = false
        }
    }

    LaunchedEffect(exo, danmakuEnabled, episodeIndex) {
        while (true) {
            delay(160)
            if (danmakuEnabled) danmakuPosition = exo.currentPosition
        }
    }

    // 播放位置跨越窗口时预取；每 10s 拉一次新增
    LaunchedEffect(danmakuPosition, detail, episodeIndex) {
        if (detail != null && danmakuEnabled && !danmakuLoadingWindow &&
            (danmakuCenter < 0 || abs(danmakuPosition - danmakuCenter) > 20_000L)
        ) {
            loadDanmakuWindow(episodeIndex, danmakuPosition)
        }
    }
    LaunchedEffect(item.id, episodeIndex) {
        while (true) {
            delay(10_000)
            if (danmakuEnabled) loadDanmakuNew(episodeIndex)
        }
    }

    // 播放进度/片尾跳过检查
    LaunchedEffect(exo, detail, sourceIndex) {
        while (isActive) {
            delay(1000)
            val src = detail?.sources?.getOrNull(sourceIndex) ?: continue
            if (src.episodes.isEmpty()) continue
            val dur = exo.duration
            val pos = exo.currentPosition
            // R-418：秒数按模块存，>0 即生效（没有全局开关）
            val effOutro = cn.mmusic.app.data.SkipSettings.outro(context, cn.mmusic.app.data.SkipModule.MOVIE)
            val effIntro = cn.mmusic.app.data.SkipSettings.intro(context, cn.mmusic.app.data.SkipModule.MOVIE)
            if (exo.isPlaying) {
                if (cn.mmusic.app.playback.SkipPolicy.shouldSkipOutro(pos, dur, effOutro)) {
                    // R-423：片尾自动跳下一集也受「连续播放」控制；关闭时只停在片尾，不自动续播
                    if (cn.mmusic.app.playback.ContinuousPolicy.autoNextEpisode(
                            exo.hasNextMediaItem(),
                            cn.mmusic.app.data.config.AppConfig.defaults.continuousPlayback,
                        )
                    ) {
                        exo.seekToNextMediaItem()
                        exo.play()
                    } else {
                        exo.pause()
                    }
                }
                if (introDoneFor != exo.currentMediaItemIndex) {
                    cn.mmusic.app.playback.SkipPolicy.introSeekTarget(pos, effIntro)?.let { exo.seekTo(it) }
                    introDoneFor = exo.currentMediaItemIndex
                }
            }
            if (!sliderDragging) {
                positionMs = pos
                durationMs = dur.coerceAtLeast(0L)
            }
            if (pos > 0) {
                if (zjia == null) {
                    cn.mmusic.app.data.resume.ResumeRepository.saveMovie(context, item, sourceIndex, exo.currentMediaItemIndex.coerceAtLeast(0), pos, dur.coerceAtLeast(0L))
                } else {
                    saveDirectProgress()
                }
            }
        }
    }

    // 进入/退出全屏
    LaunchedEffect(fullscreen) {
        val a = activity ?: return@LaunchedEffect
        val controller = WindowCompat.getInsetsController(a.window, a.window.decorView)
        if (fullscreen) {
            a.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
            WindowCompat.setDecorFitsSystemWindows(a.window, false)
            controller.hide(WindowInsetsCompat.Type.systemBars())
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        } else {
            a.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            WindowCompat.setDecorFitsSystemWindows(a.window, true)
            controller.show(WindowInsetsCompat.Type.systemBars())
        }
    }
    BackHandler(enabled = fullscreen) { fullscreen = false }
    DisposableEffect(Unit) {
        onDispose {
            saveLatest()
            // 先让出会话（释放/切回），再释放播放器
            cn.mmusic.app.player.PlaybackService.releaseVideo(context, exo)
            VideoSession.release(playerToken)
            activity?.let {
                it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                WindowCompat.setDecorFitsSystemWindows(it.window, true)
                WindowCompat.getInsetsController(it.window, it.window.decorView).show(WindowInsetsCompat.Type.systemBars())
            }
        }
    }

    if (showDanmakuPanel) {
        ModalBottomSheet(
            onDismissRequest = { showDanmakuPanel = false },
            sheetState = danmakuSheetState,
            containerColor = MaterialTheme.colorScheme.surface,
        ) {
            Column(
                Modifier.fillMaxWidth().navigationBarsPadding().imePadding().padding(16.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("弹幕", fontWeight = FontWeight.Bold, fontSize = 18.sp, modifier = Modifier.weight(1f))
                    Text(
                        if (danmakuEnabled) "弹幕开" else "弹幕关",
                        color = if (danmakuEnabled) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 13.sp,
                        modifier = Modifier.clickable { danmakuEnabled = !danmakuEnabled }.padding(8.dp),
                    )
                    Text("关闭", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.clickable { showDanmakuPanel = false }.padding(8.dp))
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = danmakuText,
                        onValueChange = { danmakuText = it.take(80) },
                        singleLine = true,
                        placeholder = { Text("发条弹幕…", fontSize = 12.sp) },
                        modifier = Modifier.weight(1f).height(48.dp).focusRequester(danmakuFocus),
                    )
                    Text(
                        if (danmakuSending) "…" else "发送",
                        color = if (danmakuText.isNotBlank() && !danmakuSending) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp,
                        modifier = Modifier
                            .clickable(enabled = danmakuText.isNotBlank() && !danmakuSending) {
                                val text = danmakuText.trim()
                                if (text.isEmpty()) return@clickable
                                danmakuSending = true
                                scope.launch {
                                    val zjUrl = zjia?.items?.getOrNull(episodeIndex)?.directUrl?.takeIf { it.isNotBlank() }
                                    val err = if (zjUrl != null) {
                                        zjDanmakuRepo.send(
                                            cn.mmusic.app.data.zjia.ZJiaCommentKey.of(zjUrl),
                                            exo.currentPosition,
                                            text,
                                        )
                                    } else {
                                        danmakuRepo.send(item.id, episodeIndex, exo.currentPosition, text)
                                    }
                                    danmakuSending = false
                                    if (err == null) {
                                        danmakuText = ""
                                        loadDanmakuWindow(episodeIndex, exo.currentPosition, true)
                                        loadMyDanmaku(episodeIndex)
                                        danmakuPosition = exo.currentPosition
                                        showDanmakuPanel = false
                                    } else {
                                        android.widget.Toast.makeText(context, err, android.widget.Toast.LENGTH_SHORT).show()
                                    }
                                }
                            }
                            .padding(horizontal = 12.dp, vertical = 12.dp),
                    )
                }
                val myDanmaku = myDanmakuAll
                if (myDanmaku.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    Text("我的弹幕", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                    LazyColumn(Modifier.fillMaxWidth().heightIn(max = 160.dp)) {
                        items(myDanmaku, key = { it.id }) { m ->
                            Row(
                                Modifier.fillMaxWidth().padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    "${formatTime(m.timeMs)}  ${m.text}",
                                    fontSize = 12.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.weight(1f),
                                    maxLines = 1,
                                )
                                TextButton(
                                    enabled = danmakuDeletingId != m.id,
                                    onClick = {
                                        danmakuDeletingId = m.id
                                        scope.launch {
                                            val err = if (zjia != null) {
                                                zjDanmakuRepo.delete(m.id)
                                            } else {
                                                danmakuRepo.delete(m.id)
                                            }
                                            danmakuDeletingId = null
                                            if (err == null) {
                                                danmakuById = danmakuById - m.id
                                                danmakuList = danmakuList.filterNot { it.id == m.id }
                                                // R-600：本地离线兜底也删掉，离线/重启后不再重现。
                                                val storeUrl = zjia?.items?.getOrNull(episodeIndex)?.directUrl
                                                    ?.takeIf { it.isNotBlank() }
                                                if (storeUrl != null) {
                                                    DanmakuStore.remove(
                                                        context,
                                                        cn.mmusic.app.data.zjia.ZJiaMediaRules.stableId(storeUrl),
                                                        0,
                                                        m.id,
                                                    )
                                                } else {
                                                    DanmakuStore.remove(context, item.id, episodeIndex, m.id)
                                                }
                                                android.widget.Toast.makeText(context, "已删除", android.widget.Toast.LENGTH_SHORT).show()
                                                loadMyDanmaku(episodeIndex)
                                            } else {
                                                android.widget.Toast.makeText(context, err, android.widget.Toast.LENGTH_SHORT).show()
                                            }
                                        }
                                    },
                                ) { Text("删除", fontSize = 12.sp) }
                            }
                        }
                    }
                }
            }
        }
    }
    if (showSpeedDialog) {
        SpeedDialog(current = speed, onDismiss = { showSpeedDialog = false })
    }
    // R-599：公共 ChapterSheet（唯一章节列表）；点章节 seek 后关闭。
    ChapterSheet(
        visible = showChapters,
        chapters = chapters,
        currentPositionMs = positionMs,
        onSeek = { chapter ->
            exo.seekTo(chapter.startMs)
            showChapters = false
        },
        onDismiss = { showChapters = false },
    )
}

@Composable
private fun formatTime(ms: Long): String {
    val total = (ms.coerceAtLeast(0) / 1000)
    val h = total / 3600
    val m = (total % 3600) / 60
    val sec = total % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, sec) else "%02d:%02d".format(m, sec)
}
