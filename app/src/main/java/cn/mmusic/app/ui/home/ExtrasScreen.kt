package cn.mmusic.app.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import cn.mmusic.app.data.api.CookieStore
import cn.mmusic.app.data.api.HomeExtrasRepository
import cn.mmusic.app.data.api.NeteaseClient
import cn.mmusic.app.data.api.ShelfItem
import cn.mmusic.app.ui.components.AppTopBar
import cn.mmusic.app.ui.components.CoverCard
import cn.mmusic.app.ui.components.PagedGridContainer
import cn.mmusic.app.ui.components.PagedListState
import cn.mmusic.app.ui.components.HideOnScrollFilterBar
import cn.mmusic.app.ui.components.rememberFilterBarScrollState
import androidx.compose.ui.input.nestedscroll.nestedScroll

/** 首页扩展栏目全量页：DIFM / 数字专辑 / 视频分类 / 推荐节目，统一 PagedGridContainer。 */
@Composable
fun ExtrasScreen(
    kind: String,
    title: String,
    onBack: () -> Unit,
    onOpenWeb: (String, String) -> Unit,
    onOpenDigitalAlbum: (Long, String) -> Unit = { _, _ -> },
    onOpenVideoGroup: (Long, String) -> Unit = { _, _ -> },
    onPlaySong: (Long, String, String?) -> Unit = { _, _, _ -> },
) {
    val context = LocalContext.current
    val filterBar = rememberFilterBarScrollState()
    val repo = remember { HomeExtrasRepository(NeteaseClient(CookieStore(context))) }
    var area by remember { mutableStateOf("Z_H") }

    val fetch: suspend (Int, Int) -> Pair<List<ShelfItem>, Boolean> = remember(kind, area, repo) {
        { offset, limit ->
            when (kind) {
                "difm" -> if (offset > 0) emptyList<ShelfItem>() to false
                    else repo.difm() to false
                "digital" -> {
                    val l = repo.digitalAlbums(area, limit, offset)
                    l to (l.size >= limit)
                }
                "video" -> if (offset > 0) emptyList<ShelfItem>() to false
                    else repo.videoCategories() to false
                "program" -> {
                    val l = repo.recommendPrograms(limit, offset)
                    l to (l.size >= limit)
                }
                else -> emptyList<ShelfItem>() to false
            }
        }
    }
    val paged = remember(fetch) { PagedListState(30, fetch) }

    LaunchedEffect(kind, area) { paged.initialLoad() }

    fun open(item: ShelfItem) {
        when (kind) {
            "digital" -> onOpenDigitalAlbum(item.id, item.title)
            "video" -> onOpenVideoGroup(item.id, item.title)
            else -> item.songId?.let { onPlaySong(it, item.title, item.cover) }
        }
    }

    Column(Modifier.fillMaxSize()) {
        AppTopBar(title = title, onBack = onBack)
        if (kind == "digital") {
            HideOnScrollFilterBar(filterBar) {
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    listOf("Z_H" to "华语", "E_A" to "欧美", "KR" to "韩国", "JP" to "日本").forEach { (k, v) ->
                        FilterChip(selected = area == k, onClick = { area = k }, label = { Text(v) })
                    }
                }
            }
        }
        PagedGridContainer(
            state = paged,
            columns = 3,
            modifier = Modifier.nestedScroll(filterBar.nestedScrollConnection),
            resetKey = kind to area,
            contentPadding = PaddingValues(16.dp),
            emptyText = "暂无内容",
        ) {
            items(paged.items) { item ->
                if (!item.cover.isNullOrBlank()) {
                    CoverCard(
                        coverUrl = item.cover,
                        title = item.title,
                        subtitle = item.subtitle.ifBlank { null },
                        modifier = Modifier.fillMaxWidth(),
                        onClick = { open(item) },
                    )
                } else {
                    TextTile(item, Modifier.fillMaxWidth()) { open(item) }
                }
            }
        }
    }
}

@Composable
private fun TextTile(item: ShelfItem, modifier: Modifier, onClick: () -> Unit) {
    Box(
        modifier.height(120.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(MaterialTheme.colorScheme.onBackground.copy(alpha = 0.08f))
            .clickable(onClick = onClick)
            .padding(10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            item.title,
            style = MaterialTheme.typography.bodySmall,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
    }
}
