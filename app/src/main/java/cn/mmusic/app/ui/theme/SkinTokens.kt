package cn.mmusic.app.ui.theme

import androidx.compose.ui.graphics.Color
import cn.mmusic.app.data.config.SkinColors
import cn.mmusic.app.data.config.SkinDefinition
import cn.mmusic.app.data.config.SkinLayout

/**
 * 皮肤 tokens（阶段 7 / D-48）：**只改颜色**，不允许写代码/改布局。
 * 内置三套（default / warm / midnight）× 明暗两套；解析规则：未知名称/未知皮肤 → 回退 default。
 * 这里刻意只用 Compose Color，方便 JVM 单测（不依赖 Android 资源）。
 */
data class SkinTokens(
    val name: String,
    val label: String,
    val dark: Boolean,
    val primary: Color,
    val onPrimary: Color,
    val secondary: Color,
    val onSecondary: Color,
    val background: Color,
    val onBackground: Color,
    val surface: Color,
    val surfaceVariant: Color,
    val error: Color,
    val onError: Color,
)

object SkinRegistry {
    const val DEFAULT = "default"
    val names: List<String> = listOf(DEFAULT, "warm", "midnight")

    fun label(name: String): String = resolve(name, dark = true).label

    /**
     * 解析皮肤：名字大小写/空格容错；未知 → default（回退默认，不崩）。
     * 外置皮肤（skin.json）按 id 命中；没写/写错的颜色角色回退 default 同色角色。
     */
    fun resolve(name: String, dark: Boolean, external: SkinDefinition? = null): SkinTokens {
        val n = name.trim().lowercase()
        if (external != null && n == external.id.trim().lowercase()) {
            return externalTokens(external, dark)
        }
        return when (n) {
            "warm" -> if (dark) WARM_DARK else WARM_LIGHT
            "midnight" -> if (dark) MIDNIGHT_DARK else MIDNIGHT_LIGHT
            else -> if (dark) DEFAULT_DARK else DEFAULT_LIGHT
        }
    }

    /** 版式 tokens（第二步）：内置三套用默认版式；外置皮肤按 id 取它自己的 layout */
    fun resolveLayout(name: String, external: SkinDefinition? = null): SkinLayout {
        val n = name.trim().lowercase()
        return if (external != null && n == external.id.trim().lowercase()) {
            external.layout
        } else {
            SkinLayout()
        }
    }

    /** 外置皮肤 → SkinTokens（逐角色回退 default） */
    private fun externalTokens(def: SkinDefinition, dark: Boolean): SkinTokens {
        val base = if (dark) DEFAULT_DARK else DEFAULT_LIGHT
        val c: SkinColors = if (dark) def.dark else def.light
        fun pick(hex: String, fallback: Color): Color = parseHex(hex) ?: fallback
        return base.copy(
            name = def.id,
            label = def.label.ifBlank { def.id },
            dark = dark,
            primary = pick(c.primary, base.primary),
            onPrimary = pick(c.onPrimary, base.onPrimary),
            secondary = pick(c.secondary, base.secondary),
            onSecondary = pick(c.onSecondary, base.onSecondary),
            background = pick(c.background, base.background),
            onBackground = pick(c.onBackground, base.onBackground),
            surface = pick(c.surface, base.surface),
            surfaceVariant = pick(c.surfaceVariant, base.surfaceVariant),
            error = pick(c.error, base.error),
            onError = pick(c.onError, base.onError),
        )
    }

    private fun parseHex(hex: String): Color? {
        val v = hex.trim()
        if (v.length != 7 || !v.startsWith("#")) return null
        return runCatching { Color(("FF" + v.substring(1)).toLong(16)) }.getOrNull()
    }

    private val DEFAULT_DARK = SkinTokens(
        name = DEFAULT, label = "默认", dark = true,
        primary = TextOnDark, onPrimary = Color(0xFF121212),
        // secondary 作为全站强调色（0.9.365 起 MMusicRed 用法统一走 colorScheme.secondary）
        secondary = MMusicRed, onSecondary = Color(0xFF121212),
        background = BgDark, onBackground = TextOnDark,
        surface = BgDarkElevated, surfaceVariant = BgDarkElevated,
        error = MMusicRed, onError = TextOnDark,
    )

    private val DEFAULT_LIGHT = SkinTokens(
        name = DEFAULT, label = "默认", dark = false,
        primary = TextOnLight, onPrimary = Color(0xFFF7F7F7),
        secondary = MMusicRed, onSecondary = Color(0xFFF7F7F7),
        background = Color(0xFFF3F3F3), onBackground = TextOnLight,
        surface = Color(0xFFFBFBFB), surfaceVariant = Color(0xFFE8E8E8),
        error = Color(0xFFB3261E), onError = Color(0xFFF7F7F7),
    )

    private val WARM_LIGHT = SkinTokens(
        name = "warm", label = "暖色", dark = false,
        primary = Color(0xFF7A4E2D), onPrimary = Color(0xFFFFFFFF),
        secondary = Color(0xFFA0662E), onSecondary = Color(0xFFFFFFFF),
        background = Color(0xFFF7F1E8), onBackground = Color(0xFF33291F),
        surface = Color(0xFFFFF9F0), surfaceVariant = Color(0xFFEFE6D8),
        error = Color(0xFFB3261E), onError = Color(0xFFFFFFFF),
    )

    private val WARM_DARK = SkinTokens(
        name = "warm", label = "暖色", dark = true,
        primary = Color(0xFFF2E3CF), onPrimary = Color(0xFF2A1F14),
        secondary = Color(0xFFC08A52), onSecondary = Color(0xFF1F1A15),
        background = Color(0xFF1F1A15), onBackground = Color(0xFFF2E8DC),
        surface = Color(0xFF29221B), surfaceVariant = Color(0xFF342B22),
        error = Color(0xFFE86A5A), onError = Color(0xFF1F1A15),
    )

    private val MIDNIGHT_DARK = SkinTokens(
        name = "midnight", label = "深蓝", dark = true,
        primary = Color(0xFFE6EDF7), onPrimary = Color(0xFF0B1220),
        secondary = Color(0xFF4F7CFF), onSecondary = Color(0xFF0B1220),
        background = Color(0xFF0B1220), onBackground = Color(0xFFE6EDF7),
        surface = Color(0xFF121B2E), surfaceVariant = Color(0xFF1B2740),
        error = Color(0xFFFF6B6B), onError = Color(0xFF0B1220),
    )

    private val MIDNIGHT_LIGHT = SkinTokens(
        name = "midnight", label = "深蓝", dark = false,
        primary = Color(0xFF1B2A4A), onPrimary = Color(0xFFFFFFFF),
        secondary = Color(0xFF3B63C9), onSecondary = Color(0xFFFFFFFF),
        background = Color(0xFFEEF2FA), onBackground = Color(0xFF1B2A4A),
        surface = Color(0xFFFFFFFF), surfaceVariant = Color(0xFFDCE4F2),
        error = Color(0xFFB3261E), onError = Color(0xFFFFFFFF),
    )
}
