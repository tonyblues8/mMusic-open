package cn.mmusic.app.data.config

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject

/**
 * 播放平台的配置模型（D-47）：本地 config.json 为底，App 内设置页覆盖。
 *
 * 这就是「搭建者零代码搭一套系统」的入口：只改这个文件，不改代码。
 * 纯 Kotlin + kotlinx.serialization，方便 JVM 单测（见 ConfigCodecTest）。
 */
@Serializable
data class PlaybackConfig(
    val version: Int = 1,
    val site: SiteConfig = SiteConfig(),
    val music: MusicConfig = MusicConfig(),
    /** 启用的模块：music / movie / audiobook（未来）/ zhome（未来） */
    val modules: List<String> = listOf("music", "movie"),
    val defaults: PlaybackDefaults = PlaybackDefaults(),
    /** 皮肤名（tokens，阶段 7）；default = 内置 */
    val theme: String = "default",
    /**
     * 插件（阶段 7 / D-49）：v1 只做 `type=source` 数据源适配器（随 App 编译 + 配置启用，不做动态加载）。
     * 例：{ "id":"my-maccms", "type":"source", "enabled":true, "params":{ "adapter":"maccms", "baseUrl":"https://..." } }
     */
    val plugins: List<PluginConfig> = emptyList(),
    /** 播放缓存（阶段 8）：视频分段磁盘缓存，LRU，按 maxMb 限制 */
    val cache: CacheConfig = CacheConfig(),
)

@Serializable
data class CacheConfig(
    val enabled: Boolean = true,
    /** 缓存上限（MB）；0 = 不缓存 */
    val maxMb: Int = 128,
)

/** 一个插件配置：id 唯一；type 目前只有 source；params.adapter = 内置适配器 id（maccms/netease/mv） */
@Serializable
data class PluginConfig(
    val id: String,
    val type: String = "source",
    val enabled: Boolean = true,
    val params: Map<String, String> = emptyMap(),
)

/** v1 支持的内置数据源适配器 id（与 playback/source 的 BuiltInSources 对应） */
val KNOWN_SOURCE_ADAPTERS = listOf("maccms", "netease", "mv")

@Serializable
data class SiteConfig(
    val movie: MovieSiteConfig = MovieSiteConfig(),
    val danmaku: DanmakuSiteConfig = DanmakuSiteConfig(),
    /** R-594：Z家 9443 站点（与影视站点一样可在设置页覆盖） */
    val zjia: ZJiaSiteConfig = ZJiaSiteConfig(),
    val updateUrl: String = DEFAULT_UPDATE_URL,
)

@Serializable
data class MovieSiteConfig(
    /** Maccms 站点根地址（影视/登录/搜索/演员都走它） */
    val baseUrl: String = DEFAULT_MOVIE_BASE,
    /** 播放请求是否带 Referer（部分 CDN 防盗链必需） */
    val referer: Boolean = true,
)

@Serializable
data class DanmakuSiteConfig(
    /** 留空 = 跟随影视站点 */
    val baseUrl: String = "",
)

@Serializable
data class ZJiaSiteConfig(
    /** Z家 9443 媒体站根地址（目录/评论/封面/媒体文件都走它） */
    val baseUrl: String = DEFAULT_ZJIA_BASE,
    /** 留空 = 跟随 Z家站点 */
    val danmakuBaseUrl: String = "",
)

@Serializable
data class MusicConfig(
    /** 网易云 API 根地址；内置默认私服，留空才回退到 ApiConfig 中旧值 */
    val apiBase: String = DEFAULT_MUSIC_API,
)

@Serializable
data class PlaybackDefaults(
    val autoSource: Boolean = true,
    val autoQuality: Boolean = true,
    /**
     * 「连续播放」用户唯一开关（0.9.365 / R-417，默认开）：
     * 开 = 音乐队列自动下一首（含电台）、MV 自动下一支、影视自动下一集、音乐列表续播、影视续播、冷启动恢复；
     * 关 = 播完当前就停、不自动续播（「播放全部/电台/继续观看」这类显式入口仍连续）。
     * 旧键 autoNext / resume 兼容读入并推导本值（见 ConfigCodec.decode），随后废弃。
     */
    val continuousPlayback: Boolean = true,
    val retry: Int = 2,
    val speed: Double = 1.0,
)

/** 设置页里用户手动改过的值（只存“覆盖项”，没改过的不写） */
data class ConfigOverrides(
    val movieBaseUrl: String? = null,
    val movieReferer: Boolean? = null,
    val danmakuBaseUrl: String? = null,
    val zjiaBaseUrl: String? = null,
    val zjiaDanmakuBaseUrl: String? = null,
    val updateUrl: String? = null,
    val continuousPlayback: Boolean? = null,
    val retry: Int? = null,
    val speed: Double? = null,
    val autoSource: Boolean? = null,
    val cacheEnabled: Boolean? = null,
    val cacheMaxMb: Int? = null,
    val theme: String? = null,
) {
    val isEmpty: Boolean
        get() = movieBaseUrl == null && movieReferer == null && danmakuBaseUrl == null &&
            zjiaBaseUrl == null && zjiaDanmakuBaseUrl == null &&
            updateUrl == null && continuousPlayback == null && retry == null &&
            speed == null && autoSource == null && cacheEnabled == null &&
            cacheMaxMb == null && theme == null
}

/** 配置文件里这些键我们都认识；其它键给“未知键”警告（不失败） */
private val KNOWN_TOP = setOf("version", "site", "music", "modules", "defaults", "theme", "plugins", "cache")
private val KNOWN_CACHE = setOf("enabled", "maxMb")
private val KNOWN_PLUGIN = setOf("id", "type", "enabled", "params")
private val KNOWN_SITE = setOf("movie", "danmaku", "zjia", "updateUrl")
private val KNOWN_MOVIE = setOf("baseUrl", "referer")
private val KNOWN_DANMAKU = setOf("baseUrl")
private val KNOWN_ZJIA = setOf("baseUrl", "danmakuBaseUrl")
private val KNOWN_MUSIC = setOf("apiBase")
// autoNext / resume / skipIntro 是旧键：仍认识（免得报"未知键"），但单独给"已废弃"提示
private val KNOWN_DEFAULTS = setOf(
    "autoSource", "autoQuality", "continuousPlayback", "retry", "speed",
    "autoNext", "resume", "skipIntro",
)

data class ConfigIssue(val path: String, val message: String, val fatal: Boolean = false)

data class ConfigLoadResult(
    val config: PlaybackConfig,
    val issues: List<ConfigIssue>,
) {
    val fatals: List<ConfigIssue> get() = issues.filter { it.fatal }
}

object ConfigCodec {
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        encodeDefaults = true
        prettyPrint = true
    }

    /**
     * 解析 + 校验。永远返回一份可用配置：
     * - 语法错误/类型错误 → fatal，回落到 [PlaybackConfig] 默认值；
     * - 值不合法（URL、范围）→ 该字段回落默认 + fatal 提示（不崩）；
     * - 未知键 → 警告。
     */
    fun decode(text: String): ConfigLoadResult {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) {
            return ConfigLoadResult(PlaybackConfig(), listOf(ConfigIssue("(整个文件)", "配置为空，用内置默认值", fatal = true)))
        }
        val element: JsonElement = try {
            json.parseToJsonElement(trimmed)
        } catch (e: Exception) {
            return ConfigLoadResult(
                PlaybackConfig(),
                listOf(ConfigIssue("(JSON)", "配置文件不是合法 JSON：${e.message?.take(80) ?: "解析失败"}（第 ${lineOf(trimmed, "\"")} 行附近）", fatal = true)),
            )
        }
        val root = try {
            element.jsonObject
        } catch (e: Exception) {
            return ConfigLoadResult(PlaybackConfig(), listOf(ConfigIssue("(JSON)", "配置文件最外层需要是 { } 对象", fatal = true)))
        }
        val issues = ArrayList<ConfigIssue>()
        // 未知键（不阻止加载）
        unknownKeys(root, KNOWN_TOP, "", issues)
        root["site"]?.jsonObjectOrNull()?.let { site ->
            unknownKeys(site, KNOWN_SITE, "site", issues)
            site["movie"]?.jsonObjectOrNull()?.let { unknownKeys(it, KNOWN_MOVIE, "site.movie", issues) }
            site["danmaku"]?.jsonObjectOrNull()?.let { unknownKeys(it, KNOWN_DANMAKU, "site.danmaku", issues) }
            site["zjia"]?.jsonObjectOrNull()?.let { unknownKeys(it, KNOWN_ZJIA, "site.zjia", issues) }
        }
        root["music"]?.jsonObjectOrNull()?.let { unknownKeys(it, KNOWN_MUSIC, "music", issues) }
        root["defaults"]?.jsonObjectOrNull()?.let { d ->
            unknownKeys(d, KNOWN_DEFAULTS, "defaults", issues)
            if ("autoNext" in d) {
                issues += ConfigIssue("defaults.autoNext", "已废弃：由 defaults.continuousPlayback 统一控制（旧值已按 autoNext && resume 推导）")
            }
            if ("resume" in d) {
                issues += ConfigIssue("defaults.resume", "已废弃：由 defaults.continuousPlayback 统一控制（旧值已按 autoNext && resume 推导）")
            }
            if ("skipIntro" in d) {
                issues += ConfigIssue("defaults.skipIntro", "已废弃：片头片尾改为在播放页设置秒数（秒数>0 即生效），不再有全局开关")
            }
        }
        root["cache"]?.jsonObjectOrNull()?.let { unknownKeys(it, KNOWN_CACHE, "cache", issues) }
        root["plugins"]?.let { el ->
            runCatching {
                el.jsonArray.forEachIndexed { i, p ->
                    p.jsonObjectOrNull()?.let { unknownKeys(it, KNOWN_PLUGIN, "plugins[$i]", issues) }
                }
            }
        }

        // 旧配置迁移：没写 continuousPlayback 时，用 autoNext && resume 推导（用户确认的规则）
        val decodedRoot: JsonObject = run {
            val d = root["defaults"]?.jsonObjectOrNull()
            if (d != null && "continuousPlayback" !in d && ("autoNext" in d || "resume" in d)) {
                val autoNext = (d["autoNext"] as? JsonPrimitive)?.content?.toBooleanStrictOrNull() ?: true
                val resume = (d["resume"] as? JsonPrimitive)?.content?.toBooleanStrictOrNull() ?: true
                JsonObject(
                    root + ("defaults" to JsonObject(d + ("continuousPlayback" to JsonPrimitive(autoNext && resume)))),
                )
            } else {
                root
            }
        }
        val config = try {
            json.decodeFromJsonElement(PlaybackConfig.serializer(), decodedRoot)
        } catch (e: Exception) {
            return ConfigLoadResult(
                PlaybackConfig(),
                issues + ConfigIssue("(类型)", "配置项类型不对（如数字写成了文字）：${e.message?.take(80) ?: "解码失败"}", fatal = true),
            )
        }
        validate(config, trimmed, issues)
        return ConfigLoadResult(config, issues)
    }

    fun encode(config: PlaybackConfig): String = json.encodeToString(PlaybackConfig.serializer(), config)

    private fun JsonElement.jsonObjectOrNull(): JsonObject? = runCatching { jsonObject }.getOrNull()

    private fun unknownKeys(obj: JsonObject, known: Set<String>, prefix: String, issues: MutableList<ConfigIssue>) {
        for (k in obj.keys) {
            if (k !in known) {
                val path = if (prefix.isEmpty()) k else "$prefix.$k"
                issues += ConfigIssue(path, "未知配置项（已忽略）")
            }
        }
    }

    private fun validate(config: PlaybackConfig, raw: String, issues: MutableList<ConfigIssue>) {
        fun urlCheck(path: String, value: String, allowEmpty: Boolean) {
            if (value.isBlank()) {
                if (!allowEmpty) issues += ConfigIssue(path, "不能为空", fatal = true)
                return
            }
            if (!value.startsWith("https://", ignoreCase = true)) {
                issues += ConfigIssue(path, "必须使用 https:// 地址（已禁止明文 HTTP，第 ${lineOf(raw, "\"baseUrl\"")} 行）", fatal = true)
            }
        }
        urlCheck("site.movie.baseUrl", config.site.movie.baseUrl, allowEmpty = false)
        urlCheck("site.danmaku.baseUrl", config.site.danmaku.baseUrl, allowEmpty = true)
        urlCheck("site.zjia.baseUrl", config.site.zjia.baseUrl, allowEmpty = false)
        urlCheck("site.zjia.danmakuBaseUrl", config.site.zjia.danmakuBaseUrl, allowEmpty = true)
        urlCheck("site.updateUrl", config.site.updateUrl, allowEmpty = true)
        urlCheck("music.apiBase", config.music.apiBase, allowEmpty = true)
        if (config.version != 1) {
            issues += ConfigIssue("version", "只支持 version=1（当前 ${config.version}）", fatal = true)
        }
        if (config.defaults.retry !in 0..5) {
            issues += ConfigIssue("defaults.retry", "重试次数需在 0~5（当前 ${config.defaults.retry}）", fatal = true)
        }
        if (config.defaults.speed !in 0.5..2.0) {
            issues += ConfigIssue("defaults.speed", "倍速需在 0.5~2.0（当前 ${config.defaults.speed}）", fatal = true)
        }
        if (config.modules.any { it !in setOf("music", "movie", "audiobook", "zhome") }) {
            issues += ConfigIssue("modules", "未知模块：${config.modules.filter { it !in setOf("music", "movie", "audiobook", "zhome") }}", fatal = true)
        }
        if (config.theme.isBlank()) {
            issues += ConfigIssue("theme", "主题名不能为空", fatal = true)
        }
        if (config.cache.maxMb !in 0..4096) {
            issues += ConfigIssue("cache.maxMb", "缓存上限需在 0~4096（当前 ${config.cache.maxMb}）", fatal = true)
        }
        val seenIds = HashSet<String>()
        config.plugins.forEachIndexed { i, p ->
            val path = "plugins[$i]"
            if (p.id.isBlank()) {
                issues += ConfigIssue("$path.id", "插件 id 不能为空（已忽略）")
            } else if (!seenIds.add(p.id)) {
                issues += ConfigIssue("$path.id", "插件 id 重复：${p.id}（只保留第一个）")
            }
            if (p.type != "source") {
                issues += ConfigIssue("$path.type", "只支持 type=source（当前 ${p.type}，已忽略）")
            }
            val adapter = p.params["adapter"]?.trim().orEmpty()
            if (adapter.isEmpty()) {
                issues += ConfigIssue("$path.params.adapter", "缺少 adapter（${KNOWN_SOURCE_ADAPTERS.joinToString(" / ")}）")
            } else if (adapter !in KNOWN_SOURCE_ADAPTERS) {
                issues += ConfigIssue("$path.params.adapter", "未知 adapter：$adapter（已忽略）")
            }
            val url = p.params["baseUrl"] ?: p.params["apiBase"]
            if (!url.isNullOrBlank() && !url.startsWith("https://", ignoreCase = true)) {
                issues += ConfigIssue("$path.params.baseUrl", "必须使用 https:// 地址（已禁止明文 HTTP）")
            }
        }
    }

    /** 找某个键第一次出现所在行（用于人话提示，粗略但够用） */
    private fun lineOf(raw: String, token: String): Int {
        val idx = raw.indexOf(token)
        if (idx < 0) return 1
        return raw.substring(0, idx).count { it == '\n' } + 1
    }

    /** 校验通过且有 fatal 时，对应字段回落默认（保底可运行） */
    fun sanitize(result: ConfigLoadResult): PlaybackConfig {
        if (result.fatals.isEmpty()) return result.config
        val c = result.config
        val d = PlaybackConfig()
        return c.copy(
            version = d.version,
            site = c.site.copy(
                movie = if (c.site.movie.baseUrl.startsWith("http")) c.site.movie else d.site.movie,
                danmaku = if (c.site.danmaku.baseUrl.isBlank() || c.site.danmaku.baseUrl.startsWith("http")) c.site.danmaku else d.site.danmaku,
                zjia = c.site.zjia.copy(
                    baseUrl = if (c.site.zjia.baseUrl.startsWith("http")) c.site.zjia.baseUrl else d.site.zjia.baseUrl,
                    danmakuBaseUrl = if (c.site.zjia.danmakuBaseUrl.isBlank() || c.site.zjia.danmakuBaseUrl.startsWith("http")) c.site.zjia.danmakuBaseUrl else d.site.zjia.danmakuBaseUrl,
                ),
                updateUrl = if (c.site.updateUrl.isBlank() || c.site.updateUrl.startsWith("http")) c.site.updateUrl else d.site.updateUrl,
            ),
            music = if (c.music.apiBase.isBlank() || c.music.apiBase.startsWith("http")) c.music else d.music,
            defaults = d.defaults,
            modules = if (c.modules.all { it in setOf("music", "movie", "audiobook", "zhome") }) c.modules else d.modules,
            theme = c.theme.ifBlank { d.theme },
            plugins = c.plugins.filter { it.id.isNotBlank() && it.type == "source" && (it.params["adapter"]?.trim() in KNOWN_SOURCE_ADAPTERS) },
            cache = if (c.cache.maxMb in 0..4096) c.cache else d.cache,
        )
    }
}

/** 配置 + 覆盖 → 生效值（纯函数，可单测） */
fun PlaybackConfig.applyOverrides(o: ConfigOverrides): PlaybackConfig {
    if (o.isEmpty) return this
    return copy(
        site = site.copy(
            movie = site.movie.copy(
                baseUrl = o.movieBaseUrl ?: site.movie.baseUrl,
                referer = o.movieReferer ?: site.movie.referer,
            ),
            danmaku = site.danmaku.copy(baseUrl = o.danmakuBaseUrl ?: site.danmaku.baseUrl),
            zjia = site.zjia.copy(
                baseUrl = o.zjiaBaseUrl ?: site.zjia.baseUrl,
                danmakuBaseUrl = o.zjiaDanmakuBaseUrl ?: site.zjia.danmakuBaseUrl,
            ),
            updateUrl = o.updateUrl ?: site.updateUrl,
        ),
        defaults = defaults.copy(
            continuousPlayback = o.continuousPlayback ?: defaults.continuousPlayback,
            retry = o.retry ?: defaults.retry,
            speed = o.speed ?: defaults.speed,
            autoSource = o.autoSource ?: defaults.autoSource,
        ),
        cache = cache.copy(
            enabled = o.cacheEnabled ?: cache.enabled,
            maxMb = o.cacheMaxMb ?: cache.maxMb,
        ),
        theme = o.theme ?: theme,
    )
}

/** 某个数据源适配器的启用插件（type=source、adapter 匹配、id 非空、去重、保持配置顺序） */
fun PlaybackConfig.sourcePlugins(adapter: String): List<PluginConfig> {
    if (adapter !in KNOWN_SOURCE_ADAPTERS) return emptyList()
    val seen = HashSet<String>()
    return plugins.asSequence()
        .filter { it.enabled && it.type == "source" && it.id.isNotBlank() }
        .filter { it.params["adapter"]?.trim() == adapter }
        .filter { seen.add(it.id) }
        .toList()
}

/** 插件里配置的地址（baseUrl 或 apiBase）；不是 http(s) 开头就当没配（回退内置配置，不能让坏配置把功能弄挂） */
fun PluginConfig.baseParam(): String {
    val v = (params["baseUrl"] ?: params["apiBase"] ?: "").trim().trimEnd('/')
    return if (v.startsWith("http://") || v.startsWith("https://")) v else ""
}

/**
 * 影视/弹幕/登录用的站点地址（去尾斜杠）。
 * 阶段 7：启用的 `maccms` 插件给了 baseUrl 就优先用它（配置启用/禁用适配器），否则回退内置 `site.movie.baseUrl`。
 */
/** 业务接口根地址只允许 HTTPS；旧配置里的 http:// 自动升级为 https://（不降级）。 */
internal fun forceHttpsBase(url: String): String =
    if (url.startsWith("http://", ignoreCase = true)) "https://" + url.substring(7) else url

fun PlaybackConfig.movieBase(): String = forceHttpsBase(
    sourcePlugins("maccms").map { it.baseParam() }.firstOrNull { it.isNotBlank() }
        ?: site.movie.baseUrl.trimEnd('/'),
)

fun PlaybackConfig.danmakuBase(): String =
    forceHttpsBase(site.danmaku.baseUrl.trimEnd('/').ifBlank { movieBase() })
fun PlaybackConfig.zjiaBase(): String = forceHttpsBase(site.zjia.baseUrl.trimEnd('/'))
fun PlaybackConfig.zjiaDanmakuBase(): String =
    forceHttpsBase(site.zjia.danmakuBaseUrl.trimEnd('/').ifBlank { zjiaBase() })
fun PlaybackConfig.updateUrl(): String {
    val u = forceHttpsBase(site.updateUrl.trimEnd('/'))
    // R-624：旧的默认 APK 直链/旧路径自动迁移到 sha256 清单；自定义新 URL 不动。
    return if (u == LEGACY_UPDATE_URL || u == LEGACY_UPDATE_URL_OLD) UPDATE_MANIFEST_URL else u
}

/** 音乐 API 根地址：启用的 `netease` 插件优先，其次配置里的 music.apiBase（空 = 用设置页里的 ApiConfig） */
fun PlaybackConfig.musicApiBase(): String = forceHttpsBase(
    sourcePlugins("netease").map { it.baseParam() }.firstOrNull { it.isNotBlank() }
        ?: music.apiBase.trimEnd('/'),
)

const val DEFAULT_MUSIC_API = "https://mv.6deng.cn:21216"
const val DEFAULT_MOVIE_BASE = "https://mv.6deng.cn:7443"
const val DEFAULT_ZJIA_BASE = "https://mv.6deng.cn:9443"
const val UPDATE_MANIFEST_URL = "https://mv.6deng.cn:8443/app/mMusic/update.json"
const val LEGACY_UPDATE_URL = "https://mv.6deng.cn:8443/app/mMusic/mMusic.apk"
const val LEGACY_UPDATE_URL_OLD = "https://mv.6deng.cn:8443/app/mMusic.apk"
const val DEFAULT_UPDATE_URL = UPDATE_MANIFEST_URL
