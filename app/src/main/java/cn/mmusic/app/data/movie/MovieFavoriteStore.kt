package cn.mmusic.app.data.movie

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject

/** 本机影视收藏，最多 100 条。 */
object MovieFavoriteStore {
    private const val PREFS = "mmusic_movie_favorites"
    private const val KEY = "items"
    private const val MAX = 100
    private val _favorites = MutableStateFlow<List<MovieItem>>(emptyList())
    val favorites: StateFlow<List<MovieItem>> = _favorites

    /** 供「我的」页观察收藏变化；toggle/load 会同步更新。 */
    fun init(context: Context) {
        _favorites.value = load(context)
    }

    fun load(context: Context): List<MovieItem> {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null)
            ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                val id = o.optLong("id")
                if (id <= 0) return@mapNotNull null
                MovieItem(
                    id = id,
                    name = o.optString("name"),
                    pic = o.optString("pic"),
                    year = o.optString("year"),
                    area = o.optString("area"),
                    remarks = o.optString("remarks"),
                    actor = o.optString("actor"),
                    clazz = o.optString("clazz"),
                    blurb = o.optString("blurb"),
                    typeId = o.optInt("typeId"),
                )
            }
        }.getOrDefault(emptyList())
    }

    fun isFavorite(context: Context, id: Long): Boolean = load(context).any { it.id == id }

    /** @return true = 已收藏，false = 取消收藏 */
    fun toggle(context: Context, item: MovieItem): Boolean {
        val list = load(context)
        val exists = list.any { it.id == item.id }
        val next = if (exists) list.filter { it.id != item.id } else (listOf(item) + list).take(MAX)
        val arr = JSONArray()
        next.forEach { m ->
            arr.put(JSONObject().apply {
                put("id", m.id); put("name", m.name); put("pic", m.pic)
                put("year", m.year); put("area", m.area); put("remarks", m.remarks)
                put("actor", m.actor); put("clazz", m.clazz); put("blurb", m.blurb)
                put("typeId", m.typeId)
            })
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, arr.toString()).apply()
        _favorites.value = next
        return !exists
    }
}
