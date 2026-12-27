package cn.mmusic.app.data.zjia

import android.content.Context
import cn.mmusic.app.data.maccms.MaccmsAuth
import cn.mmusic.app.data.maccms.MaccmsCookieJar
import cn.mmusic.app.data.movie.DanmakuMessage
import cn.mmusic.app.data.movie.DanmakuPage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * R-592：Z家弹幕 9443 适配。media_key = 完整 directUrl 的小写 MD5（与 Z家评论一致）。
 * 复用 mMusic 账号 cookie；服务端接口见 docs/ZJIA-DANMAKU-BACKEND.md（由用户本人部署）。
 */
class ZJiaDanmakuApi(context: Context) {
    private val appContext = context.applicationContext
    private val cookieJar = MaccmsCookieJar(appContext)
    private val client = OkHttpClient.Builder()
        .cookieJar(cookieJar)
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    /** 按时间窗口/增量读取；null = 网络/接口失败，调用方可回退本地。 */
    suspend fun load(
        mediaKey: String,
        fromMs: Long = 0,
        toMs: Long = 0,
        afterId: Long = 0,
        limit: Int = 200,
    ): DanmakuPage? = withContext(Dispatchers.IO) {
        val url = buildString {
            append(ZJiaUrls.DANMAKU_BASE.trimEnd('/')).append("/mobile/api/zjia_danmaku_list?media_key=").append(mediaKey)
            if (fromMs > 0) append("&from_ms=").append(fromMs)
            if (toMs > 0) append("&to_ms=").append(toMs)
            if (afterId > 0) append("&after_id=").append(afterId)
            append("&limit=").append(limit.coerceIn(1, 200))
        }
        val body = get(url) ?: return@withContext null
        parseZJiaDanmaku(body, MaccmsAuth.user?.user_id ?: 0L)
    }

    /** null = 发送成功；否则错误文案。 */
    suspend fun send(mediaKey: String, timeMs: Long, text: String): String? = withContext(Dispatchers.IO) {
        val form = FormBody.Builder()
            .add("media_key", mediaKey)
            .add("time_ms", timeMs.toString())
            .add("text", text)
            .build()
        val req = Request.Builder()
            .url("${ZJiaUrls.DANMAKU_BASE.trimEnd('/')}/mobile/api/zjia_danmaku_send")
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

    /** 删除自己的弹幕；null=成功，否则错误文案。 */
    suspend fun delete(danmakuId: Long): String? = withContext(Dispatchers.IO) {
        val form = FormBody.Builder().add("id", danmakuId.toString()).build()
        val req = Request.Builder()
            .url("${ZJiaUrls.DANMAKU_BASE.trimEnd('/')}/mobile/api/zjia_danmaku_delete")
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

/** R-592：纯解析，便于 JVM 单测；code!=1 / 坏 JSON 返回 null。 */
internal fun parseZJiaDanmaku(body: String, myId: Long = 0L): DanmakuPage? = runCatching {
    val o = JSONObject(body)
    if (o.optInt("code") != 1) return@runCatching null
    val version = o.optLong("version")
    val arr = o.optJSONArray("data") ?: return@runCatching DanmakuPage(version, emptyList())
    val list = (0 until arr.length()).mapNotNull { i ->
        val x = arr.optJSONObject(i) ?: return@mapNotNull null
        DanmakuMessage(
            id = x.optLong("id"),
            vodId = 0L,
            episode = 0,
            timeMs = x.optLong("time_ms"),
            text = x.optString("text"),
            color = x.optString("color", "#FFFFFF"),
            isMine = x.optBoolean("is_mine", false) ||
                (myId > 0 && x.optLong("user_id") == myId),
        )
    }
    DanmakuPage(version, list)
}.getOrNull()
