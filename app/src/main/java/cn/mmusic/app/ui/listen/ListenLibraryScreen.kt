package cn.mmusic.app.ui.listen

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import cn.mmusic.app.data.model.isXimalaya
import cn.mmusic.app.data.ximalaya.listen.ListenApi
import cn.mmusic.app.data.ximalaya.listen.ListenFavoritesStore
import cn.mmusic.app.data.ximalaya.listen.ListenHistoryStore
import cn.mmusic.app.player.Playback
import cn.mmusic.app.ui.components.AppTopBar
import cn.mmusic.app.ui.components.formatPlayerTime
import cn.mmusic.app.ui.components.EmptyBox
import cn.mmusic.app.ui.components.SongRow
import cn.mmusic.app.ui.theme.posterColumns
import kotlinx.coroutines.launch
import cn.mmusic.app.ui.components.HideOnScrollFilterBar
import cn.mmusic.app.ui.components.rememberFilterBarScrollState
import androidx.compose.ui.input.nestedscroll.nestedScroll

/**
 * 我的听书（R-464）：本地收藏的专辑 + 最近收听的章节（点击续播）。
 * 与「我的」里的网易喜欢/最近播放分开，避免数字 id/数据源混用。
 */
@Composable
fun ListenLibraryScreen(
    onBack: () -> Unit,
    onOpenAlbum: (Long) -> Unit,
    onOpenPlayer: () -> Unit,
) {
    val api = remember { ListenApi() }
    val context = LocalContext.current
    val filterBar = rememberFilterBarScrollState()
    val scope = rememberCoroutineScope()
    val activities by ListenFavoritesStore.albums.collectAsState()
    val history by ListenHistoryStore.entries.collectAsState()
    val player by Playback.state.collectAsState()
    var tab by remember { mutableIntStateOf(0) }

    LaunchedEffect(Unit) {
        ListenFavoritesStore.init(context)
        ListenHistoryStore.init(context)
    }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        AppTopBar(title = "我的听书", onBack = onBack)
        HideOnScrollFilterBar(filterBar) {
            TabRow(selectedTabIndex = tab, containerColor = MaterialTheme.colorScheme.background) {
                Tab(
                    selected = tab == 0,
                    onClick = { tab = 0 },
                    text = { Text("收藏 ${activities.size}") },
                )
                Tab(
                    selected = tab == 1,
                    onClick = { tab = 1 },
                    text = { Text("历史 ${history.size}") },
                )
            }
        }
        if (tab == 0) {
            if (activities.isEmpty()) {
                EmptyBox("还没有收藏的专辑", Modifier.weight(1f))
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(posterColumns()),
                    contentPadding = PaddingValues(12.dp, 10.dp, 12.dp, 24.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    modifier = Modifier.weight(1f).nestedScroll(filterBar.nestedScrollConnection),
                ) {
                    items(activities, key = { it.id }) { album ->
                        ListenAlbumCard(album = album, onClick = { onOpenAlbum(album.id) })
                    }
                }
            }
        } else {
            if (history.isEmpty()) {
                EmptyBox("还没有收听记录", Modifier.weight(1f))
            } else {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                    horizontalArrangement = Arrangement.End,
                ) {
                    TextButton(onClick = { ListenHistoryStore.clear(context) }) {
                        Text("清空历史")
                    }
                }
                LazyColumn(Modifier.weight(1f).nestedScroll(filterBar.nestedScrollConnection)) {
                    itemsIndexed(history, key = { _, item -> item.trackId }) { index, entry ->
                        val current = player.track
                        val isCurrent = current?.isXimalaya == true && current.id == entry.trackId
                        SongRow(
                            index = index,
                            title = entry.title,
                            subtitle = listOf(
                                if (entry.positionMs > 0 || entry.durationMs > 0) {
                                    "${formatPlayerTime(entry.positionMs)} / ${formatPlayerTime(entry.durationMs)}"
                                } else "",
                                entry.albumTitle,
                            ).filter { it.isNotBlank() }.joinToString(" · "),
                            coverUrl = entry.cover.ifBlank { null },
                            duration = formatPlayerTime(entry.durationMs),
                            isCurrent = isCurrent,
                            onClick = {
                                scope.launch {
                                    val ok = try {
                                        startListenHistory(api, entry)
                                    } catch (e: Exception) {
                                        false
                                    }
                                    if (ok) {
                                        onOpenPlayer()
                                    } else {
                                        android.widget.Toast.makeText(
                                            context,
                                            "这个章节暂时无法继续，请到专辑重选",
                                            android.widget.Toast.LENGTH_SHORT,
                                        ).show()
                                        onOpenAlbum(entry.albumId)
                                    }
                                }
                            },
                        )
                    }
                }
            }
        }
    }
}
