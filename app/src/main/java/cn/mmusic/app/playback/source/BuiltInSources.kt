package cn.mmusic.app.playback.source

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

private val http: OkHttpClient by lazy {
    OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()
}

private suspend fun httpGet(url: String): String = withContext(Dispatchers.IO) {
    val req = Request.Builder()
        .url(url)
        .header("User-Agent", "Mozilla/5.0 (Linux; Android 13) mMusic")
        .header("Accept", "*/*")
        .build()
    http.newCall(req).execute().use { resp ->
        if (!resp.isSuccessful) throw IOException("HTTP ${resp.code}")
        resp.body?.string() ?: throw IOException("empty body")
    }
}

private fun JSONArray.objects(): List<JSONObject> = (0 until length()).mapNotNull { optJSONObject(it) }

/** 影视站点（Maccms）：列表走站点现成的 ajax/data（与 MovieRepository 同一入口） */
object MaccmsSource : SourceAdapter {
    override val id = "maccms"
    override val apiVersion = SourceRegistry.API_VERSION
    override val mediaKind = MediaKind.VIDEO
    override val label = "影视站点（Maccms）"

    override suspend fun load(config: SourceConfig): SourceContent {
        val body = httpGet("${config.baseUrl}/index.php/ajax/data?mid=1&limit=20")
        val arr = JSONObject(body).optJSONArray("list") ?: JSONArray()
        val items = arr.objects().mapNotNull { o ->
            val vid = o.optLong("vod_id")
            val name = o.optString("vod_name").trim()
            if (vid <= 0L || name.isEmpty()) return@mapNotNull null
            GenericItem(
                id = vid.toString(),
                title = name,
                subtitle = o.optString("vod_remarks").ifBlank { o.optString("vod_year") },
                cover = o.optString("vod_pic"),
                extra = mapOf("typeId" to o.optString("type_id")),
            )
        }
        return SourceContent(items, SourceCapabilities(browse = true, search = true, play = true))
    }
}

/** 音乐（网易云 API）：新歌推荐 */
object NeteaseSource : SourceAdapter {
    override val id = "netease"
    override val apiVersion = SourceRegistry.API_VERSION
    override val mediaKind = MediaKind.AUDIO
    override val label = "音乐（网易云 API）"

    override suspend fun load(config: SourceConfig): SourceContent {
        val body = httpGet("${config.baseUrl}/personalized/newsong?limit=20")
        val arr = JSONObject(body).optJSONArray("result") ?: JSONArray()
        val items = arr.objects().mapNotNull { o ->
            val name = o.optString("name").trim()
            if (name.isEmpty()) return@mapNotNull null
            val artists = o.optJSONObject("song")?.optJSONArray("artists")
            val artist = artists?.objects()?.mapNotNull { it.optString("name").takeIf(String::isNotBlank) }
                ?.joinToString(" / ").orEmpty()
            GenericItem(
                id = o.optLong("id").toString(),
                title = name,
                subtitle = artist,
                cover = o.optString("picUrl"),
            )
        }
        return SourceContent(items, SourceCapabilities(browse = true, search = true, play = true))
    }
}

/** MV（音乐侧视频数据）：/top/mv */
object MvSource : SourceAdapter {
    override val id = "mv"
    override val apiVersion = SourceRegistry.API_VERSION
    override val mediaKind = MediaKind.VIDEO
    override val label = "MV（音乐侧视频）"

    override suspend fun load(config: SourceConfig): SourceContent {
        val body = httpGet("${config.baseUrl}/top/mv?limit=20")
        val arr = JSONObject(body).optJSONArray("data") ?: JSONArray()
        val items = arr.objects().mapNotNull { o ->
            val id = o.optLong("id")
            val name = o.optString("name").trim()
            if (id <= 0L || name.isEmpty()) return@mapNotNull null
            GenericItem(
                id = id.toString(),
                title = name,
                subtitle = o.optString("artistName").ifBlank { o.optString("playCount") },
                cover = o.optString("cover"),
            )
        }
        return SourceContent(items, SourceCapabilities(browse = true, search = true, play = true))
    }
}
