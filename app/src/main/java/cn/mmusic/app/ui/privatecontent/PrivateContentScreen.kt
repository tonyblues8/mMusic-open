package cn.mmusic.app.ui.privatecontent

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.shape.RoundedCornerShape
import cn.mmusic.app.data.api.CookieStore
import cn.mmusic.app.data.api.NeteaseClient
import cn.mmusic.app.data.api.PrivateContentRepository
import cn.mmusic.app.data.model.PrivateContent
import cn.mmusic.app.data.model.imageSized
import cn.mmusic.app.ui.components.AppCover

/** 独家放送全部列表（R-170）：两列宫格 + 上拉加载更多 + 下拉刷新 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PrivateContentScreen(
    onBack: () -> Unit,
    onOpen: (Long, String, String?) -> Unit,
) {
    val context = LocalContext.current
    val repo = remember { PrivateContentRepository(NeteaseClient(CookieStore(context))) }
    val scope = rememberCoroutineScope()

    val paged = cn.mmusic.app.ui.components.rememberPagedList { offset, limit ->
        repo.list(limit = limit, offset = offset)
    }
    val gridState = rememberLazyGridState()

    LaunchedEffect(Unit) { paged.initialLoad() }

    // 触底自动加载（统一 PagedListState）
    LaunchedEffect(gridState, paged) {
        snapshotFlow { gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1 }
            .collect { last -> paged.maybeLoadMore(last) }
    }

    Column(Modifier.fillMaxSize()) {
        cn.mmusic.app.ui.components.AppTopBar(title = "独家放送", onBack = onBack)
        cn.mmusic.app.ui.components.PagedGridContainer(
            state = paged,
            gridState = gridState,
            columns = 2,
            contentPadding = PaddingValues(12.dp),
            emptyText = "暂无独家放送",
        ) {
            items(paged.items) { item ->
                cn.mmusic.app.ui.components.VideoCard(
                    coverUrl = item.picUrl,
                    title = item.copywriter.ifBlank { item.name },
                    onClick = {
                        cn.mmusic.app.ui.mv.MvSeed.set(
                            paged.items.map { it ->
                                cn.mmusic.app.data.model.MvItem(
                                    id = it.id,
                                    name = it.copywriter.ifBlank { it.name },
                                    cover = it.picUrl,
                                )
                            },
                        )
                        onOpen(item.id, item.name, item.picUrl)
                    },
                )
            }
        }
    }
}

@Composable
fun PrivateContentCard(item: PrivateContent, onClick: () -> Unit) {
    Column(Modifier.clickable(onClick = onClick)) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(10.dp)),
        ) {
            AppCover(
                url = item.picUrl.imageSized(480),
                contentDescription = item.name,
                modifier = Modifier.fillMaxSize(),
            )
            // 播放小图标
            Box(
                Modifier.align(Alignment.BottomEnd).padding(6.dp),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Default.PlayArrow,
                    contentDescription = null,
                    tint = cn.mmusic.app.ui.theme.TextOnDark,
                    modifier = Modifier.padding(2.dp),
                )
            }
        }
        Text(
            text = item.copywriter.ifBlank { item.name },
            style = MaterialTheme.typography.bodySmall,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 6.dp),
        )
    }
}

private const val PAGE = 30
