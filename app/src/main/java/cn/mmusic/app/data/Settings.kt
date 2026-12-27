package cn.mmusic.app.data

import android.content.Context
import android.content.SharedPreferences

/** 外观模式（R-419）：亮 / 暗 / 跟随系统（默认跟随系统；老用户没改过也迁到跟随系统） */
enum class ThemeMode { LIGHT, DARK, SYSTEM, ELDER }

/** 应用设置（音质偏好等），用 SharedPreferences 存，轻量。 */
object Settings {
    private const val PREF = "mmusic_settings"
    private const val KEY_QUALITY = "quality_level"
    /** 旧键：只用于迁移（存在=用户以前手动选过亮/暗） */
    private const val KEY_DARK_THEME = "dark_theme"
    private const val KEY_THEME_MODE = "theme_mode"
    private const val KEY_VOCAL_CANCEL = "vocal_cancel"
    private const val KEY_MINI_X = "movie_mini_x"
    private const val KEY_MINI_Y = "movie_mini_y"

    /** 亮/暗/跟随系统：全局可观察（外观统一在设置页，R-419） */
    private val _themeMode = kotlinx.coroutines.flow.MutableStateFlow(ThemeMode.SYSTEM)
    val themeModeFlow: kotlinx.coroutines.flow.StateFlow<ThemeMode> = _themeMode

    private var prefs: SharedPreferences? = null

    fun init(context: Context) {
        if (prefs == null) {
            prefs = context.applicationContext.getSharedPreferences(PREF, Context.MODE_PRIVATE)
            val p = prefs
            val stored = p?.getString(KEY_THEME_MODE, null)
                ?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() }
            val hadLegacy = p?.contains(KEY_DARK_THEME) == true
            _themeMode.value = stored ?: when {
                // 老用户：明确选过就保留 -> 转成亮/暗；没改过 -> 跟随系统
                hadLegacy -> if (p?.getBoolean(KEY_DARK_THEME, true) == true) ThemeMode.DARK else ThemeMode.LIGHT
                else -> ThemeMode.SYSTEM
            }
        }
    }

    var themeMode: ThemeMode
        get() = _themeMode.value
        set(value) {
            prefs?.edit()?.putString(KEY_THEME_MODE, value.name)?.apply()
            _themeMode.value = value
        }

    /** 人声消除（伴奏）开关 —— R-164 */
    var vocalCancel: Boolean
        get() = prefs?.getBoolean(KEY_VOCAL_CANCEL, false) ?: false
        set(value) {
            prefs?.edit()?.putBoolean(KEY_VOCAL_CANCEL, value)?.apply()
        }

    /**
     * 影视小窗位置：容器宽高的 0..1（-1 表示还没拖过，用默认右下角）。
     * 用比例而不是像素，换分辨率/横竖屏都不会跑到屏幕外。
     */
    /** 通用小窗位置（比例 0..1）：阶段 5 起两种小窗共用同一套存取，按 kind 区分（movie / ...） */
    fun miniX(kind: String): Float =
        prefs?.getFloat("mini_${kind}_x", Float.NaN)?.takeIf { !it.isNaN() }
            ?: if (kind == "movie") prefs?.getFloat(KEY_MINI_X, -1f) ?: -1f else -1f

    fun miniY(kind: String): Float =
        prefs?.getFloat("mini_${kind}_y", Float.NaN)?.takeIf { !it.isNaN() }
            ?: if (kind == "movie") prefs?.getFloat(KEY_MINI_Y, -1f) ?: -1f else -1f

    fun setMiniPosition(kind: String, x: Float, y: Float) {
        prefs?.edit()
            ?.putFloat("mini_${kind}_x", x)
            ?.putFloat("mini_${kind}_y", y)
            ?.apply()
        if (kind == "movie") {
            prefs?.edit()?.putFloat(KEY_MINI_X, x)?.putFloat(KEY_MINI_Y, y)?.apply()
        }
    }

    var movieMiniX: Float
        get() = prefs?.getFloat(KEY_MINI_X, -1f) ?: -1f
        set(value) {
            prefs?.edit()?.putFloat(KEY_MINI_X, value)?.apply()
        }

    var movieMiniY: Float
        get() = prefs?.getFloat(KEY_MINI_Y, -1f) ?: -1f
        set(value) {
            prefs?.edit()?.putFloat(KEY_MINI_Y, value)?.apply()
        }

    fun clearMovieMiniPosition() {
        prefs?.edit()?.remove(KEY_MINI_X)?.remove(KEY_MINI_Y)?.apply()
    }

    /** /song/url/v1 的 level 参数 */
    var quality: String
        get() = prefs?.getString(KEY_QUALITY, "exhigh") ?: "exhigh"
        set(value) {
            prefs?.edit()?.putString(KEY_QUALITY, value)?.apply()
        }
}

/** 音质档位，从低到高（降级时按这个顺序往上找） */
object QualityLevels {
    val ALL = listOf(
        "standard" to "标准",
        "higher" to "较高",
        "exhigh" to "极高",
        "lossless" to "无损",
        "hires" to "Hi-Res",
        "vivid" to "臻音全景",
    )

    fun label(level: String): String = ALL.firstOrNull { it.first == level }?.second ?: level

    /** 从 level 往下退的候选列表（含自己） */
    fun fallbackChain(level: String): List<String> {
        val index = ALL.indexOfFirst { it.first == level }
        if (index < 0) return listOf(level)
        return ALL.take(index + 1).map { it.first }.reversed()
    }
}
