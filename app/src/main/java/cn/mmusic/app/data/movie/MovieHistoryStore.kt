package cn.mmusic.app.data.movie

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

data class MovieHistory(
    val item: MovieItem,
    val sourceIndex: Int,
    val episodeIndex: Int,
    val positionMs: Long,
    val durationMs: Long = 0L,
    val updatedAt: Long,
)

/** 影视续播与观看历史（片头/片尾秒数已迁到 SkipSettings，按模块存）。 */
object MovieHistoryStore {
    private const val PREFS = "mmusic_movie_history"
    private const val K_LIST = "history_v1"
    private const val K_ID = "vod_id"
    private const val K_NAME = "name"
    private const val K_PIC = "pic"
    private const val K_TYPE = "type_id"
    private const val K_SOURCE = "source_idx"
    private const val K_EPISODE = "episode_idx"
    private const val K_POSITION = "position_ms"
    private const val K_UPDATED = "updated_at"
    private const val MAX = 50

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun save(context: Context, item: MovieItem, sourceIndex: Int, episodeIndex: Int, positionMs: Long, durationMs: Long = 0L) {
        val current = loadAll(context).firstOrNull { it.item.id == item.id }
        // R-589：同一集时长未知时不能用 0 覆盖已有已知时长；换集则重新记录。
        val knownDuration = if (durationMs > 0L) durationMs else {
            current?.takeIf { it.sourceIndex == sourceIndex && it.episodeIndex == episodeIndex }?.durationMs ?: 0L
        }
        val entry = MovieHistory(item, sourceIndex, episodeIndex, positionMs.coerceAtLeast(0), knownDuration, System.currentTimeMillis())
        val all = loadAll(context).filter { it.item.id != item.id }
        write(context, (listOf(entry) + all).take(MAX))
        // 兼容旧版本单条字段
        prefs(context).edit()
            .putLong(K_ID, item.id).putString(K_NAME, item.name).putString(K_PIC, item.pic)
            .putInt(K_TYPE, item.typeId).putInt(K_SOURCE, sourceIndex)
            .putInt(K_EPISODE, episodeIndex).putLong(K_POSITION, entry.positionMs)
            .putLong(K_UPDATED, entry.updatedAt).apply()
    }

    fun load(context: Context): MovieHistory? = loadAll(context).firstOrNull()

    fun loadAll(context: Context): List<MovieHistory> {
        val raw = prefs(context).getString(K_LIST, null) ?: return emptyList()
        val parsed = runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                val id = o.optLong("vodId")
                if (id <= 0) return@mapNotNull null
                MovieHistory(
                    item = MovieItem(
                        id = id,
                        name = o.optString("name"),
                        pic = o.optString("pic"),
                        year = o.optString("year"),
                        area = o.optString("area"),
                        remarks = o.optString("remarks"),
                        actor = o.optString("actor"),
                        clazz = o.optString("clazz"),
                        blurb = o.optString("blurb"),
                        serial = o.optInt("serial"),
                        typeId = o.optInt("typeId"),
                    ),
                    sourceIndex = o.optInt("sourceIndex"),
                    episodeIndex = o.optInt("episodeIndex"),
                    positionMs = o.optLong("positionMs"),
                    durationMs = o.optLong("durationMs"),
                    updatedAt = o.optLong("updatedAt"),
                )
            }.sortedByDescending { it.updatedAt }
        }.getOrDefault(emptyList())
        return parsed.ifEmpty { legacy(context)?.let { listOf(it) } ?: emptyList() }
    }

    private fun write(context: Context, list: List<MovieHistory>) {
        val arr = JSONArray()
        list.forEach { h ->
            arr.put(JSONObject().apply {
                put("vodId", h.item.id); put("name", h.item.name); put("pic", h.item.pic)
                put("year", h.item.year); put("area", h.item.area); put("remarks", h.item.remarks)
                put("actor", h.item.actor); put("clazz", h.item.clazz); put("blurb", h.item.blurb)
                put("serial", h.item.serial); put("typeId", h.item.typeId)
                put("sourceIndex", h.sourceIndex)
                put("episodeIndex", h.episodeIndex); put("positionMs", h.positionMs)
                put("durationMs", h.durationMs)
                put("updatedAt", h.updatedAt)
            })
        }
        prefs(context).edit().putString(K_LIST, arr.toString()).apply()
    }

    private fun legacy(context: Context): MovieHistory? {
        val p = prefs(context)
        val id = p.getLong(K_ID, 0)
        if (id <= 0) return null
        return MovieHistory(
            item = MovieItem(id, p.getString(K_NAME, "").orEmpty(), p.getString(K_PIC, "").orEmpty(), typeId = p.getInt(K_TYPE, 0)),
            sourceIndex = p.getInt(K_SOURCE, 0),
            episodeIndex = p.getInt(K_EPISODE, 0),
            positionMs = p.getLong(K_POSITION, 0),
            durationMs = 0L,
            updatedAt = p.getLong(K_UPDATED, 0),
        )
    }

}
