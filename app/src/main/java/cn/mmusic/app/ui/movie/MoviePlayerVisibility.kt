package cn.mmusic.app.ui.movie

import cn.mmusic.app.ui.Route

/**
 * R-493：影视播放页层可见性。
 *
 * 影视 tab、Z家视频入口与「我的」页的收藏入口都必须显示同一个 MoviePlayerScreen；
 * 不能因为入口不在影视 tab 就把播放器层隐藏（否则只剩共享 VideoSurfaceLayer 的一条视频画面、没有控件）。
 */
internal fun shouldShowMoviePlayer(
    playerOpen: Boolean,
    minimized: Boolean,
    coverCount: Int,
): Boolean = playerOpen && !minimized && coverCount == 0

/** 影视播放会话是否应占用 MediaSession：在影视 tab，或从「我的」收藏进入时。 */
internal fun moviePlayerTabActive(currentTab: Route?): Boolean =
    currentTab is Route.Movie || currentTab is Route.Mine || currentTab is Route.Discover

/**
 * R-588：影视与 Z家视频共用同一套 tab 切换策略，不再只判断 Movie tab。
 *
 * 视频小窗/播放页归属其打开时的模块：
 * - 普通影视 -> Route.Movie
 * - Z家视频 -> Route.Discover
 * 切到任何其他 tab 都 suspend（隐藏并暂停）；回到归属 tab 才 resume。
 * 归属是模块，不是播放器路由本身；因此从 Z家切到影视也不能把 Z家小窗带过去。
 */
internal fun videoOriginTab(hasPlayer: Boolean, isZJiaVideo: Boolean): Route? = when {
    !hasPlayer -> null
    isZJiaVideo -> Route.Discover
    else -> Route.Movie
}

internal fun shouldSuspendVideoOnTabSwitch(
    target: Route,
    hasPlayer: Boolean,
    isZJiaVideo: Boolean,
): Boolean {
    val origin = videoOriginTab(hasPlayer, isZJiaVideo) ?: return false
    return target != origin
}

internal fun shouldResumeVideoOnTabSwitch(
    target: Route,
    hasPlayer: Boolean,
    isZJiaVideo: Boolean,
): Boolean = target == videoOriginTab(hasPlayer, isZJiaVideo)
