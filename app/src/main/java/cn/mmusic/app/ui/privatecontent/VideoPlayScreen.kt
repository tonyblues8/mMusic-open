package cn.mmusic.app.ui.privatecontent

import androidx.compose.runtime.Composable
import cn.mmusic.app.data.model.MvItem
import cn.mmusic.app.ui.mv.MvPagerScreen

/**
 * 独家放送的视频播放（R-173）：复用统一的视频播放页 MvPagerScreen，
 * 保证和 MV tab / 歌手 MV 的播放界面完全一致。
 */
@Composable
fun VideoPlayScreen(
    id: Long,
    title: String,
    coverUrl: String?,
    onBack: () -> Unit,
    onOpenComments: (Long) -> Unit = {},
) {
    // 有整批视频就用整批（可上下滑切换），否则退回单条（R-182）
    val seeded = cn.mmusic.app.ui.mv.MvSeed.items
    val items = if (seeded.any { it.id == id }) seeded else listOf(
        MvItem(
            id = id,
            name = title.ifBlank { "未知视频" },
            cover = coverUrl,
        ),
    )
    val start = items.indexOfFirst { it.id == id }.coerceAtLeast(0)
    MvPagerScreen(
        items = items,
        startIndex = start,
        onBack = onBack,
        onOpenComments = onOpenComments,
    )
}
