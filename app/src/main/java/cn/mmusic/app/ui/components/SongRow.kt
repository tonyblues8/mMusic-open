package cn.mmusic.app.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import cn.mmusic.app.data.model.imageSized

/**
 * 全 App 统一的歌曲行：序号（播放中换成跳动条）+ 封面 + 歌名/副标题 + 时长 + 「更多」菜单。
 * 歌单、歌手、我喜欢的音乐、最近播放都用它，保证样式一致。
 */
@Composable
fun SongRow(
    index: Int,
    title: String,
    subtitle: String?,
    coverUrl: String?,
    duration: String,
    isCurrent: Boolean = false,
    /** 本地文件没有封面时关掉封面位，行仍与全 App 一致 */
    showCover: Boolean = true,
    onClick: () -> Unit,
    onPlayNext: (() -> Unit)? = null,
    onDownload: (() -> Unit)? = null,
    onRemove: (() -> Unit)? = null,
    /** R-591：收藏列表等场景用「取消收藏」替代通用「删除」文案。 */
    removeLabel: String = "删除",
) {
    var menuOpen by remember { mutableStateOf(false) }

    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(30.dp), contentAlignment = Alignment.Center) {
            if (isCurrent) {
                PlayingBars()
            } else {
                Text(
                    "${index + 1}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (showCover) {
            AppCover(
                url = coverUrl?.imageSized(90),
                modifier = Modifier.size(42.dp).clip(RoundedCornerShape(6.dp)),
            )
            Spacer(Modifier.width(10.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(
                title,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Text(
            duration,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (onPlayNext != null || onDownload != null || onRemove != null) {
            Box {
                IconButton(onClick = { menuOpen = true }, modifier = Modifier.size(32.dp)) {
                    Icon(
                        Icons.Default.MoreVert,
                        contentDescription = "更多",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    onPlayNext?.let {
                        DropdownMenuItem(
                            text = { Text("下一首播放") },
                            onClick = { menuOpen = false; it() },
                        )
                    }
                    onDownload?.let {
                        DropdownMenuItem(
                            text = { Text("下载") },
                            onClick = { menuOpen = false; it() },
                        )
                    }
                    onRemove?.let {
                        DropdownMenuItem(
                            text = { Text(removeLabel) },
                            onClick = { menuOpen = false; it() },
                        )
                    }
                }
            }
        } else {
            Spacer(Modifier.width(8.dp))
        }
    }
}
