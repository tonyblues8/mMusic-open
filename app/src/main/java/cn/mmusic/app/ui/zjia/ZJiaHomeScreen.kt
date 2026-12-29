package cn.mmusic.app.ui.zjia

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import cn.mmusic.app.data.resume.ResumeRepository
import cn.mmusic.app.data.zjia.ZJiaAlbum
import cn.mmusic.app.data.zjia.ZJiaApi
import cn.mmusic.app.data.zjia.ZJiaContinue
import cn.mmusic.app.data.zjia.ZJiaDirectorySummary
import cn.mmusic.app.data.zjia.ZJiaHistoryEntry
import cn.mmusic.app.ui.components.AppCover
import cn.mmusic.app.ui.components.PagedGridContainer
import cn.mmusic.app.ui.components.PagedListState
import cn.mmusic.app.ui.components.SectionTitle
import cn.mmusic.app.ui.components.formatPlayerTime

/**
 * Z家首页：9443 getLoaclitem：继续播放 + 单一「全部目录」大图网格。
 * 服务端首页页码从 0 开始（p=0 第一屏，p=1 第二屏）；不猜总页数，按空列表终止。
 */
@Composable
fun ZJiaHomeScreen(
    onOpenAlbum: (path: String, title: String, count: Int) -> Unit,
    onOpenSearch: () -> Unit,
    onOpenTree: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpenFavorites: () -> Unit,
    onContinue: (ZJiaHistoryEntry) -> Unit,
    active: Boolean = true,
) {
    val context = LocalContext.current
    val historyRevision by ResumeRepository.zJiaHistoryRevision.collectAsState()
    var continueEntry by remember {
        mutableStateOf(
            ZJiaContinue.homeContinueEntry(ResumeRepository.zJiaHistory(context)),
        )
    }
    LaunchedEffect(historyRevision) {
        continueEntry = ZJiaContinue.homeContinueEntry(ResumeRepository.zJiaHistory(context))
    }
    var summaries by remember { mutableStateOf<Map<String, ZJiaDirectorySummary>>(emptyMap()) }
    val paged = remember {
        PagedListState<ZJiaAlbum>(pageSize = 50) { offset, limit ->
            val page = ZJiaApi.home(offset / limit)
            page.albums to page.albums.isNotEmpty()
        }
    }
    LaunchedEffect(paged) { paged.initialLoad() }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Row(
            Modifier.fillMaxWidth().padding(start = 18.dp, end = 2.dp, top = 10.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "Z家",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = onOpenHistory, modifier = Modifier.size(48.dp)) {
                Icon(Icons.Default.History, contentDescription = "播放历史")
            }
            IconButton(onClick = onOpenFavorites, modifier = Modifier.size(48.dp)) {
                Icon(Icons.Default.Favorite, contentDescription = "收藏")
            }
            IconButton(onClick = onOpenTree, modifier = Modifier.size(48.dp)) {
                Icon(Icons.Default.FolderOpen, contentDescription = "目录树")
            }
            IconButton(onClick = onOpenSearch, modifier = Modifier.size(48.dp)) {
                Icon(Icons.Default.Search, contentDescription = "搜索")
            }
        }

        Box(Modifier.weight(1f).fillMaxWidth()) {
            PagedGridContainer(
                state = paged,
                columns = 2,
                contentPadding = PaddingValues(bottom = 24.dp),
                emptyText = "暂时没有目录",
            ) {
                continueEntry?.let { entry ->
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        ZJiaContinueCard(entry) { onContinue(entry) }
                    }
                }
                item(span = { GridItemSpan(maxLineSpan) }) {
                    SectionTitle("全部目录")
                }
                itemsIndexed(paged.items, key = { _, it -> it.fdir }) { index, album ->
                    Box(Modifier.padding(horizontal = 16.dp)) {
                        ZJiaAlbumGridCard(
                            album = album,
                            summary = summaries[album.fdir],
                            loadSummary = active,
                            onSummary = { summary ->
                                summaries = summaries + (album.fdir to summary)
                            },
                            order = index + 1,
                        ) {
                            onOpenAlbum(album.path, album.title, album.count)
                        }
                    }
                }
            }
        }
    }
}


/** 首页继续播放卡：最后播放的一条 Z家音频或视频（R-557 / R-638）。 */
@Composable
private fun ZJiaContinueCard(entry: ZJiaHistoryEntry, onClick: () -> Unit) {
    val kindLabel = if (entry.isVideo) "视频" else "音频"
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f))
            .clickable(onClick = onClick)
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AppCover(
            url = entry.coverUrl,
            contentDescription = entry.title,
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(96.dp, 54.dp).clip(RoundedCornerShape(8.dp)),
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                "继续播放 · $kindLabel",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.secondary,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                entry.title.ifBlank { "未命名视频" },
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (entry.durationMs > 0L) {
                LinearProgressIndicator(
                    progress = { (entry.positionMs.toFloat() / entry.durationMs.toFloat()).coerceIn(0f, 1f) },
                    color = MaterialTheme.colorScheme.secondary,
                    trackColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.15f),
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp).height(3.dp),
                )
            }
            Text(
                "${if (entry.isVideo) "上次看到" else "上次听到"} ${formatPlayerTime(entry.positionMs)}" +
                    if (entry.durationMs > 0L) " / ${formatPlayerTime(entry.durationMs)}" else "",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Icon(
            Icons.Default.PlayArrow,
            contentDescription = "继续播放$kindLabel",
            tint = MaterialTheme.colorScheme.secondary,
            modifier = Modifier.padding(start = 8.dp),
        )
    }
}
