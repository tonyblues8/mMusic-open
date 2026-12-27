package cn.mmusic.app.data.api

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Request

/**
 * 极简 GET 客户端：自动带 cookie、自动加 timestamp（绕开服务端 2 分钟缓存）。
 */
class NeteaseClient(
    private val cookies: CookieStore,
    private val useQuickTimeouts: Boolean = false,
) {
    private val client = if (useQuickTimeouts) Http.quick else Http.client

    suspend fun get(
        path: String,
        params: Map<String, String> = emptyMap(),
        withTimestamp: Boolean = true,
    ): String = withContext(Dispatchers.IO) {
        val root = ApiConfig.baseUrl
        if (root.isBlank()) error("还没有配置 API 服务器地址")
        val base = (root + path).toHttpUrlOrNull()
            ?: error("非法接口路径: $path")
        if (base.scheme != "https") error("音乐 API 必须使用 https:// 地址")
        val url = base.newBuilder().apply {
            params.forEach { (k, v) -> addQueryParameter(k, v) }
            if (withTimestamp) addQueryParameter("timestamp", System.currentTimeMillis().toString())
            // 部分写接口（收藏/改歌单）服务端要求 csrf_token
            if (path.startsWith("/playlist/tracks") || path.startsWith("/playlist/subscribe") ||
                path.startsWith("/album/sub") || path.startsWith("/artist/sub") ||
                path.startsWith("/comment")) {
                Regex("(?:^|;)\\s*__csrf=([^;]+)").find(cookies.cookie)
                    ?.groupValues?.getOrNull(1)?.let { addQueryParameter("csrf_token", it) }
            }
        }.build()

        val request = Request.Builder()
            .url(url)
            .header("User-Agent", ApiConfig.USER_AGENT)
            .apply {
                val c = cookies.cookie
                if (c.isNotBlank()) header("Cookie", c)
            }
            .build()

        val response = try {
            client.newCall(request).execute()
        } catch (e: java.io.IOException) {
            // 移动网下常见：首个地址族连不通。失败后立刻重试一次（OkHttp 会换地址重连）
            android.util.Log.w("mMusic", "http retry after ${e.javaClass.simpleName}: ${e.message} @ $path")
            client.newCall(request).execute()
        }
        response.use { resp ->
            // 登录类接口的凭证在 Set-Cookie 里，不读就白登录了
            val setCookies = resp.headers("Set-Cookie")
            if (setCookies.isNotEmpty()) cookies.mergeFromResponse(setCookies)
            val body = resp.body?.string().orEmpty()
            if (!resp.isSuccessful && body.isBlank()) {
                error("HTTP ${resp.code} @ $path")
            }
            body
        }
    }
}
