package cn.mmusic.app.ui.podcast

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import cn.mmusic.app.data.api.CookieStore
import cn.mmusic.app.data.api.NeteaseClient
import cn.mmusic.app.data.api.ProgramItem
import cn.mmusic.app.data.api.ProgramRepository
import cn.mmusic.app.data.model.imageSized
import cn.mmusic.app.data.model.withCover
import cn.mmusic.app.player.Playback
import cn.mmusic.app.ui.components.AppCover
import cn.mmusic.app.ui.components.AppTopBar
import cn.mmusic.app.ui.components.PagedListContainer
import cn.mmusic.app.ui.components.PagedListState

/** 播客：推荐节目列表，点开播该节目的歌曲。分页/刷新统一走 PagedListContainer。 */
@Composable
fun PodcastScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val repo = remember { ProgramRepository(NeteaseClient(CookieStore(context))) }
    val listState = rememberLazyListState()
    val fetch: suspend (Int, Int) -> Pair<List<ProgramItem>, Boolean> = remember(repo) {
        { offset, limit ->
            val page = repo.recommend(limit, offset)
            page to (page.size >= limit)
        }
    }
    val paged = remember(fetch) { PagedListState(20, fetch) }

    LaunchedEffect(Unit) { paged.initialLoad() }

    Column(Modifier.fillMaxSize()) {
        AppTopBar(title = "播客", onBack = onBack)
        PagedListContainer(
            state = paged,
            listState = listState,
            contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 24.dp),
            emptyText = "暂无节目",
        ) {
            item {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "共 ${paged.items.size} 个节目",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    Button(
                        onClick = {
                            val tracks = paged.items.mapNotNull {
                                it.mainSong?.withCover(it.coverUrl)
                            }
                            if (tracks.isNotEmpty()) Playback.playQueue(tracks, 0, explicitContinuous = true)
                        },
                        shape = RoundedCornerShape(20.dp),
                    ) { Text("播放全部") }
                }
            }
            items(paged.items) { program ->
                Row(
                    Modifier.fillMaxWidth()
                        .clickable {
                            program.mainSong?.withCover(program.coverUrl)?.let {
                                Playback.playQueue(listOf(it), 0)
                            }
                        }
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    AppCover(
                        url = program.coverUrl?.imageSized(160),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.size(64.dp).clip(RoundedCornerShape(8.dp)),
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(program.name, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
                        Text(
                            program.dj?.nickname ?: "",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}
