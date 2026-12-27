package cn.mmusic.app.data.config

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.File

/**
 * 配置入口（D-47）：`filesDir/config.json` 为底，App 内设置页只写“覆盖项”。
 *
 * 优先级：内置默认 < config.json < 设置页覆盖（仅用户手动改过的键）。
 * 解析失败不崩：用默认值 + 人话提示（见 [state]）。
 */
object AppConfig {
    private const val OVERRIDES_PREF = "mmusic_overrides"
    private const val KEY_MOVIE_BASE = "movie_base"
    private const val KEY_MOVIE_REFERER = "movie_referer"
    private const val KEY_DANMAKU_BASE = "danmaku_base"
    private const val KEY_ZJIA_BASE = "zjia_base"
    private const val KEY_ZJIA_DANMAKU_BASE = "zjia_danmaku_base"
    private const val KEY_UPDATE_URL = "update_url"
    /** 旧键（只用于迁移读入，不再写入） */
    private const val KEY_AUTO_NEXT = "auto_next"
    private const val KEY_SKIP_INTRO = "skip_intro"
    private const val KEY_CONTINUOUS = "continuous"
    private const val KEY_RETRY = "retry"
    private const val KEY_SPEED = "speed"
    private const val KEY_AUTO_SOURCE = "auto_source"
    private const val KEY_CACHE_ENABLED = "cache_enabled"
    private const val KEY_CACHE_MAX = "cache_max"
    private const val KEY_THEME = "theme"

    data class Snapshot(
        /** 文件里的配置（已 sanitize） */
        val file: PlaybackConfig,
        /** 生效配置（文件 + 覆盖） */
        val resolved: PlaybackConfig,
        val issues: List<ConfigIssue>,
        val overrides: ConfigOverrides,
        val path: String,
        val hasFile: Boolean,
    )

    private var app: Context? = null
    private var prefs: SharedPreferences? = null
    @Volatile private var fileConfig: PlaybackConfig = PlaybackConfig()
    @Volatile private var issues: List<ConfigIssue> = emptyList()
    @Volatile private var overrides: ConfigOverrides = ConfigOverrides()
    @Volatile private var resolved: PlaybackConfig = PlaybackConfig()
    @Volatile private var loaded: Boolean = false

    private val _state = MutableStateFlow(Snapshot(PlaybackConfig(), PlaybackConfig(), emptyList(), ConfigOverrides(), "", false))
    val state: StateFlow<Snapshot> = _state

    fun init(context: Context) {
        if (loaded) return
        app = context.applicationContext
        prefs = app!!.getSharedPreferences(OVERRIDES_PREF, Context.MODE_PRIVATE)
        loadOverrides()
        reload()
        loaded = true
    }

    /** 重新读 config.json（导入/外部修改后调用） */
    fun reload() {
        val ctx = app ?: return
        val f = configFile(ctx)
        if (f.exists()) {
            val text = runCatching { f.readText() }.getOrDefault("")
            val result = ConfigCodec.decode(text)
            fileConfig = ConfigCodec.sanitize(result)
            issues = result.issues
        } else {
            fileConfig = PlaybackConfig()
            issues = emptyList()
        }
        recompute()
    }

    private fun recompute() {
        resolved = fileConfig.applyOverrides(overrides)
        // 音乐 API：旧 ApiConfig 优先，config.json 的 apiBase 兜底（其内置默认是 DEFAULT_MUSIC_API）
        runCatching { cn.mmusic.app.data.api.ApiConfig.setFileBase(resolved.musicApiBase()) }
        _state.value = Snapshot(
            file = fileConfig,
            resolved = resolved,
            issues = issues,
            overrides = overrides,
            path = configFile(app!!).absolutePath,
            hasFile = configFile(app!!).exists(),
        )
    }

    // ---- 生效值（业务代码只读这些） ----
    val movieBaseUrl: String get() = resolved.movieBase()
    val cache: CacheConfig get() = resolved.cache
    val movieReferer: Boolean get() = resolved.site.movie.referer
    val danmakuBaseUrl: String get() = resolved.danmakuBase()
    val zjiaBaseUrl: String get() = resolved.zjiaBase()
    val zjiaDanmakuBaseUrl: String get() = resolved.zjiaDanmakuBase()
    val updateUrl: String get() = resolved.updateUrl()
    val defaults: PlaybackDefaults get() = resolved.defaults
    val theme: String get() = resolved.theme
    val modules: List<String> get() = resolved.modules

    // ---- 文件 ----
    fun configFile(context: Context = app!!): File = File(context.filesDir, "config.json")

    /** 导入：解析失败（fatal）不写文件；成功写文件并生效。返回解析结果供 UI 提示。 */
    fun importText(text: String): ConfigLoadResult {
        val result = ConfigCodec.decode(text)
        if (result.fatals.isNotEmpty()) return result
        runCatching { configFile(app!!).writeText(text) }
        reload()
        return result
    }

    /** 导出当前生效配置（含覆盖项） */
    fun exportText(): String = ConfigCodec.encode(resolved)

    /** 删除配置文件（保留设置页覆盖） */
    fun deleteConfigFile() {
        runCatching { configFile(app!!).delete() }
        reload()
    }

    // ---- 覆盖项 ----
    private fun loadOverrides() {
        val p = prefs ?: return
        fun s(key: String): String? = p.getString(key, null)?.takeIf { it.isNotBlank() }
        overrides = ConfigOverrides(
            movieBaseUrl = s(KEY_MOVIE_BASE)?.let { normalizeUrl(it) },
            movieReferer = if (p.contains(KEY_MOVIE_REFERER)) p.getBoolean(KEY_MOVIE_REFERER, true) else null,
            danmakuBaseUrl = s(KEY_DANMAKU_BASE)?.let { normalizeUrl(it) },
            zjiaBaseUrl = s(KEY_ZJIA_BASE)?.let { normalizeUrl(it) },
            zjiaDanmakuBaseUrl = s(KEY_ZJIA_DANMAKU_BASE)?.let { normalizeUrl(it) },
            updateUrl = s(KEY_UPDATE_URL)?.let { normalizeUrl(it) },
            // 迁移：新键优先；没有新键但老键存在（用户以前手动关过"自动连播"）→ 视为关闭
            continuousPlayback = when {
                p.contains(KEY_CONTINUOUS) -> p.getBoolean(KEY_CONTINUOUS, true)
                p.contains(KEY_AUTO_NEXT) -> p.getBoolean(KEY_AUTO_NEXT, true)
                else -> null
            },
            retry = if (p.contains(KEY_RETRY)) p.getInt(KEY_RETRY, 2) else null,
            speed = if (p.contains(KEY_SPEED)) p.getFloat(KEY_SPEED, 1f).toDouble() else null,
            autoSource = if (p.contains(KEY_AUTO_SOURCE)) p.getBoolean(KEY_AUTO_SOURCE, true) else null,
            cacheEnabled = if (p.contains(KEY_CACHE_ENABLED)) p.getBoolean(KEY_CACHE_ENABLED, true) else null,
            cacheMaxMb = if (p.contains(KEY_CACHE_MAX)) p.getInt(KEY_CACHE_MAX, 128) else null,
            theme = s(KEY_THEME),
        )
    }

    fun setOverrides(o: ConfigOverrides) {
        overrides = o
        writeOverrides()
        recompute()
    }

    private fun writeOverrides() {
        val p = prefs ?: return
        val e = p.edit().clear()
        overrides.movieBaseUrl?.let { e.putString(KEY_MOVIE_BASE, it) }
        overrides.movieReferer?.let { e.putBoolean(KEY_MOVIE_REFERER, it) }
        overrides.danmakuBaseUrl?.let { e.putString(KEY_DANMAKU_BASE, it) }
        overrides.zjiaBaseUrl?.let { e.putString(KEY_ZJIA_BASE, it) }
        overrides.zjiaDanmakuBaseUrl?.let { e.putString(KEY_ZJIA_DANMAKU_BASE, it) }
        overrides.updateUrl?.let { e.putString(KEY_UPDATE_URL, it) }
        overrides.continuousPlayback?.let {
            e.putBoolean(KEY_CONTINUOUS, it)
            e.remove(KEY_AUTO_NEXT)
            e.remove(KEY_SKIP_INTRO)
        }
        overrides.retry?.let { e.putInt(KEY_RETRY, it) }
        overrides.speed?.let { e.putFloat(KEY_SPEED, it.toFloat()) }
        overrides.autoSource?.let { e.putBoolean(KEY_AUTO_SOURCE, it) }
        overrides.cacheEnabled?.let { e.putBoolean(KEY_CACHE_ENABLED, it) }
        overrides.cacheMaxMb?.let { e.putInt(KEY_CACHE_MAX, it) }
        overrides.theme?.let { e.putString(KEY_THEME, it) }
        e.apply()
    }

    fun clearOverrides() {
        prefs?.edit()?.clear()?.apply()
        overrides = ConfigOverrides()
        recompute()
    }

    fun normalizeUrl(raw: String): String {
        var u = raw.trim()
        if (u.isEmpty()) return ""
        if (!u.startsWith("http://") && !u.startsWith("https://")) u = "https://$u"
        if (u.startsWith("http://")) u = "https://" + u.substring(7)
        return u.trimEnd('/')
    }

    /** 是否已显式配置过影视站点（用于设置页提示） */
    fun configuredFrom(): String = when {
        !overrides.isEmpty -> "设置页覆盖"
        state.value.hasFile -> "config.json"
        else -> "内置默认"
    }
}
