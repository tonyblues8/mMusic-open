package cn.mmusic.app.data

import android.content.Context

/** 片头/片尾跳过的模块（R-418 / R-556）：秒数按模块各一份、全局有效；0 = 不跳过。 */
enum class SkipModule(val key: String, val label: String) {
    MOVIE("movie", "影视"),
    AUDIOBOOK("audiobook", "听书"),
    /** Z家 9443 直链音频（R-556）：与听书分开存，避免改听书设置影响 Z家 音频。 */
    ZJIA("zjia", "Z家音频"),
}

/**
 * 片头/片尾秒数存储（0.9.365 / R-418）：
 * - 按模块各一份（movie / audiobook / zjia），全模块全局有效；0 = 不跳过；
 * - 不再有"全局开关"：秒数 > 0 即生效；
 * - 旧版影视秒数存在 MovieHistoryStore 的 prefs（intro_skip / outro_skip）→ 首次读取时迁移到 movie。
 */
object SkipSettings {
    private const val PREFS = "mmusic_skip"
    private const val LEGACY_PREFS = "mmusic_movie_history"
    private const val LEGACY_INTRO = "intro_skip"
    private const val LEGACY_OUTRO = "outro_skip"
    private const val MIGRATED = "migrated_v1"

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun intro(context: Context, module: SkipModule): Int {
        migrateLegacy(context)
        return prefs(context).getInt("intro_${module.key}", 0).coerceIn(0, 300)
    }

    fun outro(context: Context, module: SkipModule): Int {
        migrateLegacy(context)
        return prefs(context).getInt("outro_${module.key}", 0).coerceIn(0, 300)
    }

    fun setIntro(context: Context, module: SkipModule, seconds: Int) {
        prefs(context).edit().putInt("intro_${module.key}", seconds.coerceIn(0, 300)).apply()
    }

    fun setOutro(context: Context, module: SkipModule, seconds: Int) {
        prefs(context).edit().putInt("outro_${module.key}", seconds.coerceIn(0, 300)).apply()
    }

    /** 影视 HLS 广告段自动跳过（默认开；按每集 playlist 的 discontinuity 对识别）。 */
    fun movieAdSkip(context: Context): Boolean =
        prefs(context).getBoolean("ad_skip_movie", true)

    fun setMovieAdSkip(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean("ad_skip_movie", enabled).apply()
    }

    /** 把旧的全局影视秒数迁到 movie 模块（只迁一次；新键已存在时不覆盖） */
    private fun migrateLegacy(context: Context) {
        val p = prefs(context)
        if (p.getBoolean(MIGRATED, false)) return
        val legacy = context.applicationContext.getSharedPreferences(LEGACY_PREFS, Context.MODE_PRIVATE)
        val editor = p.edit()
        if (legacy.contains(LEGACY_INTRO) && !p.contains("intro_${SkipModule.MOVIE.key}")) {
            editor.putInt("intro_${SkipModule.MOVIE.key}", legacy.getInt(LEGACY_INTRO, 0).coerceIn(0, 300))
        }
        if (legacy.contains(LEGACY_OUTRO) && !p.contains("outro_${SkipModule.MOVIE.key}")) {
            editor.putInt("outro_${SkipModule.MOVIE.key}", legacy.getInt(LEGACY_OUTRO, 0).coerceIn(0, 300))
        }
        editor.putBoolean(MIGRATED, true).apply()
    }
}
