package cn.mmusic.app.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.Modifier
import cn.mmusic.app.ui.Route
import cn.mmusic.app.ui.isListenScreen
import cn.mmusic.app.ui.isTab
import cn.mmusic.app.ui.module
import cn.mmusic.app.ui.AppModule
import cn.mmusic.app.ui.mv.MvPlaybackState
import cn.mmusic.app.ui.player.MiniPlayer
import cn.mmusic.app.data.model.isDirect
import cn.mmusic.app.data.model.isRadio
import cn.mmusic.app.data.model.isXimalaya

/**
 * 全局壳：内容 + 迷你播放条 + 底部 5 tab。
 * R-434：音乐迷你条只在音乐模块的页面显示；我的/影视/其它模块不串。全屏 MV/视频/播放页不显示底栏。
 */
@Composable
fun AppScaffold(
    route: Route,
    backStackSize: Int,
    imeVisible: Boolean,
    onOpenPlayer: () -> Unit,
    onSelectTab: (Route) -> Unit,
    onBottomBarTop: (Float) -> Unit = {},
    // 影视播放器打开时整层铺满，底栏/迷你条都不显示（小窗状态不算）
    immersive: Boolean = false,
    content: @Composable (PaddingValues) -> Unit,
) {
    val audioState by cn.mmusic.app.player.Playback.state.collectAsState()
    val currentTrack = audioState.track
    val isListenTrack = currentTrack?.isXimalaya == true || currentTrack?.isRadio == true
    val isDirectTrack = currentTrack?.isDirect == true
    val hasMusicTrack = currentTrack != null && !isListenTrack
    // R-552：Z家直链音频只在 Z家模块显示共享音频条；网易音乐条仍只在音乐模块显示。
    // 不让两个模块的音乐队列互相串条（C-116/C-210）。
    val showAudioMiniHere = when (route.module) {
        AppModule.MUSIC -> !isDirectTrack
        AppModule.ZJIA -> isDirectTrack
        else -> false
    }
    Scaffold(
        containerColor = Color.Transparent,
        bottomBar = {
            if (cn.mmusic.app.playback.mini.MiniWindowPolicy.showBottomArea(imeVisible, immersive)) {
                Column(
                    Modifier.onGloballyPositioned { onBottomBarTop(it.boundsInRoot().top) },
                ) {
                    if (isListenTrack) {
                        if (cn.mmusic.app.playback.mini.MiniWindowPolicy.showListenMini(
                                hasTrack = true,
                                onListenPlayerPage = route is Route.Player,
                                inListenModule = route.isListenScreen,
                                mvActive = MvPlaybackState.active,
                                imeVisible = imeVisible,
                                immersive = immersive,
                            )
                        ) {
                            MiniPlayer(onOpen = onOpenPlayer)
                        }
                    } else if (cn.mmusic.app.playback.mini.MiniWindowPolicy.showAudioMini(
                            hasTrack = hasMusicTrack,
                            onPlayerPage = route is Route.Player,
                            inMusicModule = showAudioMiniHere,
                            mvActive = MvPlaybackState.active,
                            imeVisible = imeVisible,
                            immersive = immersive,
                        )
                    ) {
                        MiniPlayer(onOpen = onOpenPlayer)
                    }
                    if (backStackSize == 1 &&
                        route.isTab() &&
                        !(MvPlaybackState.active && MvPlaybackState.fullscreen) &&
                        !MvPlaybackState.commentsOpen
                    ) {
                        BottomTabs(
                            current = route,
                            onSelect = onSelectTab,
                            translucent = route is Route.Mv,
                        )
                    }
                }
            }
        },
    ) { inner ->
        content(inner)
    }
}
