package cn.mmusic.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.ui.unit.IntOffset
import kotlin.math.roundToInt
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import cn.mmusic.app.ui.components.LoadingBox
import cn.mmusic.app.ui.components.SkinPackBackdrop
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Rect
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import cn.mmusic.app.data.api.CookieStore
import cn.mmusic.app.data.api.NeteaseClient
import cn.mmusic.app.data.api.Profile
import cn.mmusic.app.data.api.UserRepository
import cn.mmusic.app.data.model.Track
import cn.mmusic.app.data.model.withCover
import cn.mmusic.app.player.Playback
import cn.mmusic.app.ui.artist.ArtistListScreen
import cn.mmusic.app.ui.artist.ArtistScreen
import cn.mmusic.app.ui.comment.CommentScreen
import cn.mmusic.app.ui.comment.ZJiaCommentBackend
import cn.mmusic.app.ui.free.FreeListenScreen
import cn.mmusic.app.ui.genre.GenreListScreen
import cn.mmusic.app.ui.genre.GenrePlaylistsScreen
import cn.mmusic.app.ui.genre.HighQualityScreen
import cn.mmusic.app.ui.genre.ToplistScreen
import cn.mmusic.app.ui.home.HomeScreen
import cn.mmusic.app.ui.download.DownloadsScreen
import cn.mmusic.app.ui.local.LocalMediaScreen
import cn.mmusic.app.ui.history.HistoryScreen
import cn.mmusic.app.ui.comment.MovieCommentScreen
import cn.mmusic.app.ui.home.NewSongsScreen
import cn.mmusic.app.ui.playlist.PlaylistCategoryScreen
import cn.mmusic.app.ui.wiki.SheetPreviewScreen
import cn.mmusic.app.ui.wiki.SongWikiScreen
import cn.mmusic.app.ui.home.ExtrasScreen
import cn.mmusic.app.ui.home.DigitalAlbumScreen
import cn.mmusic.app.ui.home.MvAllScreen
import cn.mmusic.app.ui.home.VideoGroupScreen
import cn.mmusic.app.ui.listen.ListenAlbumScreen
import cn.mmusic.app.ui.listen.ListenAnchorAlbumsScreen
import cn.mmusic.app.ui.listen.ListenCategoryScreen
import cn.mmusic.app.ui.listen.ListenChannelAlbumsScreen
import cn.mmusic.app.ui.listen.ListenChannelsScreen
import cn.mmusic.app.ui.listen.ListenHomeScreen
import cn.mmusic.app.ui.listen.ListenNewAlbumsScreen
import cn.mmusic.app.ui.listen.ListenLibraryScreen
import cn.mmusic.app.ui.listen.ListenCommentScreen
import cn.mmusic.app.ui.listen.ListenRankScreen
import cn.mmusic.app.ui.listen.ListenSearchScreen
import cn.mmusic.app.ui.movie.MovieHomeScreen
import cn.mmusic.app.ui.movie.MovieMiniOverlay
import cn.mmusic.app.ui.movie.VideoLayoutMode
import cn.mmusic.app.ui.movie.VideoLayoutState
import cn.mmusic.app.ui.movie.VideoSession
import cn.mmusic.app.ui.movie.VideoSurfaceLayer
import cn.mmusic.app.ui.theme.isDarkTheme
import cn.mmusic.app.ui.theme.LocalElderMode
import cn.mmusic.app.ui.theme.LocalSkinAssets
import cn.mmusic.app.ui.movie.MoviePlayerScreen
import cn.mmusic.app.ui.movie.MovieHistoryScreen
import cn.mmusic.app.ui.movie.MovieCategoryScreen
import cn.mmusic.app.ui.movie.MovieSearchScreen
import cn.mmusic.app.ui.movie.MovieActorScreen
import cn.mmusic.app.ui.movie.MovieFavoritesScreen
import cn.mmusic.app.ui.movie.MovieActorListScreen
import cn.mmusic.app.ui.mine.CollectionScreen
import cn.mmusic.app.ui.mine.LikedSongsScreen
import cn.mmusic.app.ui.podcast.PodcastCategoryScreen
import cn.mmusic.app.ui.podcast.PodcastScreen
import cn.mmusic.app.ui.radio.RadioCategoryScreen
import cn.mmusic.app.ui.radio.RadioRankingScreen
import cn.mmusic.app.ui.radio.RadioSubscribersScreen
import cn.mmusic.app.ui.radio.RadioUserScreen
import cn.mmusic.app.ui.radio.RadioDetailScreen
import cn.mmusic.app.ui.radio.RadioScreen
import cn.mmusic.app.ui.radio.global.GlobalRadioFavoritesScreen
import cn.mmusic.app.ui.radio.global.GlobalRadioHistoryScreen
import cn.mmusic.app.ui.radio.global.GlobalRadioHomeScreen
import cn.mmusic.app.ui.radio.global.GlobalRadioSearchScreen
import cn.mmusic.app.ui.radio.global.GlobalRadioSettingsScreen
import cn.mmusic.app.ui.radio.global.GlobalRadioStationScreen
import cn.mmusic.app.ui.login.LoginScreen
import cn.mmusic.app.ui.login.XimalayaLoginScreen
import cn.mmusic.app.ui.offline.OfflineScreen
import cn.mmusic.app.ui.mine.MineScreen
import cn.mmusic.app.ui.mv.MvPagerScreen
import cn.mmusic.app.ui.mv.MvScreen
import cn.mmusic.app.ui.user.UserProfileScreen
import cn.mmusic.app.ui.components.AppScaffold
import cn.mmusic.app.ui.zjia.ZJiaAlbumScreen
import cn.mmusic.app.ui.zjia.ZJiaFavoritesScreen
import cn.mmusic.app.ui.zjia.ZJiaHistoryScreen
import cn.mmusic.app.ui.zjia.ZJiaHomeScreen
import cn.mmusic.app.ui.zjia.ZJiaSearchScreen
import cn.mmusic.app.ui.zjia.ZJiaTreeScreen
import cn.mmusic.app.ui.zjia.ZJiaAccessPolicy
import cn.mmusic.app.ui.zjia.ZJiaVipGateScreen
import cn.mmusic.app.data.model.isRadio
import cn.mmusic.app.data.zjia.ZJiaContinue
import cn.mmusic.app.data.zjia.ZJiaHistoryEntry
import cn.mmusic.app.data.zjia.ZJiaMediaRules
import cn.mmusic.app.data.zjia.ZJiaMovieSeed
import cn.mmusic.app.ui.player.PlayerScreen
import cn.mmusic.app.ui.playlist.PlaylistScreen
import cn.mmusic.app.ui.search.SearchScreen
import cn.mmusic.app.ui.search.asQueue
import cn.mmusic.app.data.model.toTrack

private sealed interface AuthState {
    data object Loading : AuthState
    /** 强制登录页（仅 debug/forceLogin 用）；普通未登录走 Guest */
    data object LoggedOut : AuthState
    /** 没有网络：直接进离线模式，本地音乐优先 */
    data object Offline : AuthState
    /** 游客模式：不登录也能浏览/播放，账号相关功能点了再引导登录（R-258） */
    data object Guest : AuthState
    data class LoggedIn(val profile: Profile?) : AuthState
}

@Composable
fun AppRoot(initialPlaylistId: Long? = null, initialSongId: Long? = null, forceLogin: Boolean = false) {
    val context = LocalContext.current
    val cookies = remember { CookieStore(context) }
    val userRepo = remember { UserRepository(NeteaseClient(cookies), cookies) }

    var state by remember { mutableStateOf<AuthState>(AuthState.Loading) }
    // R-564：Z家访问权限依赖 mMusic 用户组；登录态变化时立即重算。
    val maccmsAuth by cn.mmusic.app.data.maccms.MaccmsAuth.state.collectAsState()
    // 游客模式下点「登录」才会打开登录页，取消后回到游客界面（R-258）
    var loginRequested by remember { mutableStateOf(false) }
    // 喜马拉雅登录（与网易登录同级的全屏覆盖层；凭据独立保存，不影响网易/mMusic）
    var ximalayaLoginRequested by remember { mutableStateOf(false) }
    // MV 全屏时要把底部 tab 也藏掉
    var reload by remember { mutableStateOf(0) }
    var movieMinimized by remember { mutableStateOf(false) }
    // 影视播放器（页面或小窗）独立于任何 tab 的返回栈：
    // 列表页返回只弹列表，不会顺手关掉播放器/小窗。
    var playerRoute by remember { mutableStateOf<Route.MoviePlayer?>(null) }
    // 每打开一次新片就 +1：播放器层的 composition 必须重建，
    // 否则旧 ExoPlayer 已被 release、`remember { ensure() }` 却不会重跑，新页面拿到的是死播放器（无画面）。
    var playerGeneration by remember { mutableStateOf(0) }
    // 播放页之上又压了几层页面（例如点「相关演员」）：>0 时播放器层隐藏，弹回来再显示
    var playerCoverCount by remember { mutableStateOf(0) }
    // 底部导航栏顶部的 y（root 坐标 px），小窗默认位置要贴着它
    var bottomBarTopPx by remember { mutableStateOf(0f) }

    // 返回栈：底部 Tab 是根，二级页压栈
    var backStack by remember {
        mutableStateOf(
            when {
                initialPlaylistId != null -> listOf<Route>(Route.Home, Route.Playlist(initialPlaylistId))
                else -> listOf<Route>(Route.Home)
            },
        )
    }
    // 每个 tab 保留自己的返回栈/页面 composition，切回来不重新加载
    val tabBackStacks = remember { mutableStateMapOf<Route, List<Route>>() }

    val route = backStack.last()
    // 播放器层是否可见：开着、没最小化、上面没压别的页面，并且在影视 tab 或「我的」收藏入口。
    // R-493：从我的->我喜欢的影视进入时也必须显示同一个 MoviePlayerScreen；不能只让视频画面层透出。
    val playerShown = cn.mmusic.app.ui.movie.shouldShowMoviePlayer(
        playerOpen = playerRoute != null,
        minimized = movieMinimized,
        coverCount = playerCoverCount,
    )
    val push: (Route) -> Unit = { target ->
        if (playerRoute != null) playerCoverCount++
        backStack = backStack + target
    }
    val pop: () -> Unit = {
        if (backStack.size > 1) {
            if (playerRoute != null && playerCoverCount > 0) playerCoverCount--
            backStack = backStack.dropLast(1)
        }
    }
    val zjiaContinueScope = rememberCoroutineScope()

    // 关闭影视播放器（页面或小窗）：只有这里会释放播放器
    val closePlayer: () -> Unit = {
        VideoSession.release()
        VideoLayoutState.reset()
        movieMinimized = false
        playerRoute = null
        playerCoverCount = 0
    }
    val openMoviePlayer: (Route.MoviePlayer) -> Unit = { target ->
        // 已经有播放器（页面或小窗）先释放，再开新的
        if (playerRoute != null) {
            // 换片：只让出会话归属，不释放会话/服务（否则旧页面 onDispose 会把会话停掉、
            // 新页面刚建好的会话也会被挂起的停服务干掉）；新页面 claimVideo 会复用同一个 session
            VideoSession.current()?.let { cn.mmusic.app.player.PlaybackService.handOffVideo(it) }
            VideoSession.release()
            VideoLayoutState.reset()
        }
        movieMinimized = false
        playerCoverCount = 0
        playerGeneration++
        playerRoute = target
    }
    val openZJiaMovie: (ZJiaMovieSeed, Int, Long) -> Unit = { seed, index, startPositionMs ->
        // R-583：视频目录/继续播放开始时，先停掉 Z家直链音频，避免两路同时播放。
        Playback.stopDirectAudioForVideo()
        val idx = index.coerceIn(0, (seed.items.size - 1).coerceAtLeast(0))
        val movie = cn.mmusic.app.data.movie.MovieItem(
            id = ZJiaMediaRules.stableId(seed.directory.ifBlank { seed.title }),
            name = seed.title,
            pic = seed.items.getOrNull(idx)?.cover.orEmpty(),
        )
        openMoviePlayer(
            Route.MoviePlayer(
                item = movie,
                startEpisode = idx,
                startPositionMs = startPositionMs,
                zjia = seed,
            ),
        )
    }
    // R-557：历史/继续播放统一入口；R-580：恢复目录队列；R-581：视频改用影视播放器。
    val openZJiaHistoryEntry: (ZJiaHistoryEntry) -> Unit = { entry ->
        zjiaContinueScope.launch {
            if (entry.directory.isNullOrBlank()) {
                android.widget.Toast.makeText(
                    context,
                    "正在加载续播目录…",
                    android.widget.Toast.LENGTH_SHORT,
                ).show()
            }
            if (entry.isVideo) {
                val continuation = ZJiaContinue.video(entry)
                if (continuation != null) {
                    val directory = entry.directory?.takeIf { it.isNotBlank() }
                        ?: continuation.items.firstOrNull()?.directDirectory
                        ?: entry.folder.orEmpty()
                    val title = entry.folder?.trim('/')?.substringAfterLast('/')
                        ?.ifBlank { entry.title } ?: entry.title
                    openZJiaMovie(
                        ZJiaMovieSeed(directory, title, continuation.items),
                        continuation.index,
                        entry.resumeMs,
                    )
                } else {
                    entry.toMvItem()?.let { item ->
                        val directory = entry.directory ?: entry.folder.orEmpty()
                        val title = entry.folder?.trim('/')?.substringAfterLast('/')
                            ?.ifBlank { entry.title } ?: entry.title
                        openZJiaMovie(
                            ZJiaMovieSeed(directory, title, listOf(item)),
                            0,
                            entry.resumeMs,
                        )
                    }
                }
            } else {
                // R-583：音频继续播放前关闭影视播放器/悬浮窗，避免视频继续播放。
                if (playerRoute != null) closePlayer()
                val continuation = ZJiaContinue.audio(entry)
                if (continuation != null) {
                    Playback.playQueue(
                        tracks = continuation.tracks,
                        index = continuation.index,
                        startPositionMs = entry.resumeMs,
                        autoPlay = true,
                        explicitContinuous = true,
                    )
                    push(Route.Player)
                } else {
                    entry.toTrack()?.let { track ->
                        Playback.playQueue(
                            tracks = listOf(track),
                            index = 0,
                            startPositionMs = entry.resumeMs,
                            autoPlay = true,
                            explicitContinuous = true,
                        )
                        push(Route.Player)
                    }
                }
            }
        }
    }
    val switchTab: (Route) -> Unit = { target ->
        val currentRoot = backStack.firstOrNull()
        if (target != currentRoot) {
            val fromMovie = currentRoot is Route.Movie
            val toMovie = target is Route.Movie
            // R-588：视频 tab 切换统一走共享策略：Z家与普通影视的小窗都按归属模块隐藏/恢复。
            val hasPlayer = playerRoute != null
            val isZJiaVideo = playerRoute?.zjia != null
            val suspendVideoOnTabSwitch = cn.mmusic.app.ui.movie.shouldSuspendVideoOnTabSwitch(
                target = target,
                hasPlayer = hasPlayer,
                isZJiaVideo = isZJiaVideo,
            )
            val resumeVideoOnTabSwitch = cn.mmusic.app.ui.movie.shouldResumeVideoOnTabSwitch(
                target = target,
                hasPlayer = hasPlayer,
                isZJiaVideo = isZJiaVideo,
            )
            // R-481：音频模块各保留一份播放队列；纯 tab 切换时按目标模块恢复，涉及影视时沿用原有视频会话逻辑。
            val audioSessionSwitch = !fromMovie && !toMovie
            val currentAudioModule = if (audioSessionSwitch) Playback.currentAudioModule() else null
            val targetAudioModule = if (!audioSessionSwitch) {
                null
            } else {
                when (target) {
                    Route.Home -> Playback.MODULE_MUSIC
                    Route.Listen -> Playback.MODULE_LISTEN
                    Route.Discover -> Playback.MODULE_ZJIA
                    else -> null
                }
            }
            if (suspendVideoOnTabSwitch) {
                // 离开视频归属 tab：小窗/播放页隐藏并暂停；回到归属 tab 才恢复。
                VideoSession.current()?.let { if (it.isPlaying) it.pause() }
                VideoLayoutState.setPaused(true)
                VideoLayoutState.suspendVideo()
            }
            // R-478：底部 tab 切换统一入口。任何目标不同的切换都先暂停当前模块；
            // 进入影视时额外把锁屏归属让给 VideoSession；不再按 tab 对单独写分支。
            if (toMovie) {
                Playback.pauseForVideo()
            }
            if (resumeVideoOnTabSwitch) {
                Playback.pauseForVideo()
                VideoLayoutState.resumeVideo()
            } else if (!toMovie) {
                Playback.pauseForTabSwitch()
            }
            if (audioSessionSwitch) {
                if (currentAudioModule != null && currentAudioModule != targetAudioModule) {
                    Playback.saveCurrentModuleSession()
                }
                if (targetAudioModule != null && targetAudioModule != currentAudioModule) {
                    Playback.restoreModuleSession(targetAudioModule)
                }
            }
            // 保存当前 tab 的整条返回栈；目标 tab 有旧栈就恢复
            tabBackStacks[currentRoot ?: Route.Home] = backStack
            backStack = tabBackStacks[target] ?: listOf(target)
        }
    }

    // push/pop 后同步当前 tab 的栈，供下次切换恢复
    // 播放页被别的页面盖住（如点「相关演员」）时先把画面藏掉，回来再恢复
    LaunchedEffect(playerRoute, playerShown, movieMinimized) {
        if (playerRoute != null && !playerShown && !movieMinimized) {
            VideoLayoutState.suspendVideo()
        } else if (playerRoute != null && playerShown) {
            VideoLayoutState.resumeVideo()
        }
    }

    LaunchedEffect(backStack) {
        if (backStack.isNotEmpty()) tabBackStacks[backStack.first()] = backStack
    }

    LaunchedEffect(Unit) {
        cn.mmusic.app.data.api.CookieStoreHolder.init(cookies)
        // R-281：mMusic 自有账号全局状态 + 每 60s 单会话校验
        cn.mmusic.app.data.maccms.MaccmsAuth.init(context)
        cn.mmusic.app.data.zjia.ZJiaApi.init(context)
        cn.mmusic.app.data.zjia.ZJiaFavoriteStore.init(context)
        cn.mmusic.app.data.maccms.MaccmsAuth.startSessionMonitor(context)
        cn.mmusic.app.data.ximalaya.XimalayaStore.init(context)
        Playback.init(context)
        if (initialSongId != null) {
            Playback.playQueue(listOf(Track(id = initialSongId, name = "调试歌曲 $initialSongId")), 0)
            backStack = listOf(Route.Home, Route.Player)
        }
    }

    val apiBaseUrl by cn.mmusic.app.data.api.ApiConfig.baseUrlFlow.collectAsState()
    val apiConfigured = apiBaseUrl.isNotBlank()

    LaunchedEffect(reload, apiConfigured) {
        if (!apiConfigured) {
            state = AuthState.Loading
            return@LaunchedEffect
        }
        android.util.Log.d("mMusic", "auth check: isLoggedIn=${cookies.isLoggedIn} forceLogin=$forceLogin")
        state = AuthState.Loading
        state = when {
            // 断网（比如飞机上）：直接进离线模式，不等接口超时
            !cn.mmusic.app.data.isOnline(context) -> AuthState.Offline
            forceLogin -> AuthState.LoggedOut
            // R-258：未登录不再强制停在登录页，直接以游客身份进主界面
            !cookies.isLoggedIn -> AuthState.Guest
            else -> {
                val result = runCatching { userRepo.currentProfile() }
                when {
                    result.isFailure -> AuthState.LoggedIn(null)
                    result.getOrNull() != null -> AuthState.LoggedIn(result.getOrNull())
                    else -> {
                        cookies.clear()
                        AuthState.Guest
                    }
                }
            }
        }
    }

    val bannerScope = rememberCoroutineScope()

    LaunchedEffect((state as? AuthState.LoggedIn)?.profile?.userId) {
        val uid = (state as? AuthState.LoggedIn)?.profile?.userId ?: 0
        if (uid > 0) {
            cn.mmusic.app.data.api.LikedStore.init(uid)
            cn.mmusic.app.data.api.LikedStore.refresh()
            // 登录后全局自动签到一次；本地按 uid+日期去重，Mine 页不会重复请求
            cn.mmusic.app.data.SignInStore.init(context)
            if (!cn.mmusic.app.data.SignInStore.isSigned(uid)) {
                if (userRepo.dailySignIn()) cn.mmusic.app.data.SignInStore.mark(uid)
            }
        }
    }

    // 返回键：播放页开着 → 关播放器；小窗开着 → 只弹「小窗盖住的那一层」，不关小窗
    // （小窗只有两种关闭方式：切走 tab、点小窗上的关闭按钮）
    BackHandler(enabled = playerRoute != null || backStack.size > 1) {
        when {
            playerShown -> closePlayer()
            backStack.size > 1 -> pop()
            else -> switchTab(Route.Movie)
        }
    }

    if (!apiConfigured) {
        // 首次启动第一步：配置 API 服务器（R-184）
        cn.mmusic.app.ui.setup.ApiSetupScreen(
            firstRun = true,
            onSaved = { reload++ },
        )
        return
    }

    // 游客点「登录」：显示登录页，可返回继续游客浏览
    if (loginRequested) {
        BackHandler { loginRequested = false }
        LoginScreen(
            onLoggedIn = {
                loginRequested = false
                reload++
            },
            onCancel = { loginRequested = false },
        )
        return
    }

    // 喜马拉雅登录：扫码 / 验证码 / APK，成功后回「我的」点亮图标
    if (ximalayaLoginRequested) {
        BackHandler { ximalayaLoginRequested = false }
        XimalayaLoginScreen(
            // 喜马拉雅登录不应重新跑网易 auth 检查（否则网易登录态被误清）；
            // 只关闭覆盖层，喜马拉雅图标/弹窗由 XimalayaStore.state 自己刷新。
            onLoggedIn = { ximalayaLoginRequested = false },
            onCancel = { ximalayaLoginRequested = false },
        )
        return
    }

    when (val s = state) {
        AuthState.Loading -> LoadingBox()

        AuthState.LoggedOut -> LoginScreen(onLoggedIn = { reload++ })

        AuthState.Offline -> OfflineScreen(onRetryNetwork = { reload++ })

        AuthState.Guest, is AuthState.LoggedIn -> BoxWithConstraints(Modifier.fillMaxSize()) {
        // R-271：启动 30s 后自动检查更新（有新版本才弹窗）
        cn.mmusic.app.ui.update.AutoUpdatePrompt()
        val profile = (s as? AuthState.LoggedIn)?.profile
        // 全局封面背景：除播放页/MV（它们有自己的背景）之外，所有视图都垫这一层
        if (route !is Route.Player && !route.isImmersiveMvPlayer) {
            cn.mmusic.app.ui.components.CoverBackdrop(Modifier.fillMaxSize())
        }
        // 全 App 唯一的视频画面层：页面 = 底部，小窗 = 盖在所有内容之上
        val videoLayout by VideoLayoutState.state.collectAsState()
        val miniDensity = androidx.compose.ui.platform.LocalDensity.current
        val miniW = 260.dp
        val miniH = 146.dp
        val statusTopDp = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
        // 默认位置：贴底部导航栏顶部、靠右；还没测到底栏时按 56dp 估算
        val defaultMiniRect: () -> Rect = {
            val w = with(miniDensity) { miniW.toPx() }
            val h = with(miniDensity) { miniH.toPx() }
            val cw = with(miniDensity) { maxWidth.toPx() }
            val ch = with(miniDensity) { maxHeight.toPx() }
            val bottom = if (bottomBarTopPx > 0f) {
                bottomBarTopPx
            } else {
                ch - with(miniDensity) { 56.dp.toPx() }
            }
            val top = (bottom - h).coerceAtLeast(0f)
            Rect(cw - w, top, cw, top + h)
        }
        // 上次拖到哪就回到哪（比例位置，越界会自动钳回容器内）
        val initialMiniRect: () -> Rect = {
            val w = with(miniDensity) { miniW.toPx() }
            val h = with(miniDensity) { miniH.toPx() }
            val cw = with(miniDensity) { maxWidth.toPx() }
            val ch = with(miniDensity) { maxHeight.toPx() }
            val sx = cn.mmusic.app.data.Settings.miniX("movie")
            val sy = cn.mmusic.app.data.Settings.miniY("movie")
            if (sx in 0f..1f && sy in 0f..1f) {
                val left = (sx * cw).coerceIn(0f, (cw - w).coerceAtLeast(0f))
                val top = (sy * ch).coerceIn(0f, (ch - h).coerceAtLeast(0f))
                Rect(left, top, left + w, top + h)
            } else {
                defaultMiniRect()
            }
        }
        // 上甩吸附位置：贴顶部（避开状态栏）、靠右
        val topMiniRect: () -> Rect = {
            val w = with(miniDensity) { miniW.toPx() }
            val h = with(miniDensity) { miniH.toPx() }
            val cw = with(miniDensity) { maxWidth.toPx() }
            val top = with(miniDensity) { statusTopDp.toPx() }
            Rect(cw - w, top, cw, top + h)
        }
        // 层级：
        //   影视：背景 0 → 内容层 2（小窗 0）→ 黑底 2.2 → 视频 2.5/2(小窗) → 播放器控件 2.8 → 小窗按钮 3
        //   音乐侧（MV / 播放页全屏）：背景 0 → 黑底 1.8 → 视频 1.9 → 内容层 2（页面自己的控件在画面之上）→ 叠层 2.8
        // 音乐侧画面放在内容层下面，MV 页面现有的控件/渐变/点击都不用搬家（阶段 4b-2）。
        val isMusicOwner = videoLayout.owner == cn.mmusic.app.ui.movie.VideoOwner.MUSIC
        // R-431：MV 分类/全部 MV 点进去是 Route.MvDetail（MvPagerScreen），也要算音乐侧视频路由，
        // 否则画面层不显示（只有声音、页面一片黑）
        val musicRouteOk = route is Route.Mv || route is Route.MvDetail || route is Route.ArtistMv ||
            route is Route.VideoPlay ||
            (route is Route.Player && videoLayout.mode == VideoLayoutMode.FULLSCREEN)
        val musicVideoActive = isMusicOwner && videoLayout.mode != VideoLayoutMode.HIDDEN && musicRouteOk
        val videoLayersVisible = !isMusicOwner || musicVideoActive
        val surfaceZ = when {
            isMusicOwner -> 1.9f
            videoLayout.isMini -> 2f
            videoLayout.mode == VideoLayoutMode.PAGE || videoLayout.mode == VideoLayoutMode.FULLSCREEN -> 2.5f
            else -> 0f
        }
        // 视频周边背景：全屏时铺满整屏，页面/小窗时铺满视频占位框。
        // P3：音乐侧（MV/本地视频）有皮肤包背景时用包背景+深色遮罩；影视侧仍黑底，
        // 保留 R-394（全屏黑边不透出下层）。视频等比内切，占不满的区域必须是不透明背景。
        val packVideoBg = isMusicOwner
        val videoBgZ = when {
            isMusicOwner -> 1.8f
            videoLayout.isMini -> 1.9f
            else -> 2.2f
        }
        if (videoLayersVisible) when (videoLayout.mode) {
            VideoLayoutMode.FULLSCREEN -> Box(
                Modifier.fillMaxSize().zIndex(videoBgZ),
            ) {
                if (!(packVideoBg && SkinPackBackdrop(Modifier.fillMaxSize(), scrim = 0.62f))) {
                    Box(Modifier.fillMaxSize().background(Color.Black))
                }
            }
            VideoLayoutMode.PAGE, VideoLayoutMode.MINI -> {
                val b = videoLayout.bounds
                if (b.width > 0f && b.height > 0f) {
                    Box(
                        Modifier
                            .offset {
                                IntOffset(b.left.roundToInt(), b.top.roundToInt())
                            }
                            .size(
                                with(miniDensity) { b.width.toDp() },
                                with(miniDensity) { b.height.toDp() },
                            )
                            .zIndex(videoBgZ),
                    ) {
                        if (!(packVideoBg && SkinPackBackdrop(Modifier.fillMaxSize(), scrim = 0.62f))) {
                            Box(Modifier.fillMaxSize().background(Color.Black))
                        }
                    }
                }
            }
            else -> Unit
        }
        if (videoLayersVisible) {
            VideoSurfaceLayer(Modifier.zIndex(surfaceZ))
        }
        // R-214：键盘弹出时隐藏底栏（迷你播放条/5 个 tab），否则评论输入框会被底栏顶高、离键盘远
        @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
        val imeVisible = WindowInsets.isImeVisible
            val hiddenDispatcher = remember { androidx.activity.OnBackPressedDispatcher() }
            val lifecycle = androidx.compose.ui.platform.LocalLifecycleOwner.current.lifecycle
            val hiddenBackOwner = remember(hiddenDispatcher) {
                object : androidx.activity.OnBackPressedDispatcherOwner {
                    override val lifecycle get() = lifecycle
                    override val onBackPressedDispatcher get() = hiddenDispatcher
                }
            }
            val realBackOwner = androidx.activity.compose.LocalOnBackPressedDispatcherOwner.current
        // 内容层整体层级：播放页打开时要盖在视频层（2.5）之上，否则视频层会反过来挡住播放页（连触摸一起挡）
        val contentZ = if (videoLayout.isMini) 0f else 2f
            // 路由渲染块：影视播放器层也要用，所以提到内容层外面
            val renderRoute: @Composable (Route) -> Unit = renderRoute@{ routeArg ->
                // R-564：Z家所有路由（首页/搜索/目录/历史/评论）统一门禁；未登录或用户组 <= 2 只显示提示。
                if (routeArg.module == AppModule.ZJIA) {
                    when {
                        maccmsAuth.loading && maccmsAuth.user == null -> {
                            LoadingBox()
                            return@renderRoute
                        }
                        !ZJiaAccessPolicy.canBrowse(
                            isLoggedIn = maccmsAuth.user != null,
                            groupId = maccmsAuth.user?.group_id ?: 0,
                        ) -> {
                            ZJiaVipGateScreen()
                            return@renderRoute
                        }
                    }
                }
                when (val r = routeArg) {
                    is Route.Home -> HomeScreen(
                        loggedIn = cookies.isLoggedIn,
                        onOpenPlaylist = { push(Route.Playlist(it)) },
                        onOpenSearch = { push(Route.Search) },
                        onOpenFreeListen = { push(Route.FreeListen) },
                        onOpenArtists = { push(Route.ArtistList) },
                        onOpenGenres = { push(Route.GenreList) },
                        onOpenHighQuality = { push(Route.HighQuality) },
                        onOpenPlaylistCategory = { push(Route.PlaylistCategory) },
                        onOpenDiscoverMore = { push(Route.DiscoverPlaylists) },
                        onOpenLocal = { push(Route.LocalMedia) },
                        onOpenDownloads = { push(Route.Downloads) },
                        onOpenRadio = { push(Route.Radio) },
                        onOpenPrivateContent = { push(Route.PrivateContent) },
                        onOpenPrivateVideo = { id, title, cover -> push(Route.VideoPlay(id, title, cover)) },
                        onOpenPodcast = { push(Route.Podcast) },
                        onOpenPodcastCategory = { id, name -> push(Route.PodcastCategory(id, name)) },
                        onOpenNewSongs = { push(Route.NewSongs) },
                        onOpenRecommend = { push(Route.Recommend) },
                        onOpenToplist = { push(Route.Toplist) },
                        onOpenExtras = { kind, title -> push(Route.Extras(kind, title)) },
                        onOpenMvAll = { push(Route.MvAll) },
                        onOpenMvHub = { push(Route.Mv) },
                        onOpenWeb = { url, title -> push(Route.WebView(url, title)) },
                        onOpenMv = { id, name, cover, artist -> push(Route.MvDetail(id, name, cover, artist)) },
                        onOpenDigitalAlbum = { id, title -> push(Route.DigitalAlbum(id, title)) },
                        onOpenVideoGroup = { id, title -> push(Route.VideoGroup(id, title)) },
                        onBannerClick = { banner ->
                            when (banner.targetType) {
                                1000 -> if (banner.targetId > 0) push(Route.Playlist(banner.targetId))
                                3000 -> push(Route.Mv)
                                1 -> if (banner.targetId > 0) {
                                    // 先查一下歌曲信息，别只显示 banner 的标题
                                    bannerScope.launch {
                                        val detail = runCatching {
                                            cn.mmusic.app.data.api.LikeRepository(
                                                NeteaseClient(cookies),
                                            ).songs(listOf(banner.targetId)).firstOrNull()
                                        }.getOrNull()
                                        Playback.playQueue(
                                            listOf(
                                                detail ?: Track(
                                                    id = banner.targetId,
                                                    name = banner.typeTitle ?: "推荐歌曲",
                                                ),
                                            ),
                                            0,
                                        )
                                        push(Route.Player)
                                    }
                                }
                                else -> {
                                    val url = banner.url.orEmpty()
                                    val id = Regex("[?&]id=(\\d+)").find(url)?.groupValues?.getOrNull(1)?.toLongOrNull()
                                    when {
                                        id != null -> push(Route.Playlist(id))
                                        // 广告位通常只有落地页链接，用浏览器打开
                                        url.startsWith("http") -> runCatching {
                                            context.startActivity(
                                                android.content.Intent(
                                                    android.content.Intent.ACTION_VIEW,
                                                    android.net.Uri.parse(url),
                                                ),
                                            )
                                        }
                                    }
                                }
                            }
                        },
                    )

                    is Route.Mv -> MvScreen(
                        onOpenComments = { push(Route.Comments(it, 1)) },
                        onBack = pop,
                    )

                    is Route.Listen -> ListenHomeScreen(
                        onOpenAlbum = { push(Route.ListenAlbum(it)) },
                        onOpenCategory = { push(Route.ListenCategory) },
                        onOpenCategoryAt = { id, code -> push(Route.ListenCategoryAt(id, code)) },
                        onOpenNewAlbums = { push(Route.ListenNewAlbums) },
                        onOpenChannels = { push(Route.ListenChannels) },
                        onOpenSearch = { push(Route.ListenSearch) },
                        onOpenRank = { push(Route.ListenRank) },
                        onOpenLibrary = { push(Route.ListenLibrary) },
                        onOpenPlayer = { push(Route.Player) },
                        onOpenGlobalRadio = { push(Route.GlobalRadio) },
                    )
                    is Route.GlobalRadio -> GlobalRadioHomeScreen(
                        onBack = pop,
                        onOpenSearch = { push(Route.GlobalRadioSearch) },
                        onOpenFavorites = { push(Route.GlobalRadioFavorites) },
                        onOpenHistory = { push(Route.GlobalRadioHistory) },
                        onOpenSettings = { push(Route.GlobalRadioSettings) },
                        onOpenStation = { push(Route.GlobalRadioStation(it)) },
                    )
                    is Route.GlobalRadioSearch -> GlobalRadioSearchScreen(onBack = pop)
                    is Route.GlobalRadioFavorites -> GlobalRadioFavoritesScreen(onBack = pop)
                    is Route.GlobalRadioHistory -> GlobalRadioHistoryScreen(onBack = pop)
                    is Route.GlobalRadioSettings -> GlobalRadioSettingsScreen(onBack = pop)
                    is Route.GlobalRadioStation -> GlobalRadioStationScreen(station = r.station, onBack = pop)
                    is Route.ListenCategory -> ListenCategoryScreen(
                        onBack = pop,
                        onOpenAlbum = { push(Route.ListenAlbum(it)) },
                    )
                    is Route.ListenCategoryAt -> ListenCategoryScreen(
                        onBack = pop,
                        onOpenAlbum = { push(Route.ListenAlbum(it)) },
                        initialCategoryId = r.categoryId,
                        initialCategoryCode = r.categoryCode,
                    )
                    is Route.ListenNewAlbums -> ListenNewAlbumsScreen(
                        onBack = pop,
                        onOpenAlbum = { push(Route.ListenAlbum(it)) },
                    )
                    is Route.ListenChannels -> ListenChannelsScreen(
                        onBack = pop,
                        onOpenChannel = { push(Route.ListenChannelAlbums(it.metadataValueId, it.name)) },
                    )
                    is Route.ListenChannelAlbums -> ListenChannelAlbumsScreen(
                        metadataValueId = r.metadataValueId,
                        channelName = r.name,
                        onBack = pop,
                        onOpenAlbum = { push(Route.ListenAlbum(it)) },
                    )
                    is Route.ListenSearch -> ListenSearchScreen(
                        onBack = pop,
                        onOpenAlbum = { push(Route.ListenAlbum(it)) },
                    )
                    is Route.ListenRank -> ListenRankScreen(
                        onBack = pop,
                        onOpenAlbum = { push(Route.ListenAlbum(it)) },
                    )
                    is Route.ListenAlbum -> ListenAlbumScreen(
                        albumId = r.id,
                        onBack = pop,
                        onOpenPlayer = { push(Route.Player) },
                        onOpenAlbum = { push(Route.ListenAlbum(it)) },
                        onOpenAnchor = { uid, name -> push(Route.ListenAnchor(uid, name)) },
                    )
                    is Route.ListenAnchor -> ListenAnchorAlbumsScreen(
                        anchorId = r.uid,
                        anchorName = r.name,
                        onBack = pop,
                        onOpenAlbum = { push(Route.ListenAlbum(it)) },
                    )
                    is Route.ListenLibrary -> ListenLibraryScreen(
                        onBack = pop,
                        onOpenAlbum = { push(Route.ListenAlbum(it)) },
                        onOpenPlayer = { push(Route.Player) },
                    )
                    is Route.ListenComments -> ListenCommentScreen(
                        trackId = r.trackId,
                        onBack = pop,
                    )

                    is Route.Discover -> ZJiaHomeScreen(
                        onOpenAlbum = { path, title, count ->
                            push(Route.ZJiaAlbum(path, title, count, autoPlay = true))
                        },
                        onOpenSearch = { push(Route.ZJiaSearch) },
                        onOpenTree = { push(Route.ZJiaTree) },
                        onOpenHistory = { push(Route.ZJiaHistory) },
                        onOpenFavorites = { push(Route.ZJiaFavorites) },
                        onContinueVideo = { entry -> openZJiaHistoryEntry(entry) },
                        active = route is Route.Discover && !playerShown,
                    )
                    is Route.ZJiaSearch -> ZJiaSearchScreen(
                        onBack = pop,
                        onOpenAlbum = { path, title, count ->
                            push(Route.ZJiaAlbum(path, title, count, autoPlay = true))
                        },
                    )
                    is Route.ZJiaTree -> ZJiaTreeScreen(
                        onBack = pop,
                        onOpenAlbum = { path, title ->
                            push(Route.ZJiaAlbum(path = path, title = title, autoPlay = true))
                        },
                    )
                    is Route.ZJiaHistory -> ZJiaHistoryScreen(
                        onBack = pop,
                        onOpen = openZJiaHistoryEntry,
                    )
                    is Route.ZJiaFavorites -> ZJiaFavoritesScreen(
                        onBack = pop,
                        onOpen = openZJiaHistoryEntry,
                    )
                    is Route.ZJiaComments -> CommentScreen(
                        targetId = ZJiaMediaRules.stableId(r.mediaKey),
                        type = 0,
                        onBack = pop,
                        backend = ZJiaCommentBackend(context, r.mediaKey),
                    )
                    is Route.ZJiaAlbum -> ZJiaAlbumScreen(
                        path = r.path,
                        title = r.title,
                        expectedCount = r.count,
                        autoPlay = r.autoPlay,
                        onBack = pop,
                        onPlayAudio = { tracks, index, startPositionMs ->
                            // R-583：进入音频目录/点音频时关闭影视播放器（含悬浮窗）。
                            if (playerRoute != null) closePlayer()
                            Playback.playQueue(
                                tracks = tracks,
                                index = index,
                                startPositionMs = startPositionMs,
                                autoPlay = true,
                                explicitContinuous = true,
                            )
                            push(Route.Player)
                        },
                        onPlayVideo = { items, index, startPositionMs ->
                            openZJiaMovie(
                                ZJiaMovieSeed(directory = r.path, title = r.title, items = items),
                                index,
                                startPositionMs,
                            )
                        },
                    )

                    is Route.Movie -> MovieHomeScreen(
                        onOpenPlayer = { item, episode, position -> openMoviePlayer(Route.MoviePlayer(item, episode, position)) },
                        onOpenSearch = { push(Route.MovieSearch) },
                        onOpenHistory = { push(Route.MovieHistory) },
                        onOpenCategory = { push(Route.MovieCategory(it)) },
                        onOpenFavorites = { push(Route.MovieFavorites) },
                        onOpenActors = { push(Route.MovieActors) },
                    )
                    is Route.MovieComments -> MovieCommentScreen(
                        vodId = r.vodId,
                        onBack = pop,
                    )

                    is Route.MovieHistory -> MovieHistoryScreen(
                        onBack = { pop() },
                        onOpen = { h -> openMoviePlayer(Route.MoviePlayer(h.item, h.episodeIndex, h.positionMs)) },
                    )
                    is Route.MovieCategory -> MovieCategoryScreen(
                        initialParentId = r.parentId,
                        onBack = { pop() },
                        onOpenPlayer = { m -> openMoviePlayer(Route.MoviePlayer(m)) },
                    )
                    is Route.MovieSearch -> MovieSearchScreen(
                        onBack = { pop() },
                        onOpenPlayer = { m -> openMoviePlayer(Route.MoviePlayer(m)) },
                    )
                    is Route.MovieActor -> MovieActorScreen(
                        name = r.name,
                        onBack = { pop() },
                        onOpenPlayer = { m -> openMoviePlayer(Route.MoviePlayer(m)) },
                    )
                    is Route.MovieFavorites -> MovieFavoritesScreen(
                        onBack = { pop() },
                        onOpen = { m, ep, pos -> openMoviePlayer(Route.MoviePlayer(m, ep, pos)) },
                    )
                    is Route.MovieActors -> MovieActorListScreen(
                        onBack = { pop() },
                        onOpenActor = { name -> push(Route.MovieActor(name)) },
                    )
                    is Route.MoviePlayer -> MoviePlayerScreen(
                        item = r.item,
                        onBack = closePlayer,
                        onOpenPlayer = { openMoviePlayer(Route.MoviePlayer(it)) },
                        onOpenActor = { push(Route.MovieActor(it)) },
                        onOpenComments = { push(Route.MovieComments(r.item.id)) },
                        startEpisode = r.startEpisode,
                        startPositionMs = r.startPositionMs,
                        minimized = movieMinimized,
                        zjia = r.zjia,
                        onOpenCommentsFor = { url -> push(Route.ZJiaComments(url)) },
                        tabActive = cn.mmusic.app.ui.movie.moviePlayerTabActive(backStack.firstOrNull()),
                        onMinimize = {
                            if (playerRoute != null) {
                                movieMinimized = true
                                if (!VideoLayoutState.state.value.isMini) {
                                    VideoLayoutState.showMini(initialMiniRect())
                                }
                            }
                        },
                    )
                    is Route.Search -> SearchScreen(
                        onBack = pop,
                        onOpenPlaylist = { push(Route.Playlist(it)) },
                        onOpenAlbum = { push(Route.Album(it)) },
                        onOpenArtist = { push(Route.Artist(it)) },
                        onOpenRadio = { push(Route.RadioDetail(it)) },
                        onOpenUser = { push(Route.UserProfile(it)) },
                        onOpenMv = { id, name, cover, artist -> push(Route.MvDetail(id, name, cover, artist)) },
                        onOpenWeb = { url, title -> push(Route.WebView(url, title)) },
                        onOpenVideo = { id, title, cover ->
                            push(
                                Route.MvDetail(
                                    0, title, cover, "",
                                    listOf(
                                        cn.mmusic.app.data.model.MvItem(
                                            id = 0, name = title, cover = cover,
                                            vid = id.toString(), isVideo = true,
                                        ),
                                    ),
                                    0,
                                ),
                            )
                        },
                        onPlayProgram = { id, title ->
                            bannerScope.launch {
                                val program = runCatching {
                                    cn.mmusic.app.data.api.RadioRepository(NeteaseClient(cookies))
                                        .programDetail(id)
                                }.getOrNull()
                                val song = program?.mainSong?.withCover(program?.radio?.picUrl)
                                if (song != null) Playback.playQueue(listOf(song), 0)
                            }
                        },
                        onPlay = { results, index ->
                            // 搜索结果里的 album 没有 picUrl（只有 picId），直接用会导致播放页没封面
                            bannerScope.launch {
                                val byId = runCatching {
                                    cn.mmusic.app.data.api.LikeRepository(
                                        NeteaseClient(cookies),
                                    ).songs(results.map { it.id })
                                }.getOrNull()?.associateBy { it.id }.orEmpty()
                                val queue = results.map { song ->
                                    byId[song.id] ?: song.toTrack()
                                }
                                Playback.playQueue(queue, index)
                                push(Route.Player)
                            }
                        },
                    )

                    is Route.Extras -> ExtrasScreen(
                        kind = r.kind,
                        title = r.title,
                        onBack = pop,
                        onOpenWeb = { url, title -> push(Route.WebView(url, title)) },
                        onOpenDigitalAlbum = { id, title -> push(Route.DigitalAlbum(id, title)) },
                        onOpenVideoGroup = { id, title -> push(Route.VideoGroup(id, title)) },
                        onPlaySong = { id, title, cover ->
                            Playback.playQueue(
                                listOf(
                                    cn.mmusic.app.data.model.Track(id = id, name = title)
                                        .withCover(cover),
                                ),
                                0,
                            )
                        },
                    )

                    is Route.DigitalAlbum -> DigitalAlbumScreen(r.id, r.title, onBack = pop)

                    is Route.VideoGroup -> VideoGroupScreen(
                        groupId = r.id,
                        title = r.title,
                        onBack = pop,
                        onOpenVideoQueue = { list, idx ->
                            val item = list.getOrNull(idx)
                            if (item != null) push(
                                Route.MvDetail(item.id, item.name, item.cover, item.artistName, list, idx),
                            )
                        },
                    )

                    is Route.MvAll -> MvAllScreen(
                        onBack = pop,
                        onOpenMv = { id, name, cover, artist -> push(Route.MvDetail(id, name, cover, artist)) },
                        onOpenMvQueue = { list, idx ->
                            val item = list.getOrNull(idx)
                            if (item != null) {
                                push(Route.MvDetail(item.id, item.name, item.cover, item.artistName, list, idx))
                            }
                        },
                    )

                    is Route.Collection -> CollectionScreen(
                        kind = r.kind,
                        title = r.title,
                        onBack = pop,
                        onOpenPlaylist = { push(Route.Playlist(it)) },
                        onOpenAlbum = { push(Route.Album(it)) },
                        onOpenArtist = { push(Route.Artist(it)) },
                        onOpenMv = { id, name, cover, artist -> push(Route.MvDetail(id, name, cover, artist)) },
                        onOpenMvQueue = { list, idx ->
                            val item = list.getOrNull(idx)
                            if (item != null) push(Route.MvDetail(item.id, item.name, item.cover, item.artistName, list, idx))
                        },
                        onOpenRadio = { push(Route.RadioDetail(it)) },
                    )

                    is Route.UserProfile -> UserProfileScreen(
                        uid = r.uid,
                        onBack = pop,
                        onOpenPlaylist = { push(Route.Playlist(it)) },
                    )

                    is Route.MvDetail -> MvPagerScreen(
                        items = if (r.items.isNotEmpty()) r.items else listOf(
                            cn.mmusic.app.data.model.MvItem(
                                id = r.id, name = r.name, cover = r.cover,
                                artistName = r.artist, playCount = 0, duration = 0,
                            ),
                        ),
                        startIndex = if (r.items.isNotEmpty()) r.index.coerceIn(0, r.items.lastIndex) else 0,
                        startPositionMs = r.startPositionMs,
                        onBack = pop,
                        onOpenComments = { push(Route.Comments(it, 1)) },
                    )

                    is Route.Mine -> MineScreen(
                        profile = profile,
                        onLogin = { loginRequested = true },
                        onXimalayaLogin = { ximalayaLoginRequested = true },
                        onOpenPlaylist = { if (profile == null) loginRequested = true else push(Route.Playlist(it)) },
                        onOpenLocal = { push(Route.LocalMedia) },
                        onOpenDownloads = { push(Route.Downloads) },
                        onOpenHistory = { push(Route.History) },
                        onOpenLiked = { if (profile == null) loginRequested = true else push(Route.Liked) },
                        onOpenCollection = { kind, title ->
                            if (profile == null) loginRequested = true
                            else push(Route.Collection(kind, title))
                        },
                        onOpenAlbum = { push(Route.Album(it)) },
                        onOpenArtist = { push(Route.Artist(it)) },
                        onOpenMv = { id, name, cover, artist -> push(Route.MvDetail(id, name, cover, artist)) },
                        onOpenRadio = { push(Route.RadioDetail(it)) },
                        onOpenListenLibrary = { push(Route.ListenLibrary) },
                        onOpenListenAlbum = { push(Route.ListenAlbum(it)) },
                        onOpenMovieFavorites = { push(Route.MovieFavorites) },
                        onOpenMovie = { item ->
                            val h = runCatching {
                                cn.mmusic.app.data.resume.ResumeRepository.movie(context)
                            }.getOrNull()
                            if (h?.item?.id == item.id) {
                                openMoviePlayer(Route.MoviePlayer(item, h.episodeIndex, h.positionMs))
                            } else {
                                openMoviePlayer(Route.MoviePlayer(item, 0, -1L))
                            }
                        },
                        onOpenPlaybackConfig = { push(Route.PlaybackConfig) },
                        onLogout = {
                            cookies.clear()
                            // 退出后回游客模式，不再强制停在登录页（R-258）
                            state = AuthState.Guest
                        },
                    )

                    is Route.Playlist -> PlaylistScreen(
                        playlistId = r.id,
                        onBack = pop,
                        onPlay = { tracks, index, explicit ->
                            Playback.playQueue(tracks, index, explicitContinuous = explicit)
                            push(Route.Player)
                        },
                        onOpenComments = { push(Route.Comments(r.id, 2)) },
                    )

                    is Route.Player -> PlayerScreen(
                        onBack = pop,
                        onOpenAlbum = { id -> push(Route.Album(id, autoPlay = true)) },
                        onOpenWiki = { id, name -> push(Route.Wiki(id, name)) },
                        onOpenComments = {
                            (Playback.state.value.track?.id)?.let { push(Route.Comments(it, 0)) }
                        },
                        onOpenListenAlbum = { id -> push(Route.ListenAlbum(id)) },
                        onOpenListenComments = { id -> push(Route.ListenComments(id)) },
                        onOpenZJiaComments = { mediaKey -> push(Route.ZJiaComments(mediaKey)) },
                    )

                    is Route.ArtistList -> ArtistListScreen(
                        onBack = pop,
                        onOpenArtist = { push(Route.Artist(it)) },
                    )

                    is Route.Artist -> ArtistScreen(
                        artistId = r.id,
                        onBack = pop,
                        onPlay = { tracks, index, explicit ->
                            Playback.playQueue(tracks, index, explicitContinuous = explicit)
                            push(Route.Player)
                        },
                        onOpenMv = { index -> push(Route.ArtistMv(r.id, index)) },
                        onOpenAlbum = { id -> push(Route.Album(id)) },
                    )

                    is Route.GenreList -> GenreListScreen(
                        onBack = pop,
                        onOpen = { cat -> push(Route.GenrePlaylists(cat, cat)) },
                    )

                    is Route.GenrePlaylists -> GenrePlaylistsScreen(
                        cat = r.cat,
                        title = r.title,
                        onBack = pop,
                        onOpenPlaylist = { push(Route.Playlist(it)) },
                    )

                    is Route.Toplist -> ToplistScreen(
                        onBack = pop,
                        onOpenPlaylist = { push(Route.Playlist(it)) },
                        onOpenMvToplist = { push(Route.MvToplist) },
                        onOpenArtistToplist = { push(Route.ArtistToplist) },
                    )

                    is Route.MvToplist -> cn.mmusic.app.ui.genre.MvToplistScreen(
                        onBack = pop,
                        onOpenMv = { id, name, cover, artist, items, index ->
                            push(Route.MvDetail(id, name, cover, artist, items, index))
                        },
                    )

                    is Route.ArtistToplist -> cn.mmusic.app.ui.genre.ArtistToplistScreen(
                        onBack = pop,
                        onOpenArtist = { push(Route.Artist(it)) },
                    )

                    is Route.Recommend -> cn.mmusic.app.ui.home.RecommendScreen(
                        onBack = pop,
                        onOpenMv = { id, name, cover, artist, items, index ->
                            push(Route.MvDetail(id, name, cover, artist, items, index))
                        },
                        onOpenPlaylist = { push(Route.Playlist(it)) },
                        onPlayQueue = { tracks, index ->
                            cn.mmusic.app.player.Playback.playQueue(tracks, index.coerceIn(0, tracks.lastIndex))
                            push(Route.Player)
                        },
                    )

                    is Route.PlaylistCategory -> PlaylistCategoryScreen(
                        onBack = pop,
                        onOpenPlaylist = { push(Route.Playlist(it)) },
                    )
                    is Route.HighQuality -> HighQualityScreen(
                        onBack = pop,
                        onOpenPlaylist = { push(Route.Playlist(it)) },
                    )

                    is Route.Comments -> CommentScreen(
                        targetId = r.id,
                        type = r.type,
                        onBack = pop,
                    )

                    is Route.FreeListen -> FreeListenScreen(onBack = pop)

                    is Route.LocalMedia -> LocalMediaScreen(onBack = pop)

                    is Route.Downloads -> DownloadsScreen(
                        onBack = pop,
                        onOpenPlayer = { push(Route.Player) },
                    )

                    is Route.Radio -> RadioScreen(
                        onBack = pop,
                        onOpenRadioDetail = { push(Route.RadioDetail(it)) },
                        onOpenCategory = { id, title -> push(Route.RadioCategory(id, title)) },
                        onOpenRanking = { push(Route.RadioRanking) },
                        onOpenWeb = { url, title -> push(Route.WebView(url, title)) },
                    )

                    is Route.RadioRanking -> RadioRankingScreen(
                        onBack = pop,
                        onOpenRadio = { push(Route.RadioDetail(it)) },
                        onOpenUser = { uid, name -> push(Route.RadioUser(uid, name)) },
                    )

                    is Route.WebView -> WebViewScreen(url = r.url, title = r.title, onBack = pop)

                    is Route.PrivateContent -> cn.mmusic.app.ui.privatecontent.PrivateContentScreen(
                        onBack = pop,
                        onOpen = { id, name, cover -> push(Route.VideoPlay(id, name, cover)) },
                    )

                    is Route.ArtistMv -> cn.mmusic.app.ui.mv.ArtistMvScreen(
                        artistId = r.artistId,
                        startIndex = r.startIndex,
                        onBack = pop,
                        // MV 评论类型是 1（/comment/mv），不是 0（歌曲）
                        onOpenComments = { id -> push(Route.Comments(id, 1)) },
                    )

                    is Route.DiscoverPlaylists -> cn.mmusic.app.ui.discover.PlaylistMoreScreen(
                        onBack = pop,
                        onOpenPlaylist = { push(Route.Playlist(it)) },
                    )

                    is Route.ApiConfig -> cn.mmusic.app.ui.setup.ApiSetupScreen(
                        firstRun = false,
                        onSaved = { pop() },
                        onCancel = pop,
                    )

                    is Route.PlaybackConfig -> cn.mmusic.app.ui.settings.PlaybackSettingsScreen(
                        onBack = pop,
                        onOpenApiConfig = { push(Route.ApiConfig) },
                    )

                    is Route.Album -> cn.mmusic.app.ui.album.AlbumScreen(
                        albumId = r.id,
                        autoPlay = r.autoPlay,
                        onBack = pop,
                    )

                    is Route.VideoPlay -> cn.mmusic.app.ui.privatecontent.VideoPlayScreen(
                        id = r.id,
                        title = r.title,
                        coverUrl = r.coverUrl,
                        onBack = pop,
                        onOpenComments = { videoId -> push(Route.Comments(videoId, 1)) },
                    )

                    is Route.RadioUser -> RadioUserScreen(
                        uid = r.uid,
                        name = r.name,
                        onBack = pop,
                        onOpenRadio = { push(Route.RadioDetail(it)) },
                    )

                    is Route.RadioSubscribers -> RadioSubscribersScreen(rid = r.rid, onBack = pop)

                    is Route.RadioDetail -> RadioDetailScreen(
                        rid = r.rid,
                        onBack = pop,
                        onOpenSubscribers = { push(Route.RadioSubscribers(it)) },
                    )

                    is Route.RadioCategory -> RadioCategoryScreen(
                        cateId = r.cateId,
                        title = r.title,
                        onBack = pop,
                        onOpenRadio = { push(Route.RadioDetail(it)) },
                    )

                    is Route.Podcast -> PodcastScreen(onBack = pop)

                    is Route.PodcastCategory -> PodcastCategoryScreen(
                        initialParentId = r.id,
                        onBack = pop,
                        onOpenPodcastDetail = { push(Route.RadioDetail(it)) },
                    )

                    is Route.History -> HistoryScreen(
                        onBack = pop,
                        onOpenPlayer = { push(Route.Player) },
                    )

                    is Route.Liked -> LikedSongsScreen(onBack = pop)

                    is Route.NewSongs -> NewSongsScreen(onBack = pop)

                    is Route.Wiki -> SongWikiScreen(
                        title = r.title,
                        songId = r.songId,
                        onBack = pop,
                        onOpenSheet = { id, name -> push(Route.SheetPreview(id, name)) },
                    )

                    is Route.SheetPreview -> SheetPreviewScreen(
                        title = r.title,
                        sheetId = r.sheetId,
                        onBack = pop,
                    )
                                }
            }

        Box(Modifier.fillMaxSize().zIndex(contentZ)) {
        AppScaffold(
            route = route,
            backStackSize = backStack.size,
            immersive = playerShown,
            imeVisible = imeVisible,
            onOpenPlayer = {
                val station = Playback.state.value.track?.takeIf { it.isRadio }?.radioStation
                if (station != null) push(Route.GlobalRadioStation(station)) else push(Route.Player)
            },
            onSelectTab = { target -> switchTab(target) },
            onBottomBarTop = { bottomBarTopPx = it },
        ) { inner ->

            val immersive = route.isImmersiveMvPlayer
            Box(Modifier.fillMaxSize().padding(if (immersive) androidx.compose.foundation.layout.PaddingValues(0.dp) else inner)) {
                val activeRoot = backStack.first()
                // 固定顺序渲染（按 tab 根排序），不要「当前 tab 最后添加」：
                // 否则切 tab 时兄弟顺序一变，Compose 会把隐藏页的整棵 composition 销毁重建，
                // 隐藏着的影视播放页就会丢状态、重新加载视频。
                // 谁在上面改由 zIndex 决定：当前 tab 的页面 zIndex 1+，其他 tab 0。
                val allStacks = LinkedHashMap<Route, List<Route>>()
                tabBackStacks.forEach { (root, stack) -> allStacks[root] = stack }
                allStacks[activeRoot] = backStack
                // 固定 5 个 tab 槽位，槽位顺序永不变：首次访问某个 tab 时也不会挤动别的槽位。
                // 否则兄弟顺序一变，Compose 会销毁隐藏页的整棵 composition（L-148），
                // 隐藏着的影视播放页就会丢状态、重新加载视频（0.9.340 就栽在这）。
                val tabRoots = listOf(Route.Home, Route.Listen, Route.Discover, Route.Movie, Route.Mine)
                // 兜底：万一有栈的根不在 tab 列表里（历史上 Search 曾用 switchTab 进来），也要渲染出来
                (tabRoots + allStacks.keys.filter { it !in tabRoots }).forEach { tabRoot ->
                    androidx.compose.runtime.key(tabRoot) {
                    val stack = allStacks[tabRoot]
                    if (stack != null) {
                    val activeStack = stack.first() == activeRoot
                    val stackVisibleIndex = if (activeStack) stack.lastIndex else -1
                    stack.forEachIndexed { index, stackRoute ->
                        val isTop = activeStack && index == stackVisibleIndex
                        val tooDeep = activeStack && stackVisibleIndex - index > 4
                        // MV/视频页会各自建 PlayerView，非顶层就丢掉；过深的页面也不保留。
                        // 影视播放器不在栈里（见 playerRoute），这里不需要再特判。
                        if (!isTop && (tooDeep || stackRoute.isImmersiveMvPlayer)) return@forEachIndexed
                        androidx.compose.runtime.key(stack.first(), index, stackRoute) {
                            // 结构保持一致：隐藏层→顶层只改 Modifier/CompositionLocal 值，不能让子树重建
                            CompositionLocalProvider(
                                androidx.activity.compose.LocalOnBackPressedDispatcherOwner provides
                                    if (isTop) realBackOwner!! else hiddenBackOwner,
                            ) {
                                Box(
                                    Modifier
                                        .fillMaxSize()
                                        // 当前 tab 的画面/触摸在最上层
                                        .zIndex(
                                            if (activeStack && isTop) 1.5f
                                            else if (activeStack) 1f + index * 0.01f
                                            else 0f,
                                        )
                                        .alpha(if (isTop) 1f else 0f)
                                        .then(
                                            if (isTop) Modifier else Modifier.pointerInput(Unit) {
                                                awaitPointerEventScope {
                                                    while (true) {
                                                        awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                                                            .changes.forEach { it.consume() }
                                                    }
                                                }
                                            },
                                        ),
                                ) { renderRoute(stackRoute) }
                            }
                        }
                    }
                    }
                    }
                }

            }
            // 影视播放器层：独立于 tab 返回栈，铺满（不吃 Scaffold 内边距）
        }
        }

            playerRoute?.let { pr ->
                androidx.compose.runtime.key("movie-player", playerGeneration) {
                    CompositionLocalProvider(
                        androidx.activity.compose.LocalOnBackPressedDispatcherOwner provides
                            if (playerShown) realBackOwner!! else hiddenBackOwner,
                    ) {
                        Box(
                            Modifier
                                .fillMaxSize()
                                .zIndex(if (playerShown) 2.8f else -1f)
                                .alpha(if (playerShown) 1f else 0f)
                                .then(
                                    if (playerShown) Modifier else Modifier.pointerInput(Unit) {
                                        awaitPointerEventScope {
                                            while (true) {
                                                awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                                                    .changes.forEach { it.consume() }
                                            }
                                        }
                                    },
                                ),
                        ) { renderRoute(pr) }
                    }
                }
            }
        // 音乐侧视频叠层（阶段 4b）：页面自己的控件会被共享画面层（2.5）盖住，
        // 所以「轻点退出全屏」与横向快进退放在 2.8（与影视播放器层同层）
        if (musicVideoActive && videoLayout.owner == cn.mmusic.app.ui.movie.VideoOwner.MUSIC) {
            val exit = cn.mmusic.app.ui.player.MusicVideoOverlayState.exitAction.value
            if (exit != null) {
                cn.mmusic.app.ui.player.MusicVideoOverlay(
                    onExit = exit,
                    modifier = Modifier.zIndex(2.8f),
                )
            }
        }
        // 小窗按钮层：和画面同一矩形，画在最上层
        if (videoLayout.isMini) {
            MovieMiniOverlay(
                containerSize = DpSize(maxWidth, maxHeight),
                defaultRect = defaultMiniRect(),
                topRect = topMiniRect(),
                onRestore = { movieMinimized = false },
                onClose = { closePlayer() },
                modifier = Modifier.zIndex(3f),
            )
        }
        }
    }
}
