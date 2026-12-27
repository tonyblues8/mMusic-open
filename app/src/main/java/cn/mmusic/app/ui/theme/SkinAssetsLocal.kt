package cn.mmusic.app.ui.theme

import androidx.compose.runtime.staticCompositionLocalOf
import cn.mmusic.app.data.config.SkinAssets

/** 当前活动皮肤包的资源（背景/字体/开屏/logo/图标）；内置皮肤为空，旧版独立 skin.json 不再读取。 */
val LocalSkinAssets = staticCompositionLocalOf { SkinAssets() }
