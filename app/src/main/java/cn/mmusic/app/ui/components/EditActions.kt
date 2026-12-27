package cn.mmusic.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import kotlinx.coroutines.launch
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import cn.mmusic.app.data.api.CookieStore
import cn.mmusic.app.data.api.NeteaseClient
import cn.mmusic.app.data.api.PlaylistRepository
import cn.mmusic.app.data.api.UserRepository
import cn.mmusic.app.data.model.Track
import cn.mmusic.app.data.model.imageSized

/** 歌单/队列编辑模式底部操作栏（参考网易云：下一首播放 / 收藏到歌单 / 下载 / 删除下载） */
@Composable
fun EditActionBar(
    selectedCount: Int,
    onPlayNext: () -> Unit,
    onCollect: () -> Unit,
    onDownload: () -> Unit,
    onDeleteDownload: () -> Unit,
    deleteLabel: String = "删除下载",
    modifier: Modifier = Modifier,
) {
    val enabled = selectedCount > 0
    val color = if (enabled) MaterialTheme.colorScheme.onBackground
    else MaterialTheme.colorScheme.onBackground.copy(alpha = 0.35f)
    Row(
        modifier.fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface)
            .padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
    ) {
        listOf(
            "下一首播放" to onPlayNext,
            "收藏到歌单" to onCollect,
            "下载" to onDownload,
            deleteLabel to onDeleteDownload,
        ).forEach { (label, action) ->
            Text(
                label,
                color = color,
                style = MaterialTheme.typography.labelMedium,
                modifier = Modifier
                    .weight(1f)
                    .clickable(enabled = enabled, onClick = action)
                    .padding(vertical = 10.dp),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
        }
    }
}

/** 编辑模式的一行：复选框 + 封面 + 歌名/歌手 + 时长 */
@Composable
fun SelectableSongRow(
    track: Track,
    checked: Boolean,
    onToggle: () -> Unit,
    onClick: (() -> Unit)? = null,
) {
    Row(
        Modifier.fillMaxWidth()
            .clickable { if (onClick != null) onClick() else onToggle() }
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = checked, onCheckedChange = { onToggle() })
        AppCover(
            url = track.al?.picUrl?.imageSized(90),
            modifier = Modifier.size(42.dp).clip(RoundedCornerShape(6.dp)),
        )
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                track.name.ifBlank { "未知歌曲" },
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                track.artistsText.ifBlank { "未知歌手" },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Text(
            rememberTrackDurationText(track),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** 选择目标歌单（收藏到歌单） */
@Composable
fun CollectTracksDialog(songIds: List<Long>, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val cookies = remember { CookieStore(context) }
    val userRepo = remember { UserRepository(NeteaseClient(cookies), cookies) }
    val playlistRepo = remember { PlaylistRepository(NeteaseClient(cookies)) }
    var playlists by remember { mutableStateOf<List<cn.mmusic.app.data.model.CardItem>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var done by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf(false) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()

    LaunchedEffect(Unit) {
        val uid = runCatching { userRepo.currentProfile()?.userId }.getOrNull() ?: 0L
        if (uid > 0) playlists = userRepo.playlists(uid, 50, 0).first
        loading = false
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (done) "已收藏" else "收藏到歌单") },
        text = {
            when {
                loading -> Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(strokeWidth = 2.dp)
                }
                playlists.isEmpty() -> Text("没有可用的歌单（需要登录）")
                error -> Text("收藏失败：可能未登录，或该歌单不允许添加歌曲")
                done -> Text("已收藏到歌单")
                else -> Column(Modifier.heightIn(max = 360.dp)) {
                    playlists.take(30).forEach { p ->
                        Text(
                            p.name,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.fillMaxWidth()
                                .clickable {
                                    scope.launch {
                                        val ok = runCatching { playlistRepo.addTracks(p.id, songIds) }.getOrDefault(false)
                                        done = ok
                                        error = !ok
                                    }
                                }
                                .padding(vertical = 10.dp),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(if (done) "完成" else "取消") }
        },
    )
}
