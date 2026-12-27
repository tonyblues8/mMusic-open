package cn.mmusic.app.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.dp

/**
 * 全局布局基准（Layout 1.0）。
 * 新页面优先使用这里的值，不要各自写 12/14/18dp 的近似值。
 */
object AppDimens {
    val PageHorizontal = 16.dp
    val SectionGap = 24.dp
    val CardGap = 10.dp
    val GridGap = 12.dp
    val HeaderIcon = 40.dp
    val PosterRadius = 10.dp
    val CardRadius = 12.dp
    val ContentBottom = 24.dp
}

/**
 * 海报/人物网格列数：
 * 手机 3 列，600dp 以上 4 列，840dp 以上 5 列。
 */
@Composable
fun posterColumns(): Int {
    val width = LocalConfiguration.current.screenWidthDp
    return when {
        width < 600 -> 3
        width < 840 -> 4
        else -> 5
    }
}
