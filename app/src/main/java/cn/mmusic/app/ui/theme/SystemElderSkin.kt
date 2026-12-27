package cn.mmusic.app.ui.theme

import androidx.compose.runtime.staticCompositionLocalOf
import cn.mmusic.app.data.config.SkinColors
import cn.mmusic.app.data.config.SkinDefinition
import cn.mmusic.app.data.config.SkinLayout

/**
 * 长者模式：系统预设皮肤（以暗色为底做高对比 + 更大间距/圆角/小窗），只读；不是用户可编辑的自定义皮肤。
 * 2026-12-16 用户纠正：长者模式应在暗色模式基础上调整（0.9.376 误做成亮色，0.9.377 起使用 dark 一套）。
 */
object SystemElderSkin {
    const val ID = "system-elder"
    const val LABEL = "长者模式"
    /** 长者模式强制使用暗色主题（MainActivity: ThemeMode.ELDER -> darkTheme=true） */
    const val BASE_DARK = true

    val definition: SkinDefinition = SkinDefinition(
        version = 1,
        id = ID,
        label = LABEL,
        light = SkinColors(
            primary = "#111111", onPrimary = "#FFFFFF",
            secondary = "#9A1B1B", onSecondary = "#FFFFFF",
            background = "#FFFFFF", onBackground = "#111111",
            surface = "#F7F7F7", surfaceVariant = "#E6E6E6",
            error = "#B00020", onError = "#FFFFFF",
        ),
        dark = SkinColors(
            primary = "#FFFFFF", onPrimary = "#000000",
            secondary = "#FF8A80", onSecondary = "#000000",
            background = "#000000", onBackground = "#FFFFFF",
            surface = "#121212", surfaceVariant = "#242424",
            error = "#FF8A80", onError = "#000000",
        ),
        layout = SkinLayout(
            fontScale = 1.0f,
            radiusExtraSmall = 6, radiusSmall = 10, radiusMedium = 14, radiusLarge = 18, radiusExtraLarge = 28,
            spacingSmall = 12, spacingMedium = 16, spacingLarge = 20,
            miniCorner = 16, miniButton = 32, miniBorderAlpha = 1f,
        ),
    )
}

/** 是否长者模式：关键触控（底部导航/播放传输/影视控制）按系统预设放大 */
val LocalElderMode = staticCompositionLocalOf { false }

/** 长者模式字号倍率（通过 LocalDensity.fontScale，覆盖硬编码 sp；上限 1.25，已小于皮肤 1.30 上限） */
const val ELDER_FONT_SCALE = 1.25f
