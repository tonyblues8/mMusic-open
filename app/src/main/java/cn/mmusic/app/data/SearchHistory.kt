package cn.mmusic.app.data

import android.content.Context
import android.content.SharedPreferences

/** 搜索历史（本地，最近 20 条） */
object SearchHistory {
    private const val PREF = "mmusic_search"
    private const val KEY = "history"
    private var prefs: SharedPreferences? = null

    fun init(context: Context) {
        if (prefs == null) {
            prefs = context.applicationContext.getSharedPreferences(PREF, Context.MODE_PRIVATE)
        }
    }

    fun load(): List<String> =
        prefs?.getString(KEY, null)?.split("\n")?.filter { it.isNotBlank() }.orEmpty()

    fun add(keyword: String) {
        val clean = keyword.trim()
        if (clean.isEmpty()) return
        val current = load().toMutableList()
        current.removeAll { it == clean }
        current.add(0, clean)
        prefs?.edit()?.putString(KEY, current.take(20).joinToString("\n"))?.apply()
    }

    fun clear() = prefs?.edit()?.remove(KEY)?.apply()
}
