package cn.mmusic.app.ui.genre

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import cn.mmusic.app.ui.components.RefreshContainer
import androidx.compose.runtime.Composable
import cn.mmusic.app.ui.components.LoadingBox
import cn.mmusic.app.ui.components.AppTopBar
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import kotlinx.coroutines.launch
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import cn.mmusic.app.data.api.CookieStore
import cn.mmusic.app.data.api.NeteaseClient
import cn.mmusic.app.data.api.ToplistRepository
import cn.mmusic.app.data.model.CardItem
import cn.mmusic.app.ui.components.CoverCard

@Composable
fun ToplistScreen(
    onBack: () -> Unit,
    onOpenPlaylist: (Long) -> Unit,
    onOpenMvToplist: () -> Unit = {},
    onOpenArtistToplist: () -> Unit = {},
) {
    val context = LocalContext.current
    val repo = remember { ToplistRepository(NeteaseClient(CookieStore(context))) }
    var refreshing by remember { mutableStateOf(false) }
    var items by remember { mutableStateOf<List<CardItem>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    val scope = rememberCoroutineScope()

    suspend fun load() {
        items = runCatching { repo.toplist() }.getOrNull() ?: items
    }

    LaunchedEffect(Unit) {
        load()
        loading = false
    }

    Column(Modifier.fillMaxSize()) {
        AppTopBar(title = "排行榜", onBack = onBack)
        if (loading) {
            LoadingBox()
            return
        }
        RefreshContainer(
            isRefreshing = refreshing,
            onRefresh = { scope.launch { refreshing = true; load(); refreshing = false } },
            modifier = Modifier.fillMaxSize(),
        ) {
        LazyColumn(contentPadding = PaddingValues(16.dp), modifier = Modifier.fillMaxSize()) {
            item {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.padding(bottom = 16.dp),
                ) {
                    SpecialRankCard("MV 排行", "按地区看热门 MV", Modifier.weight(1f), onOpenMvToplist)
                    SpecialRankCard("歌手榜", "华语/欧美/韩国/日本", Modifier.weight(1f), onOpenArtistToplist)
                }
            }
            items(items.chunked(2)) { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(bottom = 16.dp)) {
                    row.forEach { item ->
                        CoverCard(
                            coverUrl = item.picUrl,
                            title = item.name,
                            subtitle = item.copywriter,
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
}

@Composable
private fun SpecialRankCard(title: String, subtitle: String, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
            .clickable(onClick = onClick)
            .padding(16.dp),
    ) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        Text(
            subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
