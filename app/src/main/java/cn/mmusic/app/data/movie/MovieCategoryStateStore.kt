package cn.mmusic.app.data.movie

import android.content.Context

data class MovieCategoryState(
    val parentId: Int,
    val childId: Int,
    val className: String,
    val area: String,
    val year: String,
    val lang: String,
    val by: String,
)

/** 分类页状态记忆：一级/二级/筛选/排序。 */
object MovieCategoryStateStore {
    private const val PREFS = "mmusic_movie_category"
    private const val KEY = "state"

    fun load(context: Context): MovieCategoryState? {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val parent = p.getInt("parent", 0)
        if (parent <= 0) return null
        return MovieCategoryState(
            parentId = parent,
            childId = p.getInt("child", 0),
            className = p.getString("class", "").orEmpty(),
            area = p.getString("area", "").orEmpty(),
            year = p.getString("year", "").orEmpty(),
            lang = p.getString("lang", "").orEmpty(),
            by = p.getString("by", "time").orEmpty().ifBlank { "time" },
        )
    }

    fun save(context: Context, state: MovieCategoryState) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putInt("parent", state.parentId)
            .putInt("child", state.childId)
            .putString("class", state.className)
            .putString("area", state.area)
            .putString("year", state.year)
            .putString("lang", state.lang)
            .putString("by", state.by)
            .apply()
    }
}
