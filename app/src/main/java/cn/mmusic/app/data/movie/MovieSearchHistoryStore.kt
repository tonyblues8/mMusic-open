package cn.mmusic.app.data.movie

import android.content.Context
import org.json.JSONArray

/** 本地影视搜索历史，最多 10 条。 */
object MovieSearchHistoryStore {
    private const val PREFS = "mmusic_movie_search"
    private const val KEY = "history"

    fun load(context: Context): List<String> = runCatching {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null)
            ?: return emptyList()
        val arr = JSONArray(raw)
        (0 until arr.length()).mapNotNull { i -> arr.optString(i).takeIf { it.isNotBlank() } }
    }.getOrDefault(emptyList())

    fun add(context: Context, keyword: String): List<String> {
        val q = keyword.trim()
        if (q.isEmpty()) return load(context)
        val list = (listOf(q) + load(context).filter { it != q }).take(10)
        val arr = JSONArray(); list.forEach { arr.put(it) }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, arr.toString()).apply()
        return list
    }

    fun clear(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove(KEY).apply()
    }
}
