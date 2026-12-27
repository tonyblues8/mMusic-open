package cn.mmusic.app.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities

/** 当前是否有可用网络（离线模式下要用它决定走本地还是走接口） */
fun isOnline(context: Context): Boolean = runCatching {
    val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
    val net = cm.activeNetwork ?: return false
    val caps = cm.getNetworkCapabilities(net) ?: return false
    // 只看"能不能上网"这个能力。
    // 之前还要求 VALIDATED（系统联网校验），但有些网络（模拟器、部分校园网/企业网）
    // 校验永远不通过，结果 App 明明有网却被判成离线——所以不再作为硬条件。
    caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
}.getOrDefault(true)
