package cn.mmusic.app.ui.theme

import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import android.graphics.Typeface
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density

/** 暗色模式前景色 */
val TextOnDark = Color(0xFFF7F7F7)
/** 亮色模式前景色 —— R-155 */
val TextOnLight = Color(0xFF2E2E2E)

private val DarkScheme = darkColorScheme(
    primary = TextOnDark,
    onPrimary = Color(0xFF121212),
    secondary = MMusicRedDark,
    onSecondary = Color(0xFF121212),
    tertiary = TextOnDark,
    onTertiary = Color(0xFF121212),
    background = BgDark,
    onBackground = TextOnDark,
    surface = BgDarkElevated,
    onSurface = TextOnDark,
    surfaceVariant = BgDarkElevated,
    onSurfaceVariant = TextOnDark,
    error = MMusicRed,
    onError = TextOnDark,
    inverseSurface = BgDarkElevated,
    inverseOnSurface = TextOnDark,
    outline = TextOnDark,
    outlineVariant = Color(0x59F7F7F7),
    scrim = Color.Black,
)

private val LightScheme = lightColorScheme(
    primary = TextOnLight,
    onPrimary = Color(0xFFF7F7F7),
    secondary = Color(0xFF5A5A5A),
    onSecondary = Color(0xFFF7F7F7),
    tertiary = TextOnLight,
    onTertiary = Color(0xFFF7F7F7),
    background = Color(0xFFF3F3F3),
    onBackground = TextOnLight,
    surface = Color(0xFFFBFBFB),
    onSurface = TextOnLight,
    surfaceVariant = Color(0xFFE8E8E8),
    onSurfaceVariant = TextOnLight,
    error = Color(0xFFB3261E),
    onError = Color(0xFFF7F7F7),
    inverseSurface = Color(0xFF2E2E2E),
    inverseOnSurface = Color(0xFFF7F7F7),
    outline = TextOnLight,
    outlineVariant = Color(0x4D2E2E2E),
    scrim = Color.White,
)

/** 由皮肤 tokens 生成 ColorScheme（拿不到的其它角色沿用默认明/暗基色） */
private fun schemeFrom(t: SkinTokens, dark: Boolean): androidx.compose.material3.ColorScheme =
    if (dark) {
        darkColorScheme(
            primary = t.primary, onPrimary = t.onPrimary,
            secondary = t.secondary, onSecondary = t.onSecondary,
            tertiary = t.primary, onTertiary = t.onPrimary,
            background = t.background, onBackground = t.onBackground,
            surface = t.surface, onSurface = t.onBackground,
            surfaceVariant = t.surfaceVariant, onSurfaceVariant = t.onBackground,
            error = t.error, onError = t.onError,
            inverseSurface = t.surfaceVariant, inverseOnSurface = t.onBackground,
            outline = t.onBackground, outlineVariant = t.onBackground.copy(alpha = 0.35f),
            scrim = Color.Black,
        )
    } else {
        lightColorScheme(
            primary = t.primary, onPrimary = t.onPrimary,
            secondary = t.secondary, onSecondary = t.onSecondary,
            tertiary = t.primary, onTertiary = t.onPrimary,
            background = t.background, onBackground = t.onBackground,
            surface = t.surface, onSurface = t.onBackground,
            surfaceVariant = t.surfaceVariant, onSurfaceVariant = t.onBackground,
            error = t.error, onError = t.onError,
            inverseSurface = t.onBackground, inverseOnSurface = t.background,
            outline = t.onBackground, outlineVariant = t.onBackground.copy(alpha = 0.35f),
            scrim = Color.White,
        )
    }

/**
 * @param skin 皮肤名（阶段 7 / D-48，只做 tokens）；未知名称回退 default。
 */
@Composable
fun MMusicTheme(
    dark: Boolean = true,
    skin: String = cn.mmusic.app.data.config.AppConfig.theme,
    externalSkin: cn.mmusic.app.data.config.SkinDefinition? = null,
    assets: cn.mmusic.app.data.config.SkinAssets = cn.mmusic.app.data.config.SkinAssets(),
    elder: Boolean = false,
    content: @Composable () -> Unit,
) {
    val scheme = schemeFrom(SkinRegistry.resolve(skin, dark, externalSkin), dark)
    val layout = SkinRegistry.resolveLayout(skin, externalSkin)
    val bodyFont = remember(assets.bodyFont?.absolutePath) {
        assets.bodyFont?.let { f -> runCatching { FontFamily(Typeface.createFromFile(f)) }.getOrNull() }
    }
    val titleFont = remember(assets.titleFont?.absolutePath) {
        assets.titleFont?.let { f -> runCatching { FontFamily(Typeface.createFromFile(f)) }.getOrNull() }
    }
    val baseDensity = LocalDensity.current
    val effectiveDensity = remember(baseDensity, elder) {
        if (elder) Density(baseDensity.density, maxOf(baseDensity.fontScale, ELDER_FONT_SCALE)) else baseDensity
    }
    CompositionLocalProvider(
        LocalSkinLayout provides layout,
        LocalContentColor provides scheme.onBackground,
        LocalElderMode provides elder,
        LocalDensity provides effectiveDensity,
        LocalSkinAssets provides assets,
    ) {
        MaterialTheme(
            colorScheme = scheme,
            typography = skinTypography(androidx.compose.material3.Typography(), layout.fontScale, bodyFont, titleFont),
            shapes = skinShapes(layout),
        ) {
            content()
        }
    }
}

/** 当前是否暗色主题（背景遮罩要取反色） */
@Composable
fun isDarkTheme(): Boolean {
    val bg = MaterialTheme.colorScheme.background
    return (0.299f * bg.red + 0.587f * bg.green + 0.114f * bg.blue) < 0.5f
}
