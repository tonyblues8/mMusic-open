package cn.mmusic.app.data.radio

import android.content.Context
import cn.mmusic.app.data.api.Http
import cn.mmusic.app.data.maccms.MaccmsAuth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap

/**
 * R-620：全球电台网关的 App 认证。
 *
 * 已登录 mMusic 账号（Maccms cookie jar）→ 调 8444 /radio_token.php?uuid=...
 * → 服务端向 7443 appinfo 验证后签发 15 分钟 HMAC token（绑 uid + stationuuid + exp）。
 * token 只在该电台的 /radio.php 请求中作为 query 传递；Nginx access log 不记 query。
 * 未登录时抛「请先登录 mMusic 账号后再收听全球电台」。
 */
object RadioTokenApi {
    private const val TOKEN_URL = "https://mv.6deng.cn:8444/radio_token.php?uuid="

    private data class Cached(val token: String, val exp: Long)

    private val cache = ConcurrentHashMap<String, Cached>()

    /** 取可用 token；默认距过期不足 30 秒就重新申请（minValiditySeconds 可要求更长的剩余有效期）。 */
    suspend fun token(
        context: Context,
        stationUuid: String,
        minValiditySeconds: Long = 30L,
    ): String = withContext(Dispatchers.IO) {
        val uid = MaccmsAuth.user?.user_id ?: error("请先登录 mMusic 账号后再收听全球电台")
        val now = System.currentTimeMillis() / 1000
        val key = "$uid|$stationUuid"
        cache[key]?.takeIf { it.exp - now > minValiditySeconds }?.let { return@withContext it.token }

        val client = Http.client.newBuilder().cookieJar(MaccmsAuth.cookieJar()).build()
        val url = TOKEN_URL + URLEncoder.encode(stationUuid, "UTF-8")
        client.newCall(
            Request.Builder().url(url).header("Accept", "application/json").build(),
        ).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            if (resp.code == 401 || resp.code == 403) {
                val msg = runCatching { JSONObject(body).optString("msg") }.getOrNull()
                error(msg?.takeIf { it.isNotBlank() } ?: "请先登录 mMusic 账号后再收听全球电台")
            }
            if (!resp.isSuccessful) error("电台登录凭证请求失败（HTTP ${resp.code}）")
            val j = JSONObject(body)
            if (j.optInt("code") != 1) {
                error(j.optString("msg").ifBlank { "电台登录凭证获取失败" })
            }
            val token = j.optString("token")
            val exp = j.optLong("exp")
            if (token.isBlank() || exp <= now) error("电台登录凭证无效")
            cache[key] = Cached(token, exp)
            token
        }
    }

    fun clearCache() = cache.clear()
}
