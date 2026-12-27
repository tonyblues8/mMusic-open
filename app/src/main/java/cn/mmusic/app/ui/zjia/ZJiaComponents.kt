package cn.mmusic.app.ui.zjia

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import cn.mmusic.app.data.zjia.ZJiaAlbum
import cn.mmusic.app.data.zjia.ZJiaApi
import cn.mmusic.app.data.zjia.ZJiaDirectorySummary
import cn.mmusic.app.ui.components.VideoCard
import cn.mmusic.app.ui.theme.TextOnDark

/** Z家目录卡片：复用公共 VideoCard；类型/数量通过公开的 overlay 槽位叠在封面上。 */
@Composable
internal fun ZJiaAlbumGridCard(
    album: ZJiaAlbum,
    summary: ZJiaDirectorySummary? = null,
    loadSummary: Boolean = true,
    onSummary: ((ZJiaDirectorySummary) -> Unit)? = null,
    /** R-610：首页「全部目录」的 1-based 序号；搜索页不传（null）→ 不加序号。 */
    order: Int? = null,
    onClick: () -> Unit,
) {
    LaunchedEffect(album.path, loadSummary) {
        if (loadSummary && summary == null && onSummary != null) {
            ZJiaApi.directorySummary(album.path)?.let(onSummary)
        }
    }
    VideoCard(
        coverUrl = album.coverUrl,
        title = if (order != null) album.numberedTitle(order) else album.title.ifBlank { album.path },
        fallbackCoverUrl = album.coverFallbackUrl,
        modifier = Modifier.fillMaxWidth(),
        overlayContent = {
            summary?.let { info ->
                Row(
                    Modifier
                        .align(Alignment.TopStart)
                        .padding(6.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    if (info.hasAudio) ZJiaTypeTag(Icons.Default.MusicNote, "音频目录")
                    if (info.hasVideo) ZJiaTypeTag(Icons.Default.Movie, "视频目录")
                }
                Box(
                    Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .background(Color(0x99000000), RoundedCornerShape(8.dp))
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                ) {
                    Text(
                        "${info.mediaCount} 个",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextOnDark,
                    )
                }
            }
        },
        onClick = onClick,
    )
}

@Composable
private fun ZJiaTypeTag(icon: ImageVector, description: String) {
    Box(
        Modifier
            .size(22.dp)
            .background(Color(0x99000000), RoundedCornerShape(50)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            icon,
            contentDescription = description,
            tint = TextOnDark,
            modifier = Modifier.size(14.dp),
        )
    }
}
