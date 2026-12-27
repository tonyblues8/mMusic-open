package cn.mmusic.app.ui.home

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import cn.mmusic.app.data.api.CookieStore
import cn.mmusic.app.data.api.HomeExtrasRepository
import cn.mmusic.app.data.api.NeteaseClient
import cn.mmusic.app.data.api.ShelfItem
import cn.mmusic.app.data.api.VideoItem
import cn.mmusic.app.ui.components.AppCover
import cn.mmusic.app.ui.components.AppTopBar

/** 某个视频分类下的视频列表（/video/group），统一 PagedGridContainer。 */
@Composable
fun VideoGroupScreen(
    groupId: Long,
    title: String,
    onBack: () -> Unit,
    onOpenVideoQueue: (List<cn.mmusic.app.data.model.MvItem>, Int) -> Unit,
) {
    val context = LocalContext.current
    val repo = remember {
        HomeExtrasRepository(NeteaseClient(CookieStore(context)), cacheDir = context.cacheDir)
    }
    var selectedId by remember { mutableLongStateOf(groupId) }
    var selectedTitle by remember { mutableStateOf(title) }
    var categories by remember { mutableStateOf<List<ShelfItem>>(emptyList()) }

    LaunchedEffect(Unit) {
        val list = repo.videoCategories()
        categories = if (list.any { it.id == groupId }) list
        else list + ShelfItem(groupId, title)
    }

    // categories 只用来算兜底窗口序号：不能进 remember 的 key，否则分类列表加载完会重建 fetch/paged
    // 触发第二次 initialLoad，首屏白白多等一轮（实测多 2s，见 HANDOFF 0.9.161）
    val latestCategories by androidx.compose.runtime.rememberUpdatedState(categories)
    val latestTitle by androidx.compose.runtime.rememberUpdatedState(selectedTitle)
    val fetch: suspend (Int, Int) -> Pair<List<VideoItem>, Boolean> = remember(selectedId, repo) {
        {
            offset, _ -> repo.videoGroup(
                id = selectedId,
                offset = offset,
                keyword = latestTitle,
                fallbackIndex = latestCategories.indexOfFirst { it.id == selectedId }.coerceAtLeast(0),
            )
        }
    }
    val paged = remember(fetch) { cn.mmusic.app.ui.components.PagedListState(20, fetch) }

    // categories 变化会重建 fetch/paged；必须跟着 paged 重新首载，否则首次进入一直转圈
    LaunchedEffect(selectedId, paged) { paged.initialLoad() }

    Column(Modifier.fillMaxSize()) {
        AppTopBar(title = selectedTitle, onBack = onBack)
        if (categories.isNotEmpty()) {
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp),
            ) {
                categories.forEach { cat ->
                    val selected = cat.id == selectedId
                    TextButton(
                        onClick = {
                            if (!selected) {
                                selectedId = cat.id
                                selectedTitle = cat.title
                            }
                        },
                    ) {
                        Text(
                            cat.title,
                            style = MaterialTheme.typography.labelMedium,
                            color = if (selected) MaterialTheme.colorScheme.onBackground
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                            fontWeight = if (selected) androidx.compose.ui.text.font.FontWeight.SemiBold
                            else androidx.compose.ui.text.font.FontWeight.Normal,
                        )
                    }
                }
            }
        }
        cn.mmusic.app.ui.components.PagedGridContainer(
            state = paged,
            columns = 2,
            resetKey = selectedId,
            contentPadding = PaddingValues(16.dp),
            emptyText = "暂无视频",
            onRefreshExtra = { repo.clearVideoGroupCache(selectedId) },
        ) {
            items(paged.items) { v ->
                Column(
                    Modifier.fillMaxWidth().clickable {
                        val idx = paged.items.indexOf(v).coerceAtLeast(0)
                        val all = paged.items.map {
                            cn.mmusic.app.data.model.MvItem(
                                id = 0, name = it.title, cover = it.cover,
                                artistName = it.creator, playCount = it.playCount,
                                vid = it.vid, isVideo = true,
                            )
                        }
                        onOpenVideoQueue(all, idx)
                    },
                ) {
                    AppCover(
                        url = v.cover,
                        contentDescription = v.title,
                        modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(8.dp)),
                    )
                    Text(
                        v.title,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                    v.creator?.takeIf { it.isNotBlank() }?.let {
                        Text(
                            it,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}
