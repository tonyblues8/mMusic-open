package cn.mmusic.app.data.movie

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

data class DanmakuMessage(
    val id: Long,
    val vodId: Long,
    val episode: Int,
    val timeMs: Long,
    val text: String,
    val color: String = "#FFFFFF",
    /** FG-03：当前登录用户自己的弹幕；服务端计算，本地兜底条目为 false */
    val isMine: Boolean = false,
)

/** 本地弹幕存储；后台 API 接入前先保证发送/回看可用。 */
object DanmakuStore {
    private const val PREFS = "mmusic_danmaku"

    fun load(context: Context, vodId: Long, episode: Int): List<DanmakuMessage> {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(key(vodId, episode), null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                DanmakuMessage(
                    id = o.optLong("id"),
                    vodId = o.optLong("vodId"),
                    episode = o.optInt("episode"),
                    timeMs = o.optLong("timeMs"),
                    text = o.optString("text"),
                    color = o.optString("color", "#FFFFFF"),
                    isMine = o.optBoolean("isMine", false),
                )
            }
        }.getOrDefault(emptyList())
    }

    fun add(context: Context, vodId: Long, episode: Int, timeMs: Long, text: String): DanmakuMessage {
        val msg = DanmakuMessage(
            id = System.currentTimeMillis(),
            vodId = vodId,
            episode = episode,
            timeMs = timeMs.coerceAtLeast(0),
            text = text.trim().take(80),
        )
        val old = load(context, vodId, episode)
        write(context, vodId, episode, (old + msg).takeLast(500))
        return msg
    }

    /** R-600：删除成功时清掉本地离线兜底里的同一条，避免离线/重启后重现。 */
    fun remove(context: Context, vodId: Long, episode: Int, id: Long) {
        val old = load(context, vodId, episode)
        if (old.none { it.id == id }) return
        write(context, vodId, episode, withoutDanmaku(old, id))
    }

    private fun write(context: Context, vodId: Long, episode: Int, list: List<DanmakuMessage>) {
        val arr = JSONArray()
        list.forEach { m ->
            arr.put(JSONObject().apply {
                put("id", m.id); put("vodId", m.vodId); put("episode", m.episode)
                put("timeMs", m.timeMs); put("text", m.text); put("color", m.color); put("isMine", m.isMine)
            })
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(key(vodId, episode), arr.toString()).apply()
    }

    private fun key(vodId: Long, episode: Int) = "v${vodId}_e$episode"
}

/** R-601：整集弹幕中筛出「我发的」；按 id 去重、按 timeMs 升序（纯逻辑，JVM 可测）。 */
fun ownDanmakuOf(all: List<DanmakuMessage>): List<DanmakuMessage> =
    all.filter { it.isMine }.distinctBy { it.id }.sortedBy { it.timeMs }

/** R-601：after_id 翻页的下一游标；null = 已到最后一页（页 <200 或 maxId 没前进）。 */
fun nextDanmakuCursor(pageSize: Int, maxId: Long, after: Long): Long? =
    if (pageSize < 200 || maxId <= after) null else maxId

/** R-600：从本地离线兜底列表里删掉指定 id（纯逻辑，JVM 可测）。 */
fun withoutDanmaku(list: List<DanmakuMessage>, id: Long): List<DanmakuMessage> =
    list.filterNot { it.id == id }
