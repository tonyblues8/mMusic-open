package cn.mmusic.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import cn.mmusic.app.data.model.formatPlayCount
import cn.mmusic.app.data.model.imageSized

/**
 * 视频卡片（R-173）：所有「视频播放列表」统一用这一个组件——
 * 16:9 封面 + 两行标题 + 可选播放量角标；封面/标题缺失都有兜底。
 */
@Composable
fun VideoCard(
    coverUrl: String?,
    title: String?,
    playCount: Long = 0,
    modifier: Modifier = Modifier,
    fallbackCoverUrl: String? = null,
    overlayContent: (@Composable BoxScope.() -> Unit)? = null,
    onClick: () -> Unit = {},
) {
    Column(modifier.clickable(onClick = onClick)) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(10.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant),
        ) {
            val url = coverUrl?.takeIf { it.isNotBlank() }?.imageSized(480)
            AppCover(
                url = url,
                // 没有封面时 AppCover 会给默认占位图
                contentDescription = title,
                modifier = Modifier.fillMaxSize(),
                fallbackUrl = fallbackCoverUrl,
            )
            Box(
                Modifier.align(Alignment.Center).size(40.dp),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Default.PlayArrow,
                    contentDescription = null,
                    tint = Color(0xE6F7F7F7),
                    modifier = Modifier.size(28.dp),
                )
            }
            overlayContent?.invoke(this)
            if (playCount > 0) {
                Row(
                    Modifier
                        .align(Alignment.TopEnd)
                        .padding(5.dp)
                        .background(Color(0x66000000), RoundedCornerShape(8.dp))
                        .padding(horizontal = 5.dp, vertical = 1.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Default.PlayArrow, null, tint = cn.mmusic.app.ui.theme.TextOnDark, modifier = Modifier.size(10.dp))
                    Text(
                        formatPlayCount(playCount),
                        color = cn.mmusic.app.ui.theme.TextOnDark,
                        style = MaterialTheme.typography.labelSmall,
                    )
                }
            }
        }
        Text(
            text = title?.takeIf { it.isNotBlank() } ?: "未知视频",
            style = MaterialTheme.typography.bodySmall,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 6.dp),
        )
    }
}
