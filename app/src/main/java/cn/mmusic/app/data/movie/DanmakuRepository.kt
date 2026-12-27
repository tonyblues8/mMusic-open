package cn.mmusic.app.data.movie

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit

data class DanmakuPage(val version: Long, val messages: List<DanmakuMessage>)

/** 弹幕服务端：和 mMusic 登录共用 Maccms session cookie。 */
class DanmakuRepository(context: Context) {
    companion object {
        val BASE: String get() = cn.mmusic.app.data.config.AppConfig.danmakuBaseUrl
    }

    private val cookieJar = cn.mmusic.app.data.maccms.MaccmsCookieJar(context)
    private val client = OkHttpClient.Builder()
        .cookieJar(cookieJar)
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    /** 按时间窗口/增量读取；null = 网络/接口失败，调用方可回退本地。 */
    suspend fun load(
        vodId: Long,
        episode: Int,
        fromMs: Long = 0,
        toMs: Long = 0,
        afterId: Long = 0,
        limit: Int = 200,
    ): DanmakuPage? = withContext(Dispatchers.IO) {
        val url = buildString {
            append(BASE).append("/index.php/user/danmaku_list?vod_id=").append(vodId)
            append("&episode=").append(episode)
            if (fromMs > 0) append("&from_ms=").append(fromMs)
            if (toMs > 0) append("&to_ms=").append(toMs)
            if (afterId > 0) append("&after_id=").append(afterId)
            append("&limit=").append(limit.coerceIn(1, 200))
        }
        val body = get(url) ?: return@withContext null
        runCatching {
            val o = JSONObject(body)
            if (o.optInt("code") != 1) return@withContext null
            val version = o.optLong("version")
            val arr = o.optJSONArray("data") ?: return@withContext DanmakuPage(version, emptyList())
            val list = (0 until arr.length()).mapNotNull { i ->
                val x = arr.optJSONObject(i) ?: return@mapNotNull null
                DanmakuMessage(
                    id = x.optLong("id"),
                    vodId = vodId,
                    episode = episode,
                    timeMs = x.optLong("time_ms"),
                    text = x.optString("text"),
                    color = x.optString("color", "#FFFFFF"),
                    isMine = x.optBoolean("is_mine", false),
                )
            }
            DanmakuPage(version, list)
        }.getOrNull()
    }

    /** null = 发送成功；否则错误文案。 */
    suspend fun send(vodId: Long, episode: Int, timeMs: Long, text: String): String? = withContext(Dispatchers.IO) {
        val form = FormBody.Builder()
            .add("vod_id", vodId.toString())
            .add("episode", episode.toString())
            .add("time_ms", timeMs.toString())
            .add("text", text)
            .build()
        val req = Request.Builder()
            .url("$BASE/index.php/user/danmaku_send")
            .header("X-Requested-With", "XMLHttpRequest")
            .post(form)
            .build()
        runCatching {
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use "HTTP ${resp.code}"
                val o = JSONObject(resp.body?.string().orEmpty())
                if (o.optInt("code") == 1) null else o.optString("msg").ifBlank { "发送失败" }
            }
        }.getOrElse { it.message ?: "网络错误" }
    }

    /** FG-03：删除自己的弹幕；null=成功，否则错误文案。 */
    suspend fun delete(danmakuId: Long): String? = withContext(Dispatchers.IO) {
        val form = FormBody.Builder().add("danmaku_id", danmakuId.toString()).build()
        val req = Request.Builder()
            .url("$BASE/index.php/user/danmaku_delete")
            .header("X-Requested-With", "XMLHttpRequest")
            .post(form)
            .build()
        runCatching {
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use "HTTP ${resp.code}"
                val o = JSONObject(resp.body?.string().orEmpty())
                if (o.optInt("code") == 1) null else o.optString("msg").ifBlank { "删除失败" }
            }
        }.getOrElse { it.message ?: "网络错误" }
    }

    private fun get(url: String): String? = runCatching {
        val req = Request.Builder().url(url).header("X-Requested-With", "XMLHttpRequest").get().build()
        client.newCall(req).execute().use { if (!it.isSuccessful) null else it.body?.string() }
    }.getOrNull()
}
