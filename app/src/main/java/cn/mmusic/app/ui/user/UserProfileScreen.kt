package cn.mmusic.app.ui.user

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import cn.mmusic.app.data.api.CookieStore
import cn.mmusic.app.data.api.NeteaseClient
import cn.mmusic.app.data.api.UserRepository
import cn.mmusic.app.data.model.CardItem
import cn.mmusic.app.ui.components.AppCover
import cn.mmusic.app.ui.components.AppTopBar
import cn.mmusic.app.ui.components.CoverCard
import cn.mmusic.app.ui.components.LoadingBox

/** 用户主页（搜索「用户」结果进入）：头像/昵称/简介 + TA 的歌单。 */
@Composable
fun UserProfileScreen(uid: Long, onBack: () -> Unit, onOpenPlaylist: (Long) -> Unit) {
    val context = LocalContext.current
    val cookies = remember { CookieStore(context) }
    val repo = remember { UserRepository(NeteaseClient(cookies), cookies) }
    var detail by remember { mutableStateOf<UserRepository.UserDetail?>(null) }
    var playlists by remember { mutableStateOf<List<CardItem>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }

    LaunchedEffect(uid) {
        detail = repo.detail(uid)
        playlists = repo.playlists(uid, 30, 0).first
        loading = false
    }

    Column(Modifier.fillMaxSize()) {
        AppTopBar(title = "用户", onBack = onBack)
        if (loading) {
            LoadingBox()
            return@Column
        }
        LazyColumn(contentPadding = PaddingValues(bottom = 24.dp), modifier = Modifier.fillMaxSize()) {
            item {
                Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    AppCover(
                        url = detail?.avatarUrl,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.size(72.dp).clip(CircleShape),
                    )
                    Spacer(Modifier.width(14.dp))
                    Column {
                        Text(
                            detail?.nickname ?: "用户 $uid",
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            "歌单 ${detail?.playlistCount ?: playlists.size} · 粉丝 ${detail?.followeds ?: 0} · 关注 ${detail?.follows ?: 0}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        detail?.signature?.takeIf { it.isNotBlank() }?.let {
                            Text(
                                it,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(top = 4.dp),
                            )
                        }
                    }
                }
                Text(
                    "TA 的歌单",
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.padding(start = 16.dp, top = 8.dp, bottom = 4.dp),
                )
            }
            items(playlists.chunked(2)) { row ->
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                ) {
                    row.forEach { item ->
                        CoverCard(
                            coverUrl = item.picUrl,
                            title = item.name,
                            playCount = item.playCount,
                            showPlayBadge = true,
                            modifier = Modifier.weight(1f),
                            onClick = { onOpenPlaylist(item.id) },
                        )
                    }
                    if (row.size == 1) Box(Modifier.weight(1f))
                }
            }
        }
    }
}
