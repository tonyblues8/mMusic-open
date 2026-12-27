package cn.mmusic.app.data.config

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject

/**
 * 皮肤模型（颜色 tokens + 有界版式 tokens）：内置三套 default/warm/midnight + `.mmskin` 包内的 skin.json。
 * 旧单文件 files/skin.json 已移除（R-447，不兼容、不迁移）；SkinCodec 仍用于包内 skin.json 与内置复制。
 */
@Serializable
data class SkinColors(
    val primary: String = "",
    val onPrimary: String = "",
    val secondary: String = "",
    val onSecondary: String = "",
    val background: String = "",
    val onBackground: String = "",
    val surface: String = "",
    val surfaceVariant: String = "",
    val error: String = "",
    val onError: String = "",
)

/**
 * 版式 tokens（第二步）：字号缩放 / 圆角 / 间距 / 小窗样式。与明暗无关。
 * 默认值 = 当前 Material3 默认（不改外观）。
 */
@Serializable
data class SkinLayout(
    /** 字号缩放倍率（0.85 ~ 1.30） */
    val fontScale: Float = 1.0f,
    /** 圆角（dp）：映射到 Material3 Shapes */
    val radiusExtraSmall: Int = 4,
    val radiusSmall: Int = 8,
    val radiusMedium: Int = 12,
    val radiusLarge: Int = 16,
    val radiusExtraLarge: Int = 28,
    /** 间距（dp）：共享设置页布局使用 */
    val spacingSmall: Int = 8,
    val spacingMedium: Int = 12,
    val spacingLarge: Int = 16,
    /** 小窗样式（悬浮视频小窗） */
    val miniCorner: Int = 12,
    val miniButton: Int = 24,
    val miniBorderAlpha: Float = 0.9f,
)

@Serializable
data class SkinDefinition(
    val version: Int = 1,
    val id: String,
    val label: String = "",
    val light: SkinColors = SkinColors(),
    val dark: SkinColors = SkinColors(),
    val layout: SkinLayout = SkinLayout(),
)

data class SkinLoadResult(
    val skin: SkinDefinition?,
    val issues: List<ConfigIssue> = emptyList(),
    val path: String = "",
    val hasFile: Boolean = false,
) {
    val fatals: List<ConfigIssue> get() = issues.filter { it.fatal }
}

object SkinCodec {
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        encodeDefaults = true
        prettyPrint = true
    }
    private val HEX = Regex("^#([0-9a-fA-F]{6})$")
    /** 与 ui.theme.SkinRegistry.names 保持一致的保留名（数据层不依赖 UI 层） */
    val BUILTIN_NAMES = listOf("default", "warm", "midnight")
    private val KNOWN_TOP = setOf("version", "id", "label", "light", "dark", "layout")
    private val KNOWN_LAYOUT = setOf(
        "fontScale", "radiusExtraSmall", "radiusSmall", "radiusMedium", "radiusLarge", "radiusExtraLarge",
        "spacingSmall", "spacingMedium", "spacingLarge", "miniCorner", "miniButton", "miniBorderAlpha",
    )
    private val KNOWN_COLORS = setOf(
        "primary", "onPrimary", "secondary", "onSecondary",
        "background", "onBackground", "surface", "surfaceVariant", "error", "onError",
    )

    fun isValidColor(v: String): Boolean = v.isBlank() || HEX.matches(v.trim())

    fun decode(text: String): SkinLoadResult {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) {
            return SkinLoadResult(null, listOf(ConfigIssue("(整个文件)", "皮肤文件为空，已回退内置皮肤", fatal = true)))
        }
        val root: JsonObject = try {
            json.parseToJsonElement(trimmed).jsonObject
        } catch (e: Exception) {
            return SkinLoadResult(null, listOf(ConfigIssue("(JSON)", "皮肤文件不是合法 JSON：${e.message?.take(60) ?: "解析失败"}", fatal = true)))
        }
        val issues = ArrayList<ConfigIssue>()
        root.keys.filter { it !in KNOWN_TOP }.forEach { issues += ConfigIssue(it, "未知配置项（已忽略）") }
        (root["layout"] as? JsonObject)?.keys?.filter { it !in KNOWN_LAYOUT }?.forEach {
            issues += ConfigIssue("layout.$it", "未知配置项（已忽略）")
        }
        val def = try {
            json.decodeFromJsonElement(SkinDefinition.serializer(), root)
        } catch (e: Exception) {
            return SkinLoadResult(null, issues + ConfigIssue("(类型)", "皮肤文件字段类型不对：${e.message?.take(60) ?: "解码失败"}", fatal = true))
        }
        if (def.version != 1) {
            return SkinLoadResult(null, issues + ConfigIssue("version", "只支持 version=1（当前 ${def.version}）", fatal = true))
        }
        if (def.id.isBlank()) {
            return SkinLoadResult(null, issues + ConfigIssue("id", "皮肤 id 不能为空", fatal = true))
        }
        if (def.id in BUILTIN_NAMES) {
            return SkinLoadResult(null, issues + ConfigIssue("id", "id 不能与内置皮肤同名（default/warm/midnight）", fatal = true))
        }
        // 逐色校验：写错的键回退（置空 = 用 default 的角色色）
        val light = sanitizeColors(def.light, "light", issues)
        val dark = sanitizeColors(def.dark, "dark", issues)
        val layout = sanitizeLayout(def.layout, issues)
        return SkinLoadResult(
            def.copy(label = def.label.ifBlank { def.id }, light = light, dark = dark, layout = layout),
            issues,
        )
    }

    /** 版式 tokens 逐项校验：超范围 → 提示并回退默认 */
    private fun sanitizeLayout(l: SkinLayout, issues: MutableList<ConfigIssue>): SkinLayout {
        val d = SkinLayout()
        fun int(path: String, v: Int, range: IntRange, def: Int): Int {
            if (v in range) return v
            issues += ConfigIssue("layout.$path", "需在 ${range.first}~${range.last}（当前 $v，已回退 $def）")
            return def
        }
        fun flt(path: String, v: Float, min: Float, max: Float, def: Float): Float {
            if (v.isFinite() && v in min..max) return v
            issues += ConfigIssue("layout.$path", "需在 $min~$max（当前 $v，已回退 $def）")
            return def
        }
        return SkinLayout(
            fontScale = flt("fontScale", l.fontScale, 0.85f, 1.30f, d.fontScale),
            radiusExtraSmall = int("radiusExtraSmall", l.radiusExtraSmall, 0..16, d.radiusExtraSmall),
            radiusSmall = int("radiusSmall", l.radiusSmall, 0..24, d.radiusSmall),
            radiusMedium = int("radiusMedium", l.radiusMedium, 0..32, d.radiusMedium),
            radiusLarge = int("radiusLarge", l.radiusLarge, 0..40, d.radiusLarge),
            radiusExtraLarge = int("radiusExtraLarge", l.radiusExtraLarge, 0..48, d.radiusExtraLarge),
            spacingSmall = int("spacingSmall", l.spacingSmall, 0..24, d.spacingSmall),
            spacingMedium = int("spacingMedium", l.spacingMedium, 0..32, d.spacingMedium),
            spacingLarge = int("spacingLarge", l.spacingLarge, 0..40, d.spacingLarge),
            miniCorner = int("miniCorner", l.miniCorner, 0..32, d.miniCorner),
            miniButton = int("miniButton", l.miniButton, 16..40, d.miniButton),
            miniBorderAlpha = flt("miniBorderAlpha", l.miniBorderAlpha, 0f, 1f, d.miniBorderAlpha),
        )
    }

    private fun sanitizeColors(c: SkinColors, mode: String, issues: MutableList<ConfigIssue>): SkinColors {
        fun chk(path: String, v: String): String {
            val t = v.trim()
            return if (isValidColor(t)) t else {
                issues += ConfigIssue("$mode.$path", "颜色格式不对（需要 #RRGGBB）：$v（已回退默认）")
                ""
            }
        }
        return c.copy(
            primary = chk("primary", c.primary),
            onPrimary = chk("onPrimary", c.onPrimary),
            secondary = chk("secondary", c.secondary),
            onSecondary = chk("onSecondary", c.onSecondary),
            background = chk("background", c.background),
            onBackground = chk("onBackground", c.onBackground),
            surface = chk("surface", c.surface),
            surfaceVariant = chk("surfaceVariant", c.surfaceVariant),
            error = chk("error", c.error),
            onError = chk("onError", c.onError),
        )
    }

    fun encode(def: SkinDefinition): String = json.encodeToString(SkinDefinition.serializer(), def)
}
