package cn.mmusic.app.ui.mv

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FormatListNumbered
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import cn.mmusic.app.data.zjia.ZJiaCommentApi
import cn.mmusic.app.ui.comment.ZJiaCommentBackend
import cn.mmusic.app.ui.components.ChapterSheet
import cn.mmusic.app.ui.components.EmptyBox
import cn.mmusic.app.ui.components.copyPlayingUrl
import cn.mmusic.app.ui.components.AppCover
import cn.mmusic.app.ui.components.SkinIcon
import cn.mmusic.app.ui.components.LoadingBox
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.zIndex
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import cn.mmusic.app.data.api.CookieStore
import cn.mmusic.app.data.api.MvRepository
import cn.mmusic.app.data.api.NeteaseClient
import cn.mmusic.app.data.model.MvItem
import cn.mmusic.app.data.model.isDirect
import cn.mmusic.app.data.model.formatPlayCount
import cn.mmusic.app.data.model.imageSized
import coil.compose.AsyncImage
import kotlinx.coroutines.launch

/**
 * MV Tab：抖音式全屏竖滑。
 * 只让"当前页"挂 PlayerView（一个 ExoPlayer 只能绑一个 View），其余页显示封面。
 */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
fun MvScreen(
    onOpenComments: (Long) -> Unit,
    onFullscreenChange: (Boolean) -> Unit = {},
    // 非空时直接用这批 MV（歌手页 MV tab 等入口），并跳过 /top/mv 拉取（R-172）
    seedItems: List<MvItem>? = null,
    startIndex: Int = 0,
    /** 从历史/继续播放进入视频时定位到上次进度；R-557 */
    startPositionMs: Long = 0L,
    // 从首页「推荐MV」等入口以页面形式打开时给一个左上角返回；tab 根场景传 null
    onBack: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val repo = remember { MvRepository(NeteaseClient(CookieStore(context))) }
    var items by remember { mutableStateOf(seedItems.orEmpty()) }
    var loading by remember { mutableStateOf(seedItems == null) }
    var queueInitialized by remember { mutableStateOf(false) }
    var playing by remember { mutableStateOf(false) }
    var likedMvs by remember { mutableStateOf<Set<Long>>(emptySet()) }
    // R-200：视频收藏（本地记录，部署没有「收藏的视频列表」接口）
    cn.mmusic.app.data.VideoSubStore.init(context)
    var subbedVideos by remember { mutableStateOf(cn.mmusic.app.data.VideoSubStore.ids()) }
    var info by remember { mutableStateOf<cn.mmusic.app.data.api.MvInfo?>(null) }
    // 视频宽高比：横屏的用 FIT 留黑边（不裁），竖屏的用 ZOOM 铺满
    var videoRatio by remember { mutableStateOf(1f) }
    var fullscreen by remember { mutableStateOf(false) }
    var showChapters by remember { mutableStateOf(false) }
    // R-208：评论以内嵌面板打开（视频上移、下方滑出评论），不再跳独立页
    var commentsOpen by remember { mutableStateOf(false) }
    var commentsTarget by remember { mutableStateOf(0L) }
    var directCommentCount by remember { mutableStateOf(0) }
    fun openCommentsInline(id: Long) {
        // R-559：Z家直链视频的 id 为负的稳定 hash，同样允许打开评论
        if (id != 0L) {
            commentsTarget = id
            commentsOpen = true
        }
    }
    val screenHDp = LocalConfiguration.current.screenHeightDp.dp
    val screenWDp = LocalConfiguration.current.screenWidthDp.dp
    // 横屏视频按比例算出真实显示高度（不留黑边），竖屏视频取半屏
    val compactVideoH = if (videoRatio > 1.05f) {
        minOf(maxOf(screenWDp / videoRatio, 160.dp), screenHDp * 0.62f)
    } else {
        screenHDp * 0.5f
    }
    val videoAreaH by animateDpAsState(
        targetValue = if (fullscreen) screenHDp else if (commentsOpen) compactVideoH else screenHDp,
        animationSpec = tween(durationMillis = 420),
        label = "videoAreaH",
    )
    var panelMounted by remember { mutableStateOf(false) }
    androidx.compose.runtime.LaunchedEffect(commentsOpen) {
        if (commentsOpen) {
            panelMounted = true
        } else {
            kotlinx.coroutines.delay(430)
            panelMounted = false
        }
    }
    val panelAlpha by androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (commentsOpen) 1f else 0f,
        animationSpec = tween(durationMillis = 300),
        label = "panelAlpha",
    )

    // R-136：MV 复用全局播放器（Playback 的 ExoPlayer + MediaSessionService），
    // 这样才能有媒体通知和锁屏控件；播放地址仍由本页解析后直链喂给播放器。
    cn.mmusic.app.player.Playback.init(context)
    val player = cn.mmusic.app.player.Playback.exoPlayer
    // 正在播放第几支 MV：锁屏/息屏时 Compose 动画会卡在等帧，所以播放进度由这个状态驱动，
    // 不依赖 pager 的动画（R-136 自动播放下一支）。
    val videoIndex by cn.mmusic.app.player.Playback.videoIndex.collectAsState()
    val videoReady by cn.mmusic.app.player.Playback.videoReady.collectAsState()
    val playerState by cn.mmusic.app.player.Playback.state.collectAsState()
    val currentPosition by cn.mmusic.app.player.Playback.positionMs.collectAsState()
    val pagerState = rememberPagerState(initialPage = startIndex.coerceAtLeast(0), pageCount = { items.size })
    val currentItem = items.getOrNull(pagerState.currentPage)
    val currentCommentBackend = remember(currentItem?.id, currentItem?.directUrl) {
        currentItem?.takeIf { it.isDirect }?.directUrl?.let { ZJiaCommentBackend(context, it) }
    }
    // R-561：当前直链视频的根评论数；切页/关闭评论面板后刷新，面板打开期间角标不在界面
    LaunchedEffect(currentItem?.id, currentItem?.directUrl, commentsOpen) {
        val url = currentItem?.takeIf { it.isDirect }?.directUrl
        directCommentCount = when {
            url.isNullOrBlank() -> 0
            commentsOpen -> directCommentCount
            else -> runCatching { ZJiaCommentApi(context).total(cn.mmusic.app.data.zjia.ZJiaCommentKey.of(url)) }.getOrDefault(0)
        }
    }
    // 上下滑切换视频后关闭章节列表（R-558）；R-559 同时关闭评论面板，避免旧 targetId 配新 backend
    LaunchedEffect(pagerState.currentPage) {
        showChapters = false
        commentsOpen = false
    }

    // 任何 MV/视频播放页统一登记 active 状态，底部小播放条/底栏由 AppRoot 统一隐藏
    DisposableEffect(Unit) {
        cn.mmusic.app.ui.mv.MvPlaybackState.enter()
        onDispose { cn.mmusic.app.ui.mv.MvPlaybackState.exit() }
    }


    DisposableEffect(player) {
        if (player == null) return@DisposableEffect onDispose { }
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                playing = isPlaying
            }

            override fun onVideoSizeChanged(videoSize: androidx.media3.common.VideoSize) {
                if (videoSize.width > 0 && videoSize.height > 0) {
                    videoRatio = videoSize.width.toFloat() / videoSize.height
                }
            }
        }
        player.addListener(listener)
        onDispose {
            player.removeListener(listener)
            cn.mmusic.app.player.Playback.stopMv()
        }
    }

    // 用户手动上下滑 → 统一播放列表切到该页
    LaunchedEffect(pagerState.currentPage, queueInitialized) {
        if (queueInitialized && pagerState.currentPage != videoIndex) {
            cn.mmusic.app.player.Playback.playVideoAt(pagerState.currentPage)
        }
    }
    // 锁屏/自动播下一支 → Pager 跟着统一索引走；初始化前不要用默认 0 覆盖 startIndex
    LaunchedEffect(videoIndex, items.size, queueInitialized) {
        if (queueInitialized && videoIndex in items.indices && pagerState.currentPage != videoIndex) {
            runCatching { pagerState.scrollToPage(videoIndex) }
        }
    }

    LaunchedEffect(Unit) {
        if (seedItems == null) {
            runCatching { repo.top(limit = 30) }.onSuccess { items = it }
        }
        loading = false
        if (items.isNotEmpty()) {
            cn.mmusic.app.player.Playback.playVideoQueue(items, startIndex, startPositionMs = startPositionMs)
        }
        queueInitialized = true
        // 视频分类里的视频 vid 是数字 MV id，收藏态同样来自 /mv/sublist（R-200）；
        // Z家直链视频不查网易收藏。
        if (items.none { it.isDirect }) {
            runCatching { repo.sublist() }.onSuccess { likedMvs = it }
        }
    }

    // 快滑到最后两页时补一页
    LaunchedEffect(pagerState.currentPage, items.size) {
        if (seedItems != null) return@LaunchedEffect
        if (items.isEmpty()) return@LaunchedEffect
        if (pagerState.currentPage >= items.size - 2) {
            runCatching { repo.top(limit = 20, offset = items.size) }.onSuccess { more ->
                val ids = items.map { it.id }.toSet()
                items = items + more.filter { it.id !in ids }
                cn.mmusic.app.player.Playback.updateVideoQueue(items)
            }
        }
    }

    LaunchedEffect(videoIndex, items) {
        val item = items.getOrNull(videoIndex) ?: return@LaunchedEffect
        if (item.isDirect) {
            info = null
            return@LaunchedEffect
        }
        // 视频分类搜索出来的条目 id=0，但 vid 是数字 MV id：评论数/收藏态都按这个 id 查
        val mvid = item.id.takeIf { it > 0 } ?: item.vid?.toLongOrNull() ?: 0L
        info = if (mvid > 0) runCatching { repo.info(mvid) }.getOrNull() else null
    }

    if (loading) {
        LoadingBox()
        return
    }
    if (items.isEmpty()) {
        EmptyBox("暂时没有 MV")
        return
    }

    // 全屏：横屏 + 隐藏系统栏；竖滑分页保留（和抖音一样可以上下翻）
    val activity = context as? android.app.Activity
    val rootView = androidx.compose.ui.platform.LocalView.current
    DisposableEffect(fullscreen) {
        cn.mmusic.app.ui.mv.MvPlaybackState.fullscreen = fullscreen
        onFullscreenChange(fullscreen)
        if (!fullscreen) {
            return@DisposableEffect onDispose { }
        }
        val original = activity?.requestedOrientation
        runCatching {
            activity?.requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        }
        val controller = activity?.window?.let {
            androidx.core.view.WindowCompat.getInsetsController(it, rootView)
        }
        controller?.systemBarsBehavior =
            androidx.core.view.WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller?.hide(androidx.core.view.WindowInsetsCompat.Type.systemBars())
        onDispose {
            onFullscreenChange(false)
            runCatching {
                activity?.requestedOrientation =
                    original ?: android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            }
            controller?.show(androidx.core.view.WindowInsetsCompat.Type.systemBars())
        }
    }

    androidx.activity.compose.BackHandler(enabled = fullscreen) { fullscreen = false }
    androidx.activity.compose.BackHandler(enabled = commentsOpen) { commentsOpen = false }
    // 上滑切换视频时先收起评论，避免评论还停在上一条
    androidx.compose.runtime.SideEffect {
        cn.mmusic.app.ui.mv.MvPlaybackState.commentsOpen = commentsOpen
    }
    androidx.compose.runtime.DisposableEffect(Unit) {
        onDispose { cn.mmusic.app.ui.mv.MvPlaybackState.commentsOpen = false }
    }
    androidx.compose.runtime.LaunchedEffect(pagerState.currentPage) {
        if (commentsOpen) commentsOpen = false
    }

    // R-252：顶部下载（从播放页进入 MV 时顶部也有入口）
    val startDownload: (MvItem) -> Unit = { mvItem ->
        val vidStr = mvItem.vid?.takeIf { it.isNotBlank() }
        val numericId = mvItem.id.takeIf { it > 0 }
        if (vidStr == null && numericId == null) {
            android.widget.Toast.makeText(context, "该视频缺少 id，无法下载", android.widget.Toast.LENGTH_SHORT).show()
        } else {
            val task = cn.mmusic.app.data.DownloadQueue.Task(
                songId = 0,
                name = mvItem.name,
                artist = mvItem.artistName ?: "",
                coverUrl = mvItem.cover,
                quality = "",
                kind = "video",
                vid = if (mvItem.isVideo) vidStr else null,
                mvId = if (mvItem.isVideo) vidStr?.toLongOrNull() ?: 0 else numericId ?: 0,
            )
            cn.mmusic.app.player.DownloadService.enqueue(context, task)
            android.widget.Toast.makeText(context, "已开始下载视频", android.widget.Toast.LENGTH_SHORT).show()
        }
    }

    // 阶段 4b-2：黑底/画面由共享画面层（AppRoot，黑底 1.8 + 视频 1.9，位于内容层之下）负责；
    // 这里不能再铺整页黑底，否则会盖住共享画面。页面自己的控件/渐变留在内容层，自然在画面之上。
    Column(Modifier.fillMaxSize()) {
    Box(
        Modifier
            .fillMaxWidth()
            .height(videoAreaH),
    ) {
        if (fullscreen) {
            // 全屏时给一个明确的退出入口（除返回键外）；R-260 右侧也能复制播放地址
            Row(
                Modifier
                    .align(Alignment.TopEnd)
                    // R-131: 必须在 Pager 之上，否则点击被页面 clickable（暂停/播放）吃掉
                    .zIndex(2f)
                    .padding(16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier
                        .clip(androidx.compose.foundation.shape.RoundedCornerShape(20.dp))
                        .background(Color(0x66000000))
                        .clickable { copyPlayingUrl(context) }
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                ) {
                    Icon(
                        Icons.Default.ContentCopy,
                        contentDescription = "复制播放地址",
                        tint = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier.size(20.dp),
                    )
                }
                Box(
                    Modifier
                        .clip(androidx.compose.foundation.shape.RoundedCornerShape(20.dp))
                        .background(Color(0x66000000))
                        .clickable { fullscreen = false }
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                ) {
                    Text("退出全屏", color = MaterialTheme.colorScheme.onBackground, style = MaterialTheme.typography.labelSmall)
                }
            }
        }

        VerticalPager(state = pagerState, modifier = Modifier.fillMaxSize()) { page ->
            val item = items[page]
            // R-138：视频画面上横向拖动快退/快进（外层 Pager 仍负责竖滑）
            cn.mmusic.app.ui.components.VideoSeekBox(
                player = { cn.mmusic.app.player.Playback.exoPlayer },
                modifier = Modifier.fillMaxSize(),
            ) {
            Box(
                Modifier
                    .fillMaxSize()
                    // 阶段 4b-2：不再自己挂 PlayerView；当前页把视频矩形上报给共享画面层
                    .onGloballyPositioned { coords ->
                        if (page == videoIndex) {
                            val b = coords.boundsInRoot()
                            if (fullscreen) {
                                cn.mmusic.app.ui.movie.VideoLayoutState.showFullscreen(
                                    b, owner = cn.mmusic.app.ui.movie.VideoOwner.MUSIC,
                                    zoom = videoRatio < 1.05f,
                                )
                            } else {
                                cn.mmusic.app.ui.movie.VideoLayoutState.showPage(
                                    b, owner = cn.mmusic.app.ui.movie.VideoOwner.MUSIC,
                                    zoom = videoRatio < 1.05f,
                                )
                            }
                        }
                    }
                    .clickable {
                        if (commentsOpen) {
                            // R-208：评论打开时点视频 = 关闭评论（不切播放）
                            commentsOpen = false
                        } else {
                            player?.let { if (it.isPlaying) it.pause() else it.play() }
                        }
                    },
            ) {
                if (!(page == videoIndex && videoReady && player != null)) {
                    AppCover(
                        url = item.cover?.imageSized(900),
                        contentDescription = item.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                }

                // 底部渐变，保证文字可读（全屏时不要）
                if (!fullscreen) Box(
                    Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(260.dp)
                        .background(
                            Brush.verticalGradient(listOf(Color.Transparent, Color(0xCC000000))),
                        ),
                )

                // 右侧操作栏（全屏/评论打开时隐藏）
                if (!fullscreen && !commentsOpen) Column(
                    Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = 12.dp, bottom = 120.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(18.dp),
                ) {
                    ActionIcon(
                        icon = Icons.Default.Fullscreen,
                        label = "全屏",
                        onClick = { fullscreen = true },
                    )
                    // R-558：当前视频有内嵌章节时才出现章节入口
                    if (playerState.chapters.isNotEmpty()) {
                        ActionIcon(
                            icon = Icons.Default.FormatListNumbered,
                            label = "章节",
                            onClick = { showChapters = true },
                        )
                    }
                    // R-559：Z家直链视频评论，复用内嵌 CommentPanel；播放不中断
                    if (item.isDirect) {
                        ActionIcon(
                            icon = Icons.Outlined.ChatBubbleOutline,
                            label = "评论",
                            badgeCount = directCommentCount,
                            onClick = { openCommentsInline(item.id) },
                        )
                    }
                    // Z家直链视频没有网易收藏/评论/分享/下载，只保留章节/全屏与复制地址。
                    if (!item.isDirect) {
                        // R-207：视频在全屏下方提供收藏 + 评论（MV 的评论在下方 !isVideo 分支里）
                        // R-200：视频在全屏下方提供收藏。
                        // 视频分类搜索出来的 vid 是数字 MV id → /mv/sub；时间线里的 32 位 hex vid → /video/sub。
                        if (item.isVideo && !item.vid.isNullOrBlank()) {
                            val vid = item.vid!!
                            val mvid = vid.toLongOrNull()
                            val subbed = if (mvid != null) likedMvs.contains(mvid) else subbedVideos.contains(vid)
                            ActionIcon(
                                icon = if (subbed) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                                label = if (subbed) "已收藏" else "收藏",
                                tint = if (subbed) MaterialTheme.colorScheme.secondary else cn.mmusic.app.ui.theme.TextOnDark,
                                onClick = {
                                    val target = !subbed
                                    cn.mmusic.app.data.AppScope.scope.launch {
                                        val result = if (mvid != null) repo.sub(mvid, target)
                                        else repo.subVideo(vid, target)
                                        result.onSuccess {
                                            if (mvid != null) {
                                                likedMvs = if (target) likedMvs + mvid else likedMvs - mvid
                                            } else {
                                                cn.mmusic.app.data.VideoSubStore.set(vid, target)
                                                subbedVideos = cn.mmusic.app.data.VideoSubStore.ids()
                                            }
                                            android.widget.Toast.makeText(
                                                context,
                                                if (target) "已收藏" else "已取消收藏",
                                                android.widget.Toast.LENGTH_SHORT,
                                            ).show()
                                        }.onFailure { e ->
                                            if (e is kotlinx.coroutines.CancellationException) return@onFailure
                                            android.widget.Toast.makeText(
                                                context,
                                                "操作失败：${e.message}",
                                                android.widget.Toast.LENGTH_SHORT,
                                            ).show()
                                        }
                                    }
                                },
                            )
                        }
                        // 本地 sublist 记录优先：/mv/detail/info 的 liked 在部分部署上不可靠
                        val liked = (info?.liked == true) || likedMvs.contains(item.id)
                        // R-217：点赞数用本地覆盖，避免 info.likedCount=0 时把播放量/收藏数顶成 0
                        var likeCount by remember(item.id) { mutableLongStateOf(-1L) }
                        val baseCount: Long = info?.likedCount?.takeIf { it > 0 }?.toLong() ?: item.playCount
                        if (!item.isVideo) {
                        ActionIcon(
                            icon = if (liked) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                            label = (if (likeCount >= 0) likeCount else baseCount).toString(),
                            tint = if (liked) MaterialTheme.colorScheme.secondary else cn.mmusic.app.ui.theme.TextOnDark,
                            slot = "mv-favorite",
                            onClick = {
                                val target = !liked
                                // 先本地 +1/-1（乐观更新），接口成功保持、失败回滚
                                val prevCount: Long = if (likeCount >= 0) likeCount else baseCount
                                likeCount = (prevCount + if (target) 1L else -1L).coerceAtLeast(0L)
                                info = info?.copy(liked = target)
                                cn.mmusic.app.data.AppScope.scope.launch {
                                    repo.sub(item.id, target).onSuccess {
                                        likedMvs = if (target) likedMvs + item.id else likedMvs - item.id
                                        android.widget.Toast.makeText(
                                            context,
                                            if (target) "已收藏" else "已取消收藏",
                                            android.widget.Toast.LENGTH_SHORT,
                                        ).show()
                                    }.onFailure { e ->
                                        // 页面已经离开时协程会被取消，这不是业务失败，不要弹错误
                                        if (e is kotlinx.coroutines.CancellationException) return@onFailure
                                        likeCount = prevCount
                                        info = info?.copy(liked = liked)
                                        android.widget.Toast.makeText(
                                            context,
                                            "操作失败：${e.message}",
                                            android.widget.Toast.LENGTH_SHORT,
                                        ).show()
                                    }
                                }
                            },
                        )
                        ActionIcon(
                            Icons.Outlined.ChatBubbleOutline,
                            (info?.commentCount ?: 0).toString(),
                            slot = "mv-comment",
                            onClick = {
                                openCommentsInline(item.id.takeIf { it > 0 } ?: item.vid?.toLongOrNull() ?: 0L)
                            },
                        )
                        }
                        if (item.isVideo) {
                            val mvid = item.vid?.toLongOrNull() ?: 0L
                            ActionIcon(
                                Icons.Outlined.ChatBubbleOutline,
                                (info?.commentCount ?: 0).toString(),
                                slot = "mv-comment",
                                onClick = { openCommentsInline(mvid) },
                            )
                        }
                        ActionIcon(
                            Icons.Outlined.Share,
                            (info?.shareCount ?: 0).toString(),
                            onClick = {
                                val text = if (item.isVideo) "https://music.163.com/video/${item.vid}" else "https://music.163.com/mv/${item.id}"
                                val intent = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(android.content.Intent.EXTRA_SUBJECT, item.name)
                                    putExtra(android.content.Intent.EXTRA_TEXT, "${item.name} - ${item.artistName}\n$text")
                                }
                                runCatching {
                                    context.startActivity(
                                        android.content.Intent.createChooser(intent, "分享 MV"),
                                    )
                                }
                            },
                        )
                        // R-203：分享下方下载视频/MV（落 Music/mMusic/video）
                        ActionIcon(
                            Icons.Default.Download,
                            "下载",
                            slot = "mv-download",
                            onClick = { startDownload(item) },
                        )
                    }
                    // R-260：竖排图标最后一位复制当前视频实际播放地址
                    ActionIcon(
                        Icons.Default.ContentCopy,
                        "复制地址",
                        onClick = { copyPlayingUrl(context) },
                    )
                }

                // 左下信息（R-137：全屏时隐藏，屏幕上只留视频；R-208：评论打开时也隐藏）
                if (!fullscreen && !commentsOpen) Column(
                    Modifier
                        .align(Alignment.BottomStart)
                        .padding(start = 16.dp, end = 80.dp, bottom = 150.dp),
                ) {
                    Text(
                        item.name,
                        color = MaterialTheme.colorScheme.onBackground,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        "@${item.artistName.orEmpty()}",
                        color = MaterialTheme.colorScheme.onBackground,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                }

                if (page == videoIndex && !playing) {
                    // R-430：共享播放/暂停按钮（点它恢复播放，不用非得点整个画面）
                    cn.mmusic.app.ui.player.PlayPauseButton(
                        isPlaying = false,
                        onClick = { cn.mmusic.app.player.Playback.togglePlayPause() },
                        modifier = Modifier.align(Alignment.Center),
                        size = 64.dp,
                        iconSize = 64.dp,
                        tint = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.8f),
                    )
                }

                if (page == videoIndex && !videoReady) {
                    Box(Modifier.align(Alignment.Center)) {
                        val err = playerState.error
                        if (err != null && !playerState.loading) {
                            // R-430：共享错误条（叠在视频上：白字、居中、带重试动作）
                            cn.mmusic.app.ui.player.PlaybackErrorBar(
                                message = err,
                                actionLabel = "重试",
                                onAction = { cn.mmusic.app.player.Playback.playVideoAt(videoIndex) },
                                onDark = true,
                                centered = true,
                            )
                        } else {
                            CircularProgressIndicator(color = MaterialTheme.colorScheme.onBackground, strokeWidth = 2.dp)
                        }
                    }
                }
            }
            }
        }

        // 底部评论输入条（R-137：全屏隐藏；R-208：评论面板打开时由面板里的输入框接管）
        if (!fullscreen && !commentsOpen && items.getOrNull(pagerState.currentPage)?.isDirect != true) Row(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, bottom = 78.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier
                    .weight(1f)
                    .height(38.dp)
                    .clip(RoundedCornerShape(19.dp))
                    .background(MaterialTheme.colorScheme.onBackground.copy(alpha = 0.12f))
                    .clickable {
                        items.getOrNull(pagerState.currentPage)?.let {
                            openCommentsInline(it.id.takeIf { id -> id > 0 } ?: it.vid?.toLongOrNull() ?: 0L)
                        }
                    },
                contentAlignment = Alignment.CenterStart,
            ) {
                Text(
                    "说点什么…",
                    color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.8f),
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(start = 14.dp),
                )
            }
        }

        // 左上角返回（从首页「推荐MV」进来时才有）
        if (onBack != null && !fullscreen && !commentsOpen) {
            IconButton(
                onClick = onBack,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(start = 6.dp, top = 6.dp)
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.32f)),
            ) {
                Icon(
                    Icons.AutoMirrored.Filled.ArrowBack,
                    "返回",
                    tint = Color.White,
                    modifier = Modifier.size(22.dp),
                )
            }
        }

        // 顶部提示（R-137：全屏隐藏；R-208：评论打开时隐藏）
        if (!fullscreen && !commentsOpen) {
            Text(
                if (items.getOrNull(pagerState.currentPage)?.isVideo == true) "上滑看下一个视频" else "上滑看下一个 MV",
                color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.6f),
                style = MaterialTheme.typography.labelSmall,
                modifier = Modifier.align(Alignment.TopCenter).padding(top = 16.dp),
            )
            // R-252：顶部下载入口（Z家直链视频没有网易下载任务）
            items.getOrNull(pagerState.currentPage)?.takeIf { !it.isDirect }?.let { cur ->
                Box(
                    Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = 10.dp, end = 14.dp)
                        .clip(androidx.compose.foundation.shape.RoundedCornerShape(20.dp))
                        .background(Color(0x66000000))
                        .clickable { startDownload(cur) }
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                ) {
                    Icon(
                        Icons.Default.Download,
                        contentDescription = "下载",
                        tint = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
    }

    // R-208：评论面板紧贴视频底边（Column 布局，视频高度动画 → 面板顶部自动跟随）
    if (panelMounted) {
        Box(
            Modifier
                .fillMaxWidth()
                .weight(1f)
                .alpha(panelAlpha)
                .background(MaterialTheme.colorScheme.background),
        ) {
            cn.mmusic.app.ui.comment.CommentPanel(
                targetId = commentsTarget,
                type = 1,
                embedded = true,
                onClose = { commentsOpen = false },
                // MvScreen 是全屏沉浸，父级没有让出导航栏
                parentReservesNavBar = false,
                backend = currentCommentBackend,
            )
        }
    }

    ChapterSheet(
        visible = showChapters,
        chapters = playerState.chapters,
        currentPositionMs = currentPosition,
        onSeek = { chapter ->
            cn.mmusic.app.player.Playback.seekTo(chapter.startMs)
            showChapters = false
        },
        onDismiss = { showChapters = false },
    )
    }
}

@Composable
private fun ActionIcon(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    tint: Color = Color.White,
    onClick: () -> Unit,
    slot: String? = null,
    badgeCount: Int? = null,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.clickable(onClick = onClick).padding(vertical = 4.dp),
    ) {
        Box(contentAlignment = Alignment.Center) {
            if (slot != null) {
                SkinIcon(slot, icon, label, tint, Modifier.size(30.dp))
            } else {
                Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(30.dp))
            }
            if (badgeCount != null && badgeCount > 0) {
                Text(
                    badgeCount.toString(),
                    color = MaterialTheme.colorScheme.onSecondary,
                    fontSize = 9.sp,
                    maxLines = 1,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .offset(x = 4.dp, y = (-3).dp)
                        .background(MaterialTheme.colorScheme.secondary, RoundedCornerShape(50))
                        .padding(horizontal = 4.dp, vertical = 1.dp),
                )
            }
        }
        Text(label, color = MaterialTheme.colorScheme.onBackground, style = MaterialTheme.typography.labelSmall)
    }
}
