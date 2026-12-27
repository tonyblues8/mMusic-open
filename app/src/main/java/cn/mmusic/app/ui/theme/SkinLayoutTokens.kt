package cn.mmusic.app.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import cn.mmusic.app.data.config.SkinLayout

/**
 * 版式 tokens（皮肤第二步 / R-420）：字号缩放、圆角、间距、小窗样式。
 * 由 [MMusicTheme] 提供；共享组件用 [LocalSkinLayout] 取值，不要再写死这几个常量。
 * 默认值 = 当前 Material3 默认（不改外观）。
 */
val LocalSkinLayout = staticCompositionLocalOf { SkinLayout() }

/**
 * 按字号缩放 + 皮肤包字体生成 Typography：
 * - title/headline 系列用标题字体；body/label 系列用正文字体；对应字体为空时保持系统字体。
 * - fontScale=1 且没有包字体时原样返回。
 */
fun skinTypography(
    base: Typography = Typography(),
    fontScale: Float,
    bodyFont: FontFamily? = null,
    titleFont: FontFamily? = null,
): Typography {
    if (fontScale == 1.0f && bodyFont == null && titleFont == null) return base
    fun TextStyle.styled(family: FontFamily?): TextStyle {
        var s = if (family != null) copy(fontFamily = family) else this
        if (fontScale != 1.0f) {
            s = s.copy(
                fontSize = s.fontSize * fontScale,
                lineHeight = if (s.lineHeight != TextUnit.Unspecified) s.lineHeight * fontScale else s.lineHeight,
            )
        }
        return s
    }
    return base.copy(
        displayLarge = base.displayLarge.styled(titleFont),
        displayMedium = base.displayMedium.styled(titleFont),
        displaySmall = base.displaySmall.styled(titleFont),
        headlineLarge = base.headlineLarge.styled(titleFont),
        headlineMedium = base.headlineMedium.styled(titleFont),
        headlineSmall = base.headlineSmall.styled(titleFont),
        titleLarge = base.titleLarge.styled(titleFont),
        titleMedium = base.titleMedium.styled(titleFont),
        titleSmall = base.titleSmall.styled(titleFont),
        bodyLarge = base.bodyLarge.styled(bodyFont),
        bodyMedium = base.bodyMedium.styled(bodyFont),
        bodySmall = base.bodySmall.styled(bodyFont),
        labelLarge = base.labelLarge.styled(bodyFont),
        labelMedium = base.labelMedium.styled(bodyFont),
        labelSmall = base.labelSmall.styled(bodyFont),
    )
}

/** 圆角 tokens → Material3 Shapes（默认值与原 M3 一致：4/8/12/16/28） */
fun skinShapes(layout: SkinLayout): Shapes = Shapes(
    extraSmall = RoundedCornerShape(layout.radiusExtraSmall.dp),
    small = RoundedCornerShape(layout.radiusSmall.dp),
    medium = RoundedCornerShape(layout.radiusMedium.dp),
    large = RoundedCornerShape(layout.radiusLarge.dp),
    extraLarge = RoundedCornerShape(layout.radiusExtraLarge.dp),
)
