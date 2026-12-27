package cn.mmusic.app.data

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/**
 * 应用级协程作用域：用于「发出去就该完成」的轻量动作（收藏、上报等）。
 * 用 rememberCoroutineScope 的话，页面一离开协程就被取消，请求会半路夭折，
 * 还会把 CancellationException 当成业务失败弹 Toast。
 */
object AppScope {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
}
