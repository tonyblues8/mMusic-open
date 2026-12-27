package cn.mmusic.app.ui.mv

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import cn.mmusic.app.data.model.MvItem

/**
 * 视频播放页（R-173）：所有「视频播放」统一走这套抖音式竖滑界面 + 返回按钮。
 * 传什么列表就播什么列表；数据缺失（封面/标题）由 VideoCard 与 MvScreen 内部兜底。
 */
@Composable
fun MvPagerScreen(
    items: List<MvItem>,
    startIndex: Int = 0,
    startPositionMs: Long = 0L,
    onBack: () -> Unit,
    onOpenComments: (Long) -> Unit = {},
    onFullscreenChange: (Boolean) -> Unit = {},
) {
    Box(Modifier.fillMaxSize()) {
        MvScreen(
            onOpenComments = onOpenComments,
            seedItems = items,
            startIndex = startIndex,
            startPositionMs = startPositionMs,
            onFullscreenChange = onFullscreenChange,
        )
        IconButton(
            onClick = onBack,
            modifier = Modifier.align(Alignment.TopStart).statusBarsPadding().padding(6.dp),
        ) {
            Icon(
                Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = "返回",
                tint = cn.mmusic.app.ui.theme.TextOnDark,
            )
        }
    }
}
