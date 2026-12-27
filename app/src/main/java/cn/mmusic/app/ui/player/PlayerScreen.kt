@file:androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])

package cn.mmusic.app.ui.player

import cn.mmusic.app.ui.components.SkinIcon
import cn.mmusic.app.ui.components.SkinPackBackdrop

import cn.mmusic.app.ui.theme.LocalElderMode
import cn.mmusic.app.ui.theme.LocalSkinAssets

import androidx.compose.runtime.DisposableEffect
import androidx.compose.foundation.layout.aspectRatio
import android.graphics.Bitmap
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.FormatListNumbered
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlaylistPlay
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SmartDisplay
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.outlined.Album
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.HighQuality
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.MicOff
import androidx.compose.material.icons.outlined.Repeat
import androidx.compose.material.icons.outlined.Lyrics
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.TextButton
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import cn.mmusic.app.ui.components.AppCover
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import androidx.palette.graphics.Palette
import coil.compose.AsyncImage
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import cn.mmusic.app.data.QualityLevels
import cn.mmusic.app.data.Settings
import cn.mmusic.app.data.SkipModule
import cn.mmusic.app.data.SkipSettings
import cn.mmusic.app.data.config.AppConfig
import cn.mmusic.app.data.ximalaya.listen.ListenApi
import cn.mmusic.app.data.ximalaya.listen.ListenFavoritesStore
import cn.mmusic.app.data.ximalaya.listen.toListenFavoriteAlbum
import cn.mmusic.app.playback.ContinuousPolicy
import cn.mmusic.app.playback.PlayerCapabilities
import cn.mmusic.app.playback.PlayerModule
import cn.mmusic.app.playback.SkipPolicy
import cn.mmusic.app.ui.components.copyPlayingUrl
import cn.mmusic.app.ui.components.formatPlayerTime
import cn.mmusic.app.data.api.CommentRepository
import cn.mmusic.app.data.api.CookieStore
import cn.mmusic.app.data.api.LyricRepository
import cn.mmusic.app.data.api.MvRepository
import cn.mmusic.app.data.api.NeteaseClient
import cn.mmusic.app.data.model.Lyrics
import cn.mmusic.app.data.model.MvItem
import cn.mmusic.app.data.model.Track
import cn.mmusic.app.data.model.imageSized
import cn.mmusic.app.data.model.isDirect
import cn.mmusic.app.data.model.isXimalaya
import cn.mmusic.app.player.Downloads
import cn.mmusic.app.player.Playback
import cn.mmusic.app.ui.components.PlayingBars
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 黑胶封面转速：180°/秒 = 2 秒一圈（原来是 12°/秒，用户两次要求大幅提速 R-139/后续反馈） */
private const val DEGREE_PER_SECOND = 180f

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlayerScreen(
    onBack: () -> Unit,
    onOpenComments: () -> Unit = {},
    onOpenWiki: (Long, String?) -> Unit = { _, _ -> },
    onOpenAlbum: (Long) -> Unit = {},
    onOpenListenAlbum: (Long) -> Unit = { onOpenAlbum(it) },
    onOpenListenComments: (Long) -> Unit = { onOpenComments() },
    /** R-559：Z家直链音频评论，按完整 directUrl 聚合 */
    onOpenZJiaComments: (String) -> Unit = {},
) {
    val state by Playback.state.collectAsState()
    val speed by cn.mmusic.app.playback.PlaybackSpeed.speed.collectAsState()
    val zJiaCommentCounts by cn.mmusic.app.data.zjia.ZJiaCommentCountStore.counts.collectAsState()
    val position by Playback.positionMs.collectAsState()
    val queue by Playback.queueTracks.collectAsState()
    val history by Playback.historyTracks.collectAsState()
    val context = LocalContext.current
    val isAudiobook = state.track?.isXimalaya == true
    val isDirect = state.track?.isDirect == true
    val zjiaFavorites by cn.mmusic.app.data.zjia.ZJiaFavoriteStore.favorites.collectAsState()
    val isDirectFavorite = isDirect && state.track?.directUrl?.let { url ->
        zjiaFavorites.any { !it.isVideo && it.url == url }
    } == true
    val directCommentCount = state.track?.directUrl
        ?.let { zJiaCommentCounts[cn.mmusic.app.data.zjia.ZJiaCommentKey.of(it)] } ?: 0
    // R-565：播放核心已知当前直链时长时写入缓存，队列角标/时长可立即复用。
    LaunchedEffect(state.track?.directUrl, state.durationMs) {
        val url = state.track?.takeIf { it.source == Track.SOURCE_DIRECT }?.directUrl
        if (!url.isNullOrBlank() && state.durationMs > 0L) {
            cn.mmusic.app.player.MediaDurationStore.put(url, state.durationMs)
        }
    }
    // R-556：Z家直链音频与听书各自保存片头片尾秒数；音乐/MV 仍不显示。
    val skipModule = when {
        isAudiobook -> SkipModule.AUDIOBOOK
        isDirect -> SkipModule.ZJIA
        else -> null
    }
    var introSkipSeconds by remember(skipModule) {
        mutableIntStateOf(skipModule?.let { SkipSettings.intro(context, it) } ?: 0)
    }
    var outroSkipSeconds by remember(skipModule) {
        mutableIntStateOf(skipModule?.let { SkipSettings.outro(context, it) } ?: 0)
    }
    val module = when {
        isAudiobook -> PlayerModule.AUDIOBOOK
        isDirect -> PlayerModule.DIRECT_AUDIO
        else -> PlayerModule.MUSIC
    }
    val capabilities = PlayerCapabilities.of(module)
    val listenApi = remember { ListenApi() }
    val listenFavorites by ListenFavoritesStore.albums.collectAsState()
    val lyricRepo = remember { LyricRepository(NeteaseClient(CookieStore(context))) }
    val commentRepo = remember { CommentRepository(NeteaseClient(CookieStore(context))) }
    val mvRepo = remember { MvRepository(NeteaseClient(CookieStore(context))) }

    var lyrics by remember { mutableStateOf<Lyrics?>(null) }
    var lyricsLoading by remember { mutableStateOf(false) }
    var showLyrics by remember { mutableStateOf(false) }
    var showChapters by remember { mutableStateOf(false) }
    var showFullscreenVideo by remember { mutableStateOf(false) }
    // 切歌后关闭章节列表，避免下一首自动弹回（R-558）
    LaunchedEffect(state.track?.id, state.track?.source, state.track?.directUrl) {
        showChapters = false
    }
    var showQueue by remember { mutableStateOf(false) }
    var showMv by remember { mutableStateOf(false) }
    var mvFullscreen by remember { mutableStateOf(false) }
    var mvId by remember { mutableStateOf<Long?>(null) }
    var showDownloadAll by remember { mutableStateOf(false) }
    var showQuality by remember { mutableStateOf(false) }
    var showSpeed by remember { mutableStateOf(false) }

    var queueTab by remember { mutableIntStateOf(0) }
    var commentCount by remember { mutableStateOf(0) }
    val likedIds by cn.mmusic.app.data.api.LikedStore.ids.collectAsState()
    val scope = rememberCoroutineScope()
    var gradient by remember {
        mutableStateOf(listOf(Color(0xFF3A2A22), Color(0xFF1A1412), Color(0xFF0B0B0B)))
    }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    val coverUrl = state.track?.al?.picUrl?.imageSized(600)
    val listenFavoriteAlbum = state.track?.takeIf { isAudiobook }?.toListenFavoriteAlbum()
    val isListenFavorite = listenFavoriteAlbum != null &&
        listenFavorites.any { it.id == listenFavoriteAlbum.id }

    LaunchedEffect(Unit) {
        ListenFavoritesStore.init(context)
        cn.mmusic.app.data.zjia.ZJiaFavoriteStore.init(context)
    }

    LaunchedEffect(coverUrl) {
        val url = coverUrl ?: return@LaunchedEffect
        val bitmap = withContext(Dispatchers.IO) {
            runCatching {
                val request = ImageRequest.Builder(context).data(url).allowHardware(false).build()
                val result = context.imageLoader.execute(request)
                (result as? SuccessResult)?.drawable?.toBitmap()
            }.getOrNull()
        } ?: return@LaunchedEffect
        gradient = runCatching {
            val palette = Palette.from(bitmap).generate()
            val base = palette.getDarkMutedColor(0xFF3A2A22.toInt())
            val accent = palette.getDarkVibrantColor(0xFF5A3E33.toInt())
            listOf(Color(accent), Color(base), Color(0xFF0B0B0B))
        }.getOrDefault(gradient)
    }

    LaunchedEffect(state.track?.id, state.track?.source, state.isVideo) {
        if (state.isVideo || isAudiobook || isDirect) {
            mvId = null
            return@LaunchedEffect
        }
        val track = state.track
        mvId = if (track == null || track.id <= 0) null
        else track.mv.takeIf { it > 0 } ?: runCatching { mvRepo.songMv(track.id) }.getOrNull()
    }

    LaunchedEffect(showMv, mvId) {
        if (!showMv) return@LaunchedEffect
        val id = mvId ?: return@LaunchedEffect
        val track = state.track ?: return@LaunchedEffect
        Playback.playVideoQueue(
            listOf(
                MvItem(
                    id = id,
                    name = track.name,
                    cover = track.al?.picUrl,
                    artistName = track.artistsText,
                ),
            ),
            0,
        )
    }

    LaunchedEffect(state.track?.id, state.track?.source, state.localLyrics, state.localYrc) {
        val id = state.track?.id ?: return@LaunchedEffect
        if (isAudiobook) {
            lyrics = null
            lyricsLoading = false
            commentCount = if (id > 0) runCatching { listenApi.trackCommentTotal(id) }.getOrDefault(0) else 0
            return@LaunchedEffect
        }
        if (isDirect) {
            lyrics = null
            lyricsLoading = false
            val url = state.track?.directUrl
            commentCount = if (!url.isNullOrBlank()) {
                runCatching {
                    cn.mmusic.app.data.zjia.ZJiaCommentApi(context).total(
                        cn.mmusic.app.data.zjia.ZJiaCommentKey.of(url),
                    )
                }.getOrDefault(0)
            } else {
                0
            }
            return@LaunchedEffect
        }
        val embedded = state.localLyrics
        val embeddedYrc = state.localYrc
        val hasEmbedded = !embedded.isNullOrBlank() || !embeddedYrc.isNullOrBlank()
        lyricsLoading = true
        val remote = if (id > 0) runCatching { lyricRepo.load(id) }.getOrNull() else null
        // R-245：逐字优先——内嵌 YRC 比在线的整行歌词更优先；在线有逐字才用在线的
        lyrics = when {
            hasEmbedded && (remote == null || !remote.wordByWord) ->
                cn.mmusic.app.data.model.LyricParser.parse(embeddedYrc, embedded)
            else -> remote
        }
        lyricsLoading = false
        commentCount = if (id > 0) commentRepo.total(id) else 0
    }

    // 听书 / Z家音频片头片尾自动跳过：使用共享 SkipSettings/SkipPolicy，与影视同一套规则。
    LaunchedEffect(skipModule) {
        val active = skipModule ?: return@LaunchedEffect
        while (isActive) {
            delay(1000)
            val s = Playback.state.value
            if (!s.isPlaying) continue
            val track = s.track ?: continue
            val trackModule = when {
                track.isXimalaya -> SkipModule.AUDIOBOOK
                track.isDirect -> SkipModule.ZJIA
                else -> continue
            }
            if (trackModule != active) continue
            val intro = SkipSettings.intro(context, active)
            val outro = SkipSettings.outro(context, active)
            val pos = Playback.positionMs.value
            if (SkipPolicy.shouldSkipOutro(pos, s.durationMs, outro)) {
                // 直链队列到最后一首时不回绕到第一首；听书继续沿用原有“加载下一页”逻辑。
                val hasNext = if (active == SkipModule.ZJIA) {
                    s.index < Playback.queueTracks.value.lastIndex
                } else {
                    true
                }
                if (ContinuousPolicy.autoNextEpisode(hasNext, AppConfig.defaults.continuousPlayback)) {
                    Playback.next()
                } else {
                    Playback.togglePlayPause()
                }
            } else {
                SkipPolicy.introSeekTarget(pos, intro)?.let { Playback.seekTo(it) }
            }
        }
    }

    // 视频全屏：直接整页替换（避免普通播放控件盖在画面上）
    if (showFullscreenVideo && state.isVideo) {
        FullscreenVideoPage(onExit = { showFullscreenVideo = false })
        return
    }

    Box(Modifier.fillMaxSize()) {
        // 背景用封面本身：歌词页保持清晰大图，其它页面只轻微模糊；
        // 统一降饱和度 + 压暗，避免背景抢主体（R-151）
        if (!SkinPackBackdrop(Modifier.fillMaxSize(), scrim = 0.58f)) {
            AppCover(
                url = coverUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                colorFilter = androidx.compose.ui.graphics.ColorFilter.colorMatrix(
                    androidx.compose.ui.graphics.ColorMatrix().apply {
                        setToSaturation(if (showLyrics) 0.55f else 0.45f)
                    },
                ),
                modifier = Modifier
                    .fillMaxSize()
                    .then(if (showLyrics) Modifier else Modifier.blur(10.dp)),
            )
        }
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(
                    listOf(
                        Color.Black.copy(alpha = if (showLyrics) 0.45f else 0.34f),
                        Color.Black.copy(alpha = 0.58f),
                        gradient[2].copy(alpha = 0.82f),
                    ),
                ),
            ),
        )

        Column(Modifier.fillMaxSize()) {
            TopBar(
                onBack = onBack,
                title = state.track?.name,
                artist = state.track?.artistsText,
            )

            Box(Modifier.weight(1f).fillMaxWidth()) {
                when {
                    showLyrics && !isAudiobook -> Column(Modifier.fillMaxSize().clickable { showLyrics = false }) {
                        when {
                            lyricsLoading -> CenterSpinner()
                            lyrics == null || lyrics!!.lines.isEmpty() -> Box(
                                Modifier.fillMaxSize(),
                                contentAlignment = Alignment.Center,
                            ) { Text("暂无歌词", color = cn.mmusic.app.ui.theme.TextOnDark) }
                            else -> LyricsPane(lyrics!!, position, Modifier.weight(1f))
                        }
                    }

                    state.isVideo && !showMv -> VideoPane(
                        coverUrl = state.track?.al?.picUrl,
                        onFullscreen = { showFullscreenVideo = true },
                    )

                    else -> VinylPane(
                        coverUrl = coverUrl,
                        isPlaying = state.isPlaying,
                        onClick = {
                            when {
                                isAudiobook -> showQueue = true
                                isDirect -> showQueue = true
                                else -> showLyrics = true
                            }
                        },
                        onSwipeUp = { showQueue = true },
                        clickHint = when {
                            isAudiobook -> "点击看章节"
                            isDirect -> "点击看播放列表"
                            else -> "点击看歌词"
                        },
                    )
                }
            }

            SongInfoRow(
                albumId = state.track?.al?.id,
                onOpenAlbum = { id -> if (isAudiobook) onOpenListenAlbum(id) else onOpenAlbum(id) },
                commentCount = if (isDirect) directCommentCount else commentCount,
                liked = when {
                    isDirect -> isDirectFavorite
                    isAudiobook -> isListenFavorite
                    else -> state.track?.id?.let { likedIds.contains(it) } == true
                },
                onToggleLike = {
                    if (isDirect) {
                        val track = state.track?.takeIf { it.isDirect } ?: return@SongInfoRow
                        val entry = cn.mmusic.app.data.zjia.ZJiaFavoriteEntry.fromAudio(track) ?: return@SongInfoRow
                        val added = cn.mmusic.app.data.zjia.ZJiaFavoriteStore.toggle(context, entry)
                        android.widget.Toast.makeText(
                            context,
                            if (added) "已收藏" else "已取消收藏",
                            android.widget.Toast.LENGTH_SHORT,
                        ).show()
                    } else if (isAudiobook) {
                        val album = listenFavoriteAlbum ?: return@SongInfoRow
                        val added = ListenFavoritesStore.toggle(context, album)
                        android.widget.Toast.makeText(
                            context,
                            if (added) "已收藏专辑" else "已取消收藏",
                            android.widget.Toast.LENGTH_SHORT,
                        ).show()
                    } else {
                        val id = state.track?.id ?: return@SongInfoRow
                        if (!cn.mmusic.app.data.api.CookieStore(context).isLoggedIn) {
                            android.widget.Toast.makeText(
                                context,
                                "请先登录后再收藏歌曲",
                                android.widget.Toast.LENGTH_SHORT,
                            ).show()
                        } else {
                            scope.launch {
                                cn.mmusic.app.data.api.LikedStore.toggle(id).onFailure {
                                    android.widget.Toast.makeText(
                                        context,
                                        "操作失败：${it.message ?: "网络异常"}",
                                        android.widget.Toast.LENGTH_SHORT,
                                    ).show()
                                }
                            }
                        }
                    }
                },
                onOpenComments = {
                    if (isDirect) {
                        state.track?.directUrl?.let(onOpenZJiaComments)
                    } else if (isAudiobook) {
                        state.track?.id?.let(onOpenListenComments)
                    } else {
                        onOpenComments()
                    }
                },
                onOpenWiki = {
                    if (!isAudiobook && !isDirect) state.track?.let { onOpenWiki(it.id, it.name) }
                },
                onOpenQuality = { if (capabilities.quality && !isDirect) showQuality = true },
                hasMv = !isAudiobook && !isDirect && mvId != null && !state.isVideo,
                onOpenMv = { showMv = true },
                // R-488：歌词按钮必须真正切换歌词页；之前漏传回调导致第五个图标是 no-op
                lyricsOn = showLyrics,
                onToggleLyrics = { if (!isDirect) showLyrics = !showLyrics },
                canDownload = !isDirect && state.track?.id != null && state.track!!.id > 0 && !state.isVideo,
                onCopyUrl = if (isAudiobook) null else state.playingUrl?.let { { copyPlayingUrl(context) } },
                onDownload = {
                    val track = state.track ?: return@SongInfoRow
                    Downloads.enqueue(context, track, Settings.quality)
                    android.widget.Toast.makeText(context, "已加入下载", android.widget.Toast.LENGTH_SHORT).show()
                },
                isAudiobook = isAudiobook,
                isDirect = isDirect,
                hasChapters = state.chapters.isNotEmpty(),
                onOpenChapters = { showChapters = true },
            )

            // R-467：复用共享 ThinSeekBar，音乐/听书/影视同一套进度控件
            ThinSeekBar(
                value = position.toFloat(),
                valueRange = 0f..state.durationMs.coerceAtLeast(1L).toFloat(),
                onValueChange = { Playback.seekTo(it.toLong()) },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp),
                activeColor = cn.mmusic.app.ui.theme.TextOnDark,
                trackColor = cn.mmusic.app.ui.theme.TextOnDark.copy(alpha = 0.12f),
                bufferedFraction = (state.bufferedMs.toFloat() / state.durationMs.coerceAtLeast(1L).toFloat())
                    .coerceIn(0f, 1f),
                bufferedColor = Color(0x55FFFFFF),
            )

            Row(
                Modifier.fillMaxWidth().padding(horizontal = 24.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(formatPlayerTime(position), style = MaterialTheme.typography.labelSmall, color = cn.mmusic.app.ui.theme.TextOnDark)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (capabilities.quality && !isDirect) {
                        Text(
                            text = QualityLevels.label(state.actualLevel ?: Settings.quality),
                            style = MaterialTheme.typography.labelSmall,
                            color = cn.mmusic.app.ui.theme.TextOnDark,
                        )
                    }
                    // R-430：共享倍速入口（能力表控制：音乐/听书支持倍速）
                    if (capabilities.speed) {
                        Text(
                            text = " · " + cn.mmusic.app.playback.PlaybackSpeed.label(speed),
                            style = MaterialTheme.typography.labelSmall,
                            color = cn.mmusic.app.ui.theme.TextOnDark,
                            modifier = Modifier
                                .clickable { showSpeed = true }
                                .padding(horizontal = 4.dp, vertical = 2.dp),
                        )
                    }
                }
                Text(formatPlayerTime(state.durationMs), style = MaterialTheme.typography.labelSmall, color = cn.mmusic.app.ui.theme.TextOnDark)
            }

            if (capabilities.skip && skipModule != null) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 2.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        SkipIntroButton(
                            module = skipModule,
                            size = 36.dp,
                            textSize = 13.sp,
                            slot = "movie-intro",
                            icon = Icons.Default.Timer,
                            onDialogClose = {
                                introSkipSeconds = SkipSettings.intro(context, skipModule)
                            },
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("片头 ${introSkipSeconds}秒", style = MaterialTheme.typography.labelSmall, color = cn.mmusic.app.ui.theme.TextOnDark)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("片尾 ${outroSkipSeconds}秒", style = MaterialTheme.typography.labelSmall, color = cn.mmusic.app.ui.theme.TextOnDark)
                        Spacer(Modifier.width(6.dp))
                        SkipOutroButton(
                            module = skipModule,
                            size = 36.dp,
                            textSize = 13.sp,
                            slot = "movie-outro",
                            icon = Icons.Default.Timer,
                            onDialogClose = {
                                outroSkipSeconds = SkipSettings.outro(context, skipModule)
                            },
                        )
                    }
                }
            }

            ControlsRow(
                isPlaying = state.isPlaying,
                loading = state.loading,
                repeatOne = state.repeatOne,
                onRepeat = { Playback.toggleRepeatMode() },
                onPrev = { Playback.previous() },
                onToggle = { Playback.togglePlayPause() },
                onNext = { Playback.next() },
                onQueue = { showQueue = true },
            )

            state.error?.let {
                PlaybackErrorBar(
                    message = it,
                    actionLabel = "重试",
                    onAction = { Playback.retryCurrent() },
                    onDark = true,
                    centered = true,
                    modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp),
                )
            }
        }
    }

    if (showChapters) {
        cn.mmusic.app.ui.components.ChapterSheet(
            visible = true,
            chapters = state.chapters,
            currentPositionMs = position,
            onSeek = { chapter ->
                Playback.seekTo(chapter.startMs)
                showChapters = false
            },
            onDismiss = { showChapters = false },
        )
    }

    if (showQueue) {
        cn.mmusic.app.ui.components.PlayQueueSheet(
            sheetState = sheetState,
            queue = queue,
            history = history,
            currentTrackId = state.track?.id,
            currentIndex = state.index,
            onDismiss = { showQueue = false },
            isAudiobook = isAudiobook,
            onJump = { i ->
                Playback.jumpTo(i)
                showQueue = false
            },
            onRemove = { i -> Playback.removeFromQueue(i) },
            onPlayHistory = { i ->
                Playback.playQueue(history, i)
                showQueue = false
            },
            onDownload = { track ->
                cn.mmusic.app.player.Downloads.enqueue(context, track, cn.mmusic.app.data.Settings.quality)
            },
            onDownloadAll = { showDownloadAll = true },
            onPlayNext = { track -> Playback.insertNext(track) },
            onDeleteDownload = { track ->
                cn.mmusic.app.player.Downloads.remove(context, track.id, track.source)
            },
            isDirect = isDirect,
            showDownload = !isDirect,
        )
    }

    if (mvFullscreen) {
        MvFullscreenPlayer(
            title = state.track?.name.orEmpty(),
            artist = state.track?.artistsText.orEmpty(),
            playing = state.isPlaying,
            onToggle = { Playback.togglePlayPause() },
            onExit = { mvFullscreen = false },
            onClose = {
                mvFullscreen = false
                showMv = false
                Playback.stopMv()
            },
            onDownload = mvId?.takeIf { it > 0 }?.let { id ->
                {
                    enqueueMvDownload(
                        context = context,
                        mvId = id,
                        name = state.track?.name.orEmpty(),
                        artist = state.track?.artistsText.orEmpty(),
                        coverUrl = state.track?.al?.picUrl,
                    )
                }
            },
        )
    }

    if (showMv && !mvFullscreen) {
        ModalBottomSheet(
            onDismissRequest = {
                showMv = false
                mvFullscreen = false
                Playback.stopMv()
            },
            sheetState = sheetState,
            containerColor = Color(0xFF151515),
        ) {
            MvPreview(
                title = state.track?.name.orEmpty(),
                artist = state.track?.artistsText.orEmpty(),
                playing = state.isPlaying,
                onToggle = { Playback.togglePlayPause() },
                onFullscreen = { mvFullscreen = true },
                onClose = {
                    mvFullscreen = false
                    showMv = false
                    Playback.stopMv()
                },
                onDownload = mvId?.takeIf { it > 0 }?.let { id ->
                    {
                        enqueueMvDownload(
                            context = context,
                            mvId = id,
                            name = state.track?.name.orEmpty(),
                            artist = state.track?.artistsText.orEmpty(),
                            coverUrl = state.track?.al?.picUrl,
                        )
                    }
                },
            )
        }
    }

    if (showDownloadAll) {
        AlertDialog(
            onDismissRequest = { showDownloadAll = false },
            title = { Text(if (isAudiobook) "下载全部章节" else "下载全部") },
            text = {
                Text(
                    if (isAudiobook) "将下载队列中 ${queue.size} 集听书；目录里已有相同 id 的文件会自动跳过。"
                    else "将下载队列中 ${queue.size} 首歌曲；目录里已有相同 id 的文件会自动跳过。",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showDownloadAll = false
                    queue.forEach { track ->
                        cn.mmusic.app.player.Downloads.enqueue(context, track, cn.mmusic.app.data.Settings.quality)
                    }
                }) { Text("下载") }
            },
            dismissButton = {
                TextButton(onClick = { showDownloadAll = false }) { Text("取消") }
            },
        )
    }

    if (showQuality && capabilities.quality) {
        QualityDialog(
            actualLevel = state.actualLevel,
            hint = state.qualityHint,
            onDismiss = { showQuality = false },
        )
    }
    if (showSpeed) {
        SpeedDialog(current = speed, onDismiss = { showSpeed = false })
    }
}

@Composable
private fun TopBar(onBack: () -> Unit, title: String?, artist: String?) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onBack) {
            Icon(Icons.Default.KeyboardArrowDown, contentDescription = "收起", tint = cn.mmusic.app.ui.theme.TextOnDark, modifier = Modifier.size(30.dp))
        }
        Column(
            Modifier.weight(1f),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                title.orEmpty(),
                style = MaterialTheme.typography.titleSmall,
                color = cn.mmusic.app.ui.theme.TextOnDark,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!artist.isNullOrBlank()) {
                Text(
                    artist,
                    style = MaterialTheme.typography.labelSmall,
                    color = cn.mmusic.app.ui.theme.TextOnDark.copy(alpha = 0.7f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(Modifier.size(48.dp))
    }
}

/** 金属杆：沿杆方向做横向渐变，模拟圆柱高光 + 一点投影 */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.metalRod(
    a: androidx.compose.ui.geometry.Offset,
    b: androidx.compose.ui.geometry.Offset,
    w: Float,
) {
    val d = b - a
    val len = d.getDistance()
    if (len <= 0.01f) return
    val unit = d / len
    val perp = androidx.compose.ui.geometry.Offset(-unit.y, unit.x)

    // 投影
    drawLine(
        color = Color(0x40000000),
        start = a + androidx.compose.ui.geometry.Offset(w * 0.12f, w * 0.2f),
        end = b + androidx.compose.ui.geometry.Offset(w * 0.12f, w * 0.2f),
        strokeWidth = w * 1.02f,
        cap = StrokeCap.Round,
    )
    // 金属渐变
    val brush = Brush.linearGradient(
        colors = listOf(
            Color(0xFF6E757D),
            Color(0xFFD9E1E8),
            Color(0xFFFFFFFF),
            Color(0xFFC3CCD4),
            Color(0xFF666D75),
        ),
        start = a - perp * (w * 0.55f),
        end = a + perp * (w * 0.55f),
    )
    drawLine(brush = brush, start = a, end = b, strokeWidth = w, cap = StrokeCap.Round)
}

/** 深色金属杆：沿杆方向画梯形，横向渐变模拟圆柱反光 */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.metalRod(
    a: androidx.compose.ui.geometry.Offset,
    b: androidx.compose.ui.geometry.Offset,
    w0: Float,
    w1: Float,
    colors: List<Color>,
) {
    val d = b - a
    val len = d.getDistance()
    if (len < 1f) return
    val ang = Math.toDegrees(kotlin.math.atan2(d.y, d.x).toDouble()).toFloat()
    // 投影
    drawLine(
        color = Color(0x66000000),
        start = a + androidx.compose.ui.geometry.Offset(w0 * 0.10f, w0 * 0.22f),
        end = b + androidx.compose.ui.geometry.Offset(w0 * 0.10f, w0 * 0.22f),
        strokeWidth = w0 * 1.02f,
        cap = StrokeCap.Round,
    )
    rotate(degrees = ang, pivot = a) {
        val path = androidx.compose.ui.graphics.Path().apply {
            moveTo(a.x, a.y - w0 / 2)
            lineTo(a.x + len, a.y - w1 / 2)
            lineTo(a.x + len, a.y + w1 / 2)
            lineTo(a.x, a.y + w0 / 2)
            close()
        }
        drawPath(
            path = path,
            brush = Brush.verticalGradient(
                colors = colors,
                startY = a.y - w0 / 2,
                endY = a.y + w0 / 2,
            ),
        )
    }
}

/** 深色金属配色（从暗到高光再到暗） */
private val MetalDark = listOf(
    Color(0xFF1A1D22),
    Color(0xFF3A3F46),
    Color(0xFF70767E),
    Color(0xFFBAC1CA),
    Color(0xFFE2E9F2),
    Color(0xFF969DA6),
    Color(0xFF4A4F56),
    Color(0xFF1E2126),
)

/** 本地视频：把 ExoPlayer 的画面输出到 SurfaceView（只在这一页可见） */
@Composable
private fun VideoPane(coverUrl: String? = null, onFullscreen: () -> Unit = {}) {
    // R-206：视频封面。播放器出画面后隐藏；离线/加载失败时停在封面上，没有封面则用默认图
    var firstFrame by remember { androidx.compose.runtime.mutableStateOf(false) }
    val videoPlayer = Playback.exoPlayer
    androidx.compose.runtime.DisposableEffect(videoPlayer) {
        val listener = object : androidx.media3.common.Player.Listener {
            override fun onRenderedFirstFrame() {
                firstFrame = true
            }
        }
        videoPlayer?.addListener(listener)
        onDispose { videoPlayer?.removeListener(listener) }
    }
    // 首帧出来前盖着封面；离线/解码失败时一直停在封面上（没有封面就用默认图）
    val coverVisible = !firstFrame
    // R-138：内嵌视频画面上的横向拖动快退/快进
    cn.mmusic.app.ui.components.VideoSeekBox(
        player = { Playback.exoPlayer },
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp)
            .aspectRatio(16f / 9f),
    ) {
    Box(
        Modifier
            .fillMaxSize()
            .clip(androidx.compose.foundation.shape.RoundedCornerShape(12.dp))
            .background(Color.Black),
    ) {
        androidx.compose.ui.viewinterop.AndroidView(
            factory = { ctx ->
                android.view.SurfaceView(ctx).also { sv ->
                    sv.holder.addCallback(object : android.view.SurfaceHolder.Callback {
                        override fun surfaceCreated(holder: android.view.SurfaceHolder) {
                            Playback.bindVideoSurface(sv)
                        }

                        override fun surfaceChanged(holder: android.view.SurfaceHolder, format: Int, width: Int, height: Int) {
                            Playback.bindVideoSurface(sv)
                        }

                        override fun surfaceDestroyed(holder: android.view.SurfaceHolder) {
                            Playback.bindVideoSurface(null)
                        }
                    })
                }
            },
            modifier = Modifier.fillMaxSize(),
        )
        if (coverVisible) {
            if (!coverUrl.isNullOrBlank()) {
                cn.mmusic.app.ui.components.AppCover(
                    url = coverUrl,
                    contentDescription = null,
                    contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Box(
                    Modifier.fillMaxSize().background(Color(0xFF14161A)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Default.PlayArrow,
                        contentDescription = "视频",
                        tint = Color(0x66FFFFFF),
                        modifier = Modifier.size(56.dp),
                    )
                }
            }
        }
        // 右下角全屏按钮，不遮挡画面主体
        Row(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(8.dp)
                .clip(androidx.compose.foundation.shape.RoundedCornerShape(20.dp))
                .background(Color(0x99000000))
                .clickable(onClick = onFullscreen)
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                Icons.Default.Fullscreen,
                contentDescription = "全屏播放",
                tint = cn.mmusic.app.ui.theme.TextOnDark,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(4.dp))
            Text("全屏", style = MaterialTheme.typography.labelSmall, color = cn.mmusic.app.ui.theme.TextOnDark)
        }
    }
    }
}

@Composable
private fun VinylPane(
    coverUrl: String?,
    isPlaying: Boolean,
    onClick: () -> Unit,
    onSwipeUp: () -> Unit = {},
    clickHint: String = "点击看歌词",
) {
    var angle by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(isPlaying) {
        if (!isPlaying) return@LaunchedEffect
        var last = 0L
        while (isActive) {
            withFrameNanos { now ->
                if (last != 0L) {
                    angle = (angle + (now - last) / 1_000_000_000f * DEGREE_PER_SECOND) % 360f
                }
                last = now
            }
        }
    }
    // 唱针：播放时落下，暂停时抬起
    val armAngle by animateFloatAsState(
        targetValue = if (isPlaying) 0f else -17f,
        animationSpec = tween(600),
        label = "tonearm",
    )

    // 设计稿尺寸（单位 dp）：360 x 420，盘半径 110
    val boxW = 360.dp
    val boxH = 420.dp
    val rDp = 110.dp
    val cxDp = 169.dp
    val cyDp = 220.dp
    val coverDp = 96.8.dp

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        var dragAccum by remember { mutableFloatStateOf(0f) }
        Box(
            Modifier
                .size(boxW, boxH)
                // 手势优先于点击：先消费横向拖动，剩下的才算点击
                .pointerInput(Unit) {
                    val threshold = 64.dp.toPx()
                    detectHorizontalDragGestures(
                        onDragStart = { dragAccum = 0f },
                        onHorizontalDrag = { _, dragAmount -> dragAccum += dragAmount },
                        onDragEnd = {
                            when {
                                // 右滑 → 下一首；左滑 → 上一首
                                dragAccum > threshold -> Playback.next()
                                dragAccum < -threshold -> Playback.previous()
                            }
                            dragAccum = 0f
                        },
                        onDragCancel = { dragAccum = 0f },
                    )
                }
                .pointerInput(Unit) {
                    // 向上滑动打开播放列表（R-161）
                    var acc = 0f
                    detectVerticalDragGestures(
                        onDragStart = { acc = 0f },
                        onVerticalDrag = { _, dy -> acc += dy },
                        onDragEnd = {
                            if (acc < -60.dp.toPx()) onSwipeUp()
                            acc = 0f
                        },
                        onDragCancel = { acc = 0f },
                    )
                }
                .clickable(onClick = onClick),
        ) {
            // ---------------- 静止层：托盘 + 黑胶 + 反光 + 唱臂 ----------------
            Canvas(Modifier.fillMaxSize()) {
                val R = rDp.toPx()
                val cx = cxDp.toPx()
                val cy = cyDp.toPx()
                val c = androidx.compose.ui.geometry.Offset(cx, cy)
                val PR = R * 1.075f

                // 托盘投影
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(Color(0xD9000000), Color(0x00000000)),
                        center = c + androidx.compose.ui.geometry.Offset(0f, R * 0.06f),
                        radius = PR * 1.12f,
                    ),
                    radius = PR * 1.12f,
                    center = c + androidx.compose.ui.geometry.Offset(0f, R * 0.06f),
                )
                // 托盘
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(Color(0xFF33373D), Color(0xFF24272C)),
                        center = c,
                        radius = PR,
                    ),
                    radius = PR,
                    center = c,
                )
                // 托盘车纹
                for (i in 0 until 14) {
                    val rr = PR * (0.955f - i * 0.0042f)
                    drawCircle(
                        color = Color(0x14FFFFFF),
                        radius = rr,
                        center = c,
                        style = Stroke(width = 1f),
                    )
                }
                drawCircle(
                    color = Color(0x22C0C4CA),
                    radius = PR,
                    center = c,
                    style = Stroke(width = 1.4f),
                )

                // 托盘上的圆点环
                val dotR = R * 1.035f
                for (k in 0 until 72) {
                    val a = 2 * Math.PI * k / 72
                    drawCircle(
                        color = Color(0xCDD2D6DC),
                        radius = 1.35f,
                        center = androidx.compose.ui.geometry.Offset(
                            cx + dotR * kotlin.math.cos(a).toFloat(),
                            cy + dotR * kotlin.math.sin(a).toFloat(),
                        ),
                    )
                }

                // 黑胶本体
                drawCircle(Color.Black, radius = R, center = c)
                val grooves = 130
                for (i in 0 until grooves) {
                    val t = i / grooves.toFloat()
                    val rr = R * (0.46f + t * 0.52f)
                    drawCircle(
                        color = Color.White.copy(alpha = 0.020f + 0.024f * t),
                        radius = rr,
                        center = c,
                        style = Stroke(width = 1f),
                    )
                }

                // ---------- 反光（固定光源，不随封面转） ----------
                val discPath = androidx.compose.ui.graphics.Path().apply {
                    addOval(
                        androidx.compose.ui.geometry.Rect(
                            center = c,
                            radius = R,
                        ),
                    )
                }
                clipPath(discPath) {
                    // 左上主光
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(Color(0x42FFFFFF), Color(0x00FFFFFF)),
                            center = androidx.compose.ui.geometry.Offset(cx - R * 0.55f, cy - R * 0.75f),
                            radius = R * 1.25f,
                        ),
                        radius = R * 1.25f,
                        center = androidx.compose.ui.geometry.Offset(cx - R * 0.55f, cy - R * 0.75f),
                    )
                    // 斜向镜面带：在旋转坐标系里用纵向渐变，边缘自然过渡
                    rotate(degrees = 128f, pivot = c) {
                        val bandH = R * 0.30f
                        drawRect(
                            brush = Brush.verticalGradient(
                                colors = listOf(
                                    Color(0x00FFFFFF),
                                    Color(0x0EFFFFFF),
                                    Color(0x1FFFFFFF),
                                    Color(0x0EFFFFFF),
                                    Color(0x00FFFFFF),
                                ),
                                startY = c.y - bandH / 2f,
                                endY = c.y + bandH / 2f,
                            ),
                            topLeft = androidx.compose.ui.geometry.Offset(c.x - R, c.y - bandH / 2f),
                            size = androidx.compose.ui.geometry.Size(R * 2f, bandH),
                        )
                    }
                    // 右下反弹光
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(Color(0x14FFFFFF), Color(0x00FFFFFF)),
                            center = androidx.compose.ui.geometry.Offset(cx + R * 0.55f, cy + R * 0.65f),
                            radius = R * 0.95f,
                        ),
                        radius = R * 0.95f,
                        center = androidx.compose.ui.geometry.Offset(cx + R * 0.55f, cy + R * 0.65f),
                    )
                }
                drawCircle(
                    color = Color(0x22E2E5EA),
                    radius = R,
                    center = c,
                    style = Stroke(width = 1.4f),
                )

                // ---------- 唱臂（全部按盘半径 R 推导） ----------
                val bp = androidx.compose.ui.geometry.Offset(cx + R * 1.42f, cy - R * 0.86f)
                val baseR = R * 0.245f
                val P0 = androidx.compose.ui.geometry.Offset(bp.x + R * 0.02f, bp.y + R * 0.06f)
                val K = androidx.compose.ui.geometry.Offset(cx + R * 1.42f, cy - R * 0.20f)
                val deg30 = Math.toRadians(30.0)
                val T = androidx.compose.ui.geometry.Offset(
                    cx + (R * 0.74f * kotlin.math.cos(deg30).toFloat()),
                    cy + (R * 0.74f * kotlin.math.sin(deg30).toFloat()),
                )

                rotate(degrees = armAngle, pivot = bp) {
                    // 底座盘
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(Color(0xFF4A4E55), Color(0xFF2A2D32)),
                            center = bp - androidx.compose.ui.geometry.Offset(baseR * 0.3f, baseR * 0.3f),
                            radius = baseR * 1.4f,
                        ),
                        radius = baseR,
                        center = bp,
                    )
                    drawCircle(Color(0x50C8CCD2), radius = baseR, center = bp, style = Stroke(width = 1.6f))
                    drawCircle(Color(0x30000000), radius = baseR * 0.85f, center = bp, style = Stroke(width = 1f))
                    // 三颗螺丝
                    for (k in 0 until 3) {
                        val a = Math.toRadians(200.0 + 120 * k)
                        val sp = androidx.compose.ui.geometry.Offset(
                            bp.x + baseR * 0.82f * kotlin.math.cos(a).toFloat(),
                            bp.y + baseR * 0.82f * kotlin.math.sin(a).toFloat(),
                        )
                        drawCircle(Color(0xFFB6B8BE), radius = R * 0.022f, center = sp)
                        drawCircle(Color(0xFF60646A), radius = R * 0.009f, center = sp)
                    }
                    // 配重
                    val cw = androidx.compose.ui.geometry.Offset(bp.x, bp.y - baseR * 0.94f)
                    drawRoundRect(
                        brush = Brush.horizontalGradient(
                            listOf(Color(0xFF6E737A), Color(0xFFC6C9CF), Color(0xFF7A7F86)),
                        ),
                        topLeft = androidx.compose.ui.geometry.Offset(cw.x - R * 0.096f, cw.y - R * 0.147f),
                        size = androidx.compose.ui.geometry.Size(R * 0.192f, R * 0.272f),
                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(R * 0.034f, R * 0.034f),
                    )
                    for (i in 0 until 8) {
                        val yy = cw.y - R * 0.12f + i * R * 0.03f
                        drawLine(
                            color = Color(0x66000000),
                            start = androidx.compose.ui.geometry.Offset(cw.x - R * 0.096f, yy),
                            end = androidx.compose.ui.geometry.Offset(cw.x + R * 0.096f, yy),
                            strokeWidth = 1f,
                        )
                    }
                    // 轴承
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(Color(0xFFD2D5DA), Color(0xFF8A9096)),
                            center = bp - androidx.compose.ui.geometry.Offset(R * 0.03f, R * 0.03f),
                            radius = R * 0.14f,
                        ),
                        radius = R * 0.112f,
                        center = bp,
                    )
                    drawCircle(Color(0xFF4C5056), radius = R * 0.03f, center = bp)

                    // 两节杆
                    metalRod(P0, K, R * 0.055f, R * 0.048f, MetalDark)
                    metalRod(K, T, R * 0.048f, R * 0.038f, MetalDark)
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(Color(0xFFB9BFC8), Color(0xFF5A5F66)),
                            center = K - androidx.compose.ui.geometry.Offset(R * 0.01f, R * 0.01f),
                            radius = R * 0.05f,
                        ),
                        radius = R * 0.033f,
                        center = K,
                    )

                    // 头壳（沿臂方向）
                    val ux = (T.x - K.x) / (T - K).getDistance()
                    val uy = (T.y - K.y) / (T - K).getDistance()
                    val nx = -uy
                    val ny = ux
                    fun pp(a: Float, b: Float) = androidx.compose.ui.geometry.Offset(
                        T.x + ux * a + nx * b,
                        T.y + uy * a + ny * b,
                    )
                    val Lh = R * 0.215f
                    val w0h = R * 0.052f
                    val w1h = R * 0.036f
                    val shell = androidx.compose.ui.graphics.Path().apply {
                        val p1 = pp(0f, -w0h); val p2 = pp(Lh * 0.6f, -w1h)
                        val p3 = pp(Lh, -w1h * 0.75f); val p4 = pp(Lh, w1h * 0.75f)
                        val p5 = pp(Lh * 0.6f, w1h); val p6 = pp(0f, w0h)
                        moveTo(p1.x, p1.y); lineTo(p2.x, p2.y); lineTo(p3.x, p3.y)
                        lineTo(p4.x, p4.y); lineTo(p5.x, p5.y); lineTo(p6.x, p6.y); close()
                    }
                    drawPath(
                        shell,
                        brush = Brush.linearGradient(
                            colors = listOf(Color(0xFFE6EAEF), Color(0xFFB4BAC2)),
                            start = pp(0f, -w0h),
                            end = pp(0f, w0h),
                        ),
                    )
                    // 顶面凹槽
                    val slot = androidx.compose.ui.graphics.Path().apply {
                        val p1 = pp(Lh * 0.28f, -R * 0.023f); val p2 = pp(Lh * 0.72f, -R * 0.023f)
                        val p3 = pp(Lh * 0.72f, R * 0.023f); val p4 = pp(Lh * 0.28f, R * 0.023f)
                        moveTo(p1.x, p1.y); lineTo(p2.x, p2.y); lineTo(p3.x, p3.y); lineTo(p4.x, p4.y); close()
                    }
                    drawPath(slot, Color(0xFF9AA0A7))

                    // 提指杆（深色金属 + 反光）
                    metalRod(pp(Lh * 0.90f, R * 0.030f), pp(Lh * 1.08f, R * 0.112f), R * 0.036f, R * 0.027f, MetalDark)
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(Color(0xFFDDE3EA), Color(0xFF4E535A)),
                            center = pp(Lh * 1.08f, R * 0.112f),
                            radius = R * 0.03f,
                        ),
                        radius = R * 0.028f,
                        center = pp(Lh * 1.08f, R * 0.112f),
                    )

                    // 唱头（贴唱片一侧）
                    val cart = androidx.compose.ui.graphics.Path().apply {
                        val p1 = pp(Lh * 0.30f, -R * 0.046f); val p2 = pp(Lh * 0.86f, -R * 0.046f)
                        val p3 = pp(Lh * 0.86f, -R * 0.122f); val p4 = pp(Lh * 0.30f, -R * 0.122f)
                        moveTo(p1.x, p1.y); lineTo(p2.x, p2.y); lineTo(p3.x, p3.y); lineTo(p4.x, p4.y); close()
                    }
                    drawPath(cart, Color(0xFF26282C))
                    drawPath(
                        androidx.compose.ui.graphics.Path().apply {
                            val p1 = pp(Lh * 0.30f, -R * 0.046f); val p2 = pp(Lh * 0.86f, -R * 0.046f)
                            val p3 = pp(Lh * 0.86f, -R * 0.071f); val p4 = pp(Lh * 0.30f, -R * 0.071f)
                            moveTo(p1.x, p1.y); lineTo(p2.x, p2.y); lineTo(p3.x, p3.y); lineTo(p4.x, p4.y); close()
                        },
                        Color(0xFF42454A),
                    )
                    // 唱针
                    drawLine(
                        color = Color(0xFFE4E6EA),
                        start = pp(Lh * 0.80f, -R * 0.122f),
                        end = pp(Lh * 0.86f, -R * 0.183f),
                        strokeWidth = R * 0.011f,
                        cap = StrokeCap.Round,
                    )
                    drawCircle(
                        color = Color(0xFFF8FAFC),
                        radius = R * 0.012f,
                        center = pp(Lh * 0.86f, -R * 0.183f),
                    )
                }

            }

            // ---------------- 旋转层：只有封面在转 ----------------
            Box(
                Modifier
                    .size(coverDp)
                    .offset(
                        x = cxDp - coverDp / 2,
                        y = cyDp - coverDp / 2,
                    )
                    .graphicsLayer { rotationZ = angle },
            ) {
                // 标签下沉环
                Box(
                    Modifier.fillMaxSize().clip(CircleShape).background(Color(0xFF101012)),
                )
                cn.mmusic.app.ui.components.AppCover(
                    url = coverUrl,
                    contentDescription = "专辑封面",
                    modifier = Modifier.fillMaxSize().padding(3.dp).clip(CircleShape),
                )
                Box(
                    Modifier.fillMaxSize().clip(CircleShape).drawWithContent {
                        drawContent()
                        drawCircle(
                            color = Color.White.copy(alpha = 0.16f),
                            radius = size.minDimension / 2f - 1f,
                            style = Stroke(width = 1.2f),
                        )
                    },
                )
            }

            // 中心轴孔（不转）
            Box(
                Modifier
                    .size(12.dp)
                    .offset(x = cxDp - 6.dp, y = cyDp - 6.dp)
                    .clip(CircleShape)
                    .background(Color(0xFFC6C9CE)),
            )
            Box(
                Modifier
                    .size(5.dp)
                    .offset(x = cxDp - 2.5.dp, y = cyDp - 2.5.dp)
                    .clip(CircleShape)
                    .background(Color(0xFF6E7276)),
            )
        }

        Text(
            text = if (isPlaying) "播放中 · $clickHint" else "已暂停 · $clickHint",
            style = MaterialTheme.typography.bodySmall,
            color = cn.mmusic.app.ui.theme.TextOnDark,
            modifier = Modifier.padding(top = 2.dp),
        )
    }
}

@Composable
private fun Modifier.videoSeekSwipe(): Modifier {
    val context = androidx.compose.ui.platform.LocalContext.current
    val density = androidx.compose.ui.platform.LocalDensity.current.density
    var drag by remember { mutableFloatStateOf(0f) }
    var startedAt by remember { mutableLongStateOf(0L) }
    return pointerInput(Unit) {
        detectHorizontalDragGestures(
            onDragStart = {
                drag = 0f
                startedAt = android.os.SystemClock.elapsedRealtime()
            },
            onHorizontalDrag = { change, amount ->
                change.consume()
                drag += amount
            },
            onDragEnd = {
                val elapsed = (android.os.SystemClock.elapsedRealtime() - startedAt).coerceAtLeast(1L)
                val distanceDp = kotlin.math.abs(drag) / density.coerceAtLeast(0.1f)
                if (distanceDp >= 16f) {
                    // 距离决定基础秒数，速度再给一个加成：快滑跨得更远，慢滑更精细
                    val speedDpPerSec = distanceDp / (elapsed / 1000f)
                    val base = (distanceDp / 5f).roundToInt()
                    val speedBonus = (speedDpPerSec / 300f).roundToInt().coerceIn(0, 20)
                    val seconds = (base + speedBonus).coerceIn(2, 60)
                    val delta = if (drag > 0) seconds * 1000L else -seconds * 1000L
                    Playback.seekTo((Playback.positionMs.value + delta).coerceAtLeast(0))
                    android.widget.Toast.makeText(
                        context,
                        if (delta > 0) "前进 ${seconds} 秒" else "后退 ${seconds} 秒",
                        android.widget.Toast.LENGTH_SHORT,
                    ).show()
                }
                drag = 0f
            },
        )
    }
}

@Composable
private fun MvFullscreenPlayer(
    title: String,
    artist: String,
    playing: Boolean,
    onToggle: () -> Unit,
    onExit: () -> Unit,
    onClose: () -> Unit,
    /** R-255：当前歌曲 MV 可下载时给入口；null 则不显示（没有 mvId 时不能假装能下） */
    onDownload: (() -> Unit)? = null,
) {
    androidx.activity.compose.BackHandler { onExit() }
    val copyContext = androidx.compose.ui.platform.LocalContext.current
    val activity = androidx.activity.compose.LocalActivity.current
    val rootView = androidx.compose.ui.platform.LocalView.current
    var ratio by remember { mutableFloatStateOf(0f) }
    val player = Playback.exoPlayer

    DisposableEffect(player) {
        val listener = object : androidx.media3.common.Player.Listener {
            override fun onVideoSizeChanged(videoSize: androidx.media3.common.VideoSize) {
                if (videoSize.width > 0 && videoSize.height > 0) {
                    ratio = videoSize.width.toFloat() / videoSize.height
                }
            }
        }
        player?.addListener(listener)
        onDispose { player?.removeListener(listener) }
    }

    // 横屏视频转横屏，竖屏视频保持竖屏；退出全屏恢复原来的方向/系统栏
    DisposableEffect(activity) {
        val original = activity?.requestedOrientation
        val controller = activity?.window?.let {
            androidx.core.view.WindowCompat.getInsetsController(it, rootView)
        }
        controller?.systemBarsBehavior =
            androidx.core.view.WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller?.hide(androidx.core.view.WindowInsetsCompat.Type.systemBars())
        onDispose {
            runCatching {
                activity?.requestedOrientation =
                    original ?: android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            }
            controller?.show(androidx.core.view.WindowInsetsCompat.Type.systemBars())
        }
    }

    androidx.compose.runtime.LaunchedEffect(ratio) {
        if (ratio <= 0f) return@LaunchedEffect
        val orientation = if (ratio > 1.05f) {
            android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        } else {
            android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
        }
        runCatching { activity?.requestedOrientation = orientation }
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        Box(Modifier.fillMaxSize()) {
            androidx.compose.ui.viewinterop.AndroidView(
                factory = { ctx ->
                    androidx.media3.ui.PlayerView(ctx).apply {
                        useController = false
                        setPlayer(Playback.exoPlayer)
                    }
                },
                update = { view ->
                    // 全屏一律铺满：横屏视频不再左右留黑边，竖屏视频也不上下留边
                    view.resizeMode = androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                },
                modifier = Modifier.fillMaxSize(),
            )
            // PlayerView 自己会消费触摸，透明层专门接左右滑/点击
            Box(Modifier.fillMaxSize().videoSeekSwipe().clickable { onToggle() })
            if (!playing) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Icon(
                        Icons.Default.PlayArrow,
                        contentDescription = "播放",
                        tint = Color.White.copy(alpha = 0.85f),
                        modifier = Modifier.size(64.dp),
                    )
                }
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f).padding(start = 8.dp)) {
                Text(
                    title,
                    color = Color.White,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    artist,
                    color = Color.White.copy(alpha = 0.7f),
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            IconButton(onClick = { copyPlayingUrl(copyContext) }) {
                Icon(Icons.Default.ContentCopy, contentDescription = "复制播放地址", tint = Color.White)
            }
            if (onDownload != null) {
                IconButton(onClick = onDownload) {
                    Icon(Icons.Default.Download, contentDescription = "下载 MV", tint = Color.White)
                }
            }
            IconButton(onClick = onExit) {
                Icon(Icons.Default.Fullscreen, contentDescription = "退出全屏", tint = Color.White)
            }
            IconButton(onClick = onClose) {
                Icon(Icons.Default.Close, contentDescription = "关闭 MV", tint = Color.White)
            }
        }
    }
}

/** R-255：音频播放页里打开的 MV（预览/全屏）也能直接下载，落 Movies/mMusic/video */
private fun enqueueMvDownload(
    context: android.content.Context,
    mvId: Long,
    name: String,
    artist: String,
    coverUrl: String?,
) {
    if (mvId <= 0) {
        android.widget.Toast.makeText(context, "该 MV 缺少 id，无法下载", android.widget.Toast.LENGTH_SHORT).show()
        return
    }
    cn.mmusic.app.player.DownloadService.enqueue(
        context,
        cn.mmusic.app.data.DownloadQueue.Task(
            songId = 0,
            name = name,
            artist = artist,
            coverUrl = coverUrl,
            quality = "",
            kind = "video",
            vid = null,
            mvId = mvId,
        ),
    )
    android.widget.Toast.makeText(context, "已开始下载视频", android.widget.Toast.LENGTH_SHORT).show()
}

@Composable
private fun MvPreview(
    title: String,
    artist: String,
    playing: Boolean,
    onToggle: () -> Unit,
    onFullscreen: () -> Unit,
    onClose: () -> Unit,
    /** R-255：从音频播放页进 MV 时，顶部也要能直接下载这一支 MV */
    onDownload: (() -> Unit)? = null,
) {
    val copyContext = androidx.compose.ui.platform.LocalContext.current
    Column(Modifier.fillMaxWidth().padding(bottom = 20.dp)) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    artist,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            IconButton(onClick = { copyPlayingUrl(copyContext) }) {
                Icon(
                    Icons.Default.ContentCopy,
                    contentDescription = "复制播放地址",
                    tint = MaterialTheme.colorScheme.onBackground,
                )
            }
            if (onDownload != null) {
                IconButton(onClick = onDownload) {
                    Icon(
                        Icons.Default.Download,
                        contentDescription = "下载 MV",
                        tint = MaterialTheme.colorScheme.onBackground,
                    )
                }
            }
            IconButton(onClick = onFullscreen) {
                Icon(Icons.Default.Fullscreen, contentDescription = "全屏", tint = MaterialTheme.colorScheme.onBackground)
            }
            IconButton(onClick = onClose) {
                Icon(Icons.Default.Close, contentDescription = "关闭 MV", tint = MaterialTheme.colorScheme.onBackground)
            }
        }
        Box(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(10.dp))
                .background(Color.Black),
        ) {
            androidx.compose.ui.viewinterop.AndroidView(
                factory = { ctx ->
                    androidx.media3.ui.PlayerView(ctx).apply {
                        useController = false
                        setPlayer(Playback.exoPlayer)
                    }
                },
                modifier = Modifier.fillMaxSize(),
            )
            Box(Modifier.fillMaxSize().videoSeekSwipe().clickable { onToggle() })
            if (!playing) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Icon(
                        Icons.Default.PlayArrow,
                        contentDescription = "播放",
                        tint = Color.White.copy(alpha = 0.85f),
                        modifier = Modifier.size(56.dp),
                    )
                }
            }
        }
        Text(
            artist,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        )
    }
}

@Composable
private fun SongInfoRow(
    albumId: Long? = null,
    onOpenAlbum: (Long) -> Unit = {},
    commentCount: Int,
    liked: Boolean,
    onToggleLike: () -> Unit,
    onOpenComments: () -> Unit,
    onOpenQuality: () -> Unit,
    onOpenWiki: () -> Unit,
    lyricsOn: Boolean,
    onToggleLyrics: () -> Unit,
    hasMv: Boolean = false,
    onOpenMv: () -> Unit = {},
    canDownload: Boolean = false,
    onDownload: () -> Unit = {},
    /** R-260：在线播放时在图标行最后加「复制播放地址」；本地/无地址时为 null */
    onCopyUrl: (() -> Unit)? = null,
    /** R-465：听书只保留收藏(专辑)/评论/下载/专辑入口，隐藏音乐专属动作 */
    isAudiobook: Boolean = false,
    /** Z家直链：没有网易收藏/歌词/音质/百科/伴奏；保留本机收藏（R-591）、评论、章节、复制地址。 */
    isDirect: Boolean = false,
    hasChapters: Boolean = false,
    onOpenChapters: () -> Unit = {},
) {
    val vocalScope = rememberCoroutineScope()
    val vocalContext = androidx.compose.ui.platform.LocalContext.current
    // 0 = 关，1 = 本地人声消除，2 = 官方伴奏版（R-168）
    var vocalMode by remember { mutableIntStateOf(if (cn.mmusic.app.data.Settings.vocalCancel) 1 else 0) }
    val vocalCancel = vocalMode != 0
    // R-227：图标数量随数据变化（专辑/下载/MV 可选），整行按实际内容居中；
    // 内容超出屏幕时才退化为横向滚动，不写死行宽。
    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth()) {
        val baseActions = when {
            isDirect -> 2
            isAudiobook -> 2
            else -> 6
        }
        val iconCount = baseActions +
            (if (!isDirect && albumId != null && albumId > 0) 1 else 0) +
            (if (canDownload) 1 else 0) +
            (if (!isDirect && !isAudiobook && hasMv) 1 else 0) +
            (if (hasChapters) 1 else 0) +
            (if (!isAudiobook && onCopyUrl != null) 1 else 0)
        val gap = 2.dp
        val available = (maxWidth - 16.dp).coerceAtLeast(0.dp)
        // R-264：图标最多 9 个（专辑/下载/MV/复制都在），固定 40dp 会顶出屏幕；
        // 这里按可用宽度自动缩格子，保证一排全部可见；实在放不下（<30dp/个）才退化成横向滚动。
        val box = if (iconCount > 0) {
            ((available - gap * (iconCount - 1)) / iconCount.toFloat()).coerceIn(30.dp, 40.dp)
        } else {
            40.dp
        }
        val fits = box * iconCount + gap * (iconCount - 1) <= available
        val icon = { base: Int -> base.coerceAtMost((box.value - 4).toInt()).coerceAtLeast(16) }
        Row(
            Modifier
                .fillMaxWidth()
                .then(
                    if (fits) Modifier
                    else Modifier.horizontalScroll(androidx.compose.foundation.rememberScrollState()),
                )
                .padding(horizontal = 8.dp, vertical = 6.dp),
            horizontalArrangement = if (fits) {
                Arrangement.SpaceEvenly
            } else {
                Arrangement.spacedBy(gap)
            },
            verticalAlignment = Alignment.CenterVertically,
        ) {
        if (!isDirect && albumId != null && albumId > 0) {
            cn.mmusic.app.ui.components.BadgedActionIcon(
                icon = Icons.Outlined.Album,
                description = "专辑",
                iconSize = icon(23),
                boxSize = box,
                onClick = { onOpenAlbum(albumId) },
            )
        }
        cn.mmusic.app.ui.components.BadgedSkinIcon(
            slot = "player-favorite",
            fallback = if (liked) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
            description = when {
                isAudiobook -> if (liked) "取消收藏专辑" else "收藏专辑"
                isDirect -> if (liked) "取消收藏" else "收藏"
                else -> if (liked) "取消喜欢" else "喜欢"
            },
            tint = if (liked) MaterialTheme.colorScheme.secondary else cn.mmusic.app.ui.theme.TextOnDark,
            iconSize = icon(26),
            boxSize = box,
            onClick = onToggleLike,
        )
                if (canDownload) {
            cn.mmusic.app.ui.components.BadgedSkinIcon(
                slot = "player-download",
                fallback = Icons.Default.Download,
                description = "下载",
                iconSize = icon(23),
                boxSize = box,
                onClick = onDownload,
            )
        }
        cn.mmusic.app.ui.components.BadgedSkinIcon(
            slot = "player-comment",
            fallback = Icons.Outlined.ChatBubbleOutline,
            description = "评论",
            count = commentCount,
            iconSize = icon(23),
            boxSize = box,
            onClick = onOpenComments,
        )
        if (!isAudiobook && !isDirect) {
        cn.mmusic.app.ui.components.BadgedSkinIcon(
            slot = "player-lyrics",
            fallback = Icons.Outlined.Lyrics,
            description = if (lyricsOn) "关闭歌词" else "歌词",
            tint = if (lyricsOn) MaterialTheme.colorScheme.secondary else cn.mmusic.app.ui.theme.TextOnDark,
            iconSize = icon(23),
            boxSize = box,
            onClick = onToggleLyrics,
        )
        if (hasMv) {
            cn.mmusic.app.ui.components.BadgedActionIcon(
                icon = Icons.Default.SmartDisplay,
                description = "播放 MV",
                iconSize = icon(23),
                boxSize = box,
                onClick = onOpenMv,
            )
        }

        cn.mmusic.app.ui.components.BadgedActionIcon(
            icon = Icons.Outlined.MenuBook,
            description = "音乐百科",
            boxSize = box,
            onClick = onOpenWiki,
        )
        cn.mmusic.app.ui.components.BadgedActionIcon(
            icon = Icons.Outlined.HighQuality,
            description = "音质",
            boxSize = box,
            onClick = onOpenQuality,
        )
        // 人声消除（伴奏）开关 —— R-164
        cn.mmusic.app.ui.components.BadgedActionIcon(
            icon = if (vocalCancel) Icons.Outlined.MicOff else Icons.Outlined.Mic,
            description = when (vocalMode) {
                2 -> "关闭伴奏（官方版）"
                1 -> "关闭人声消除（本地）"
                else -> "伴奏模式"
            },
            tint = if (vocalCancel) MaterialTheme.colorScheme.secondary else cn.mmusic.app.ui.theme.TextOnDark,
            iconSize = icon(23),
            boxSize = box,
            onClick = {
                when (vocalMode) {
                    2 -> {
                        if (cn.mmusic.app.player.Playback.restoreOriginalSource()) {
                            vocalMode = 0
                            android.widget.Toast.makeText(vocalContext, "已切回原曲", android.widget.Toast.LENGTH_SHORT).show()
                        }
                    }
                    1 -> {
                        cn.mmusic.app.player.Playback.setVocalCancel(false)
                        vocalMode = 0
                    }
                    else -> vocalScope.launch {
                        val track = cn.mmusic.app.player.Playback.state.value.track
                        val url = track?.let { cn.mmusic.app.player.Playback.findInstrumentalUrl(it) }
                        if (url != null && cn.mmusic.app.player.Playback.swapCurrentSource(url)) {
                            cn.mmusic.app.player.Playback.setVocalCancel(false)
                            vocalMode = 2
                            android.widget.Toast.makeText(vocalContext, "已切换到官方伴奏版", android.widget.Toast.LENGTH_SHORT).show()
                        } else {
                            cn.mmusic.app.player.Playback.setVocalCancel(true)
                            vocalMode = 1
                            android.widget.Toast.makeText(vocalContext, "没找到官方伴奏版，已启用本地人声消除", android.widget.Toast.LENGTH_SHORT).show()
                        }
                    }
                }
            },
        )
        }

        if (hasChapters) {
            cn.mmusic.app.ui.components.BadgedActionIcon(
                icon = Icons.Default.FormatListNumbered,
                description = "章节",
                boxSize = box,
                onClick = onOpenChapters,
            )
        }

        // R-260：复制播放地址放图标行最后（直链 Z家也保留；听书不传 onCopyUrl）
        onCopyUrl?.let { copy ->
            cn.mmusic.app.ui.components.BadgedActionIcon(
                icon = Icons.Default.ContentCopy,
                description = "复制播放地址",
                boxSize = box,
                onClick = copy,
            )
        }

        }
    }
}

@Composable
private fun ControlsRow(
    isPlaying: Boolean,
    loading: Boolean,
    repeatOne: Boolean,
    onRepeat: () -> Unit,
    onPrev: () -> Unit,
    onToggle: () -> Unit,
    onNext: () -> Unit,
    onQueue: () -> Unit,
) {
    val elder = LocalElderMode.current
    Row(
        Modifier.fillMaxWidth().padding(vertical = 10.dp, horizontal = 20.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onRepeat) {
            Icon(
                imageVector = if (repeatOne) Icons.Default.RepeatOne else Icons.Outlined.Repeat,
                contentDescription = "播放模式",
                tint = cn.mmusic.app.ui.theme.TextOnDark,
                modifier = Modifier.size(if (elder) 30.dp else 26.dp),
            )
        }
        IconButton(onClick = onPrev, modifier = Modifier.size(if (elder) 64.dp else 56.dp)) {
            SkinIcon("player-prev", Icons.Default.SkipPrevious, "上一首", cn.mmusic.app.ui.theme.TextOnDark, Modifier.size(if (elder) 40.dp else 34.dp))
        }
        // R-430：共享播放/暂停按钮（音乐播放页与 MV 共用）
        PlayPauseButton(
            isPlaying = isPlaying,
            onClick = onToggle,
            loading = loading,
            size = if (elder) 84.dp else 76.dp,
            iconSize = if (elder) 46.dp else 42.dp,
            tint = cn.mmusic.app.ui.theme.TextOnDark,
            backgroundColor = cn.mmusic.app.ui.theme.TextOnDark.copy(alpha = 0.12f),
        )
        IconButton(onClick = onNext, modifier = Modifier.size(if (elder) 64.dp else 56.dp)) {
            SkinIcon("player-next", Icons.Default.SkipNext, "下一首", cn.mmusic.app.ui.theme.TextOnDark, Modifier.size(if (elder) 40.dp else 34.dp))
        }
        IconButton(onClick = onQueue) {
            SkinIcon("player-queue", Icons.Default.PlaylistPlay, "播放列表", Color(0xFFDDDDDD), Modifier.size(if (elder) 30.dp else 26.dp))
        }
    }
}


@Composable
private fun CenterSpinner() {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        CircularProgressIndicator(strokeWidth = 3.dp, color = cn.mmusic.app.ui.theme.TextOnDark)
    }
}

private fun formatCount(count: Int): String = when {
    count >= 100_000_000 -> String.format(java.util.Locale.ROOT, "%.0f亿", count / 100_000_000.0)
    count >= 10_000 -> String.format(java.util.Locale.ROOT, "%.0f万", count / 10_000.0)
    else -> count.toString()
}
