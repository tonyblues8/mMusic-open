package cn.mmusic.app.ui.listen

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import cn.mmusic.app.data.ximalaya.listen.ListenApi
import cn.mmusic.app.data.ximalaya.listen.ListenRankAlbums
import cn.mmusic.app.data.ximalaya.listen.ListenRankTabGroup
import cn.mmusic.app.data.ximalaya.listen.XimalayaSignCache
import cn.mmusic.app.ui.components.AppTopBar
import cn.mmusic.app.ui.components.EmptyBox
import cn.mmusic.app.ui.components.ErrorBox
import cn.mmusic.app.ui.components.LoadingBox
import cn.mmusic.app.ui.theme.posterColumns
import kotlinx.coroutines.CancellationException
import cn.mmusic.app.ui.components.HideOnScrollFilterBar
import cn.mmusic.app.ui.components.rememberFilterBarScrollState
import androidx.compose.ui.input.nestedscroll.nestedScroll

@Composable
fun ListenRankScreen(
    onBack: () -> Unit,
    onOpenAlbum: (Long) -> Unit,
) {
    val api = remember { ListenApi() }
    val filterBar = rememberFilterBarScrollState()
    var groups by remember { mutableStateOf<List<ListenRankTabGroup>>(emptyList()) }
    var groupsLoading by remember { mutableStateOf(true) }
    var groupsError by remember { mutableStateOf<String?>(null) }
    var selectedGroupIndex by remember { mutableIntStateOf(0) }
    var selectedItemIndex by remember { mutableIntStateOf(0) }
    var groupsReloadKey by remember { mutableIntStateOf(0) }
    var albums by remember { mutableStateOf<ListenRankAlbums?>(null) }
    var albumsLoading by remember { mutableStateOf(false) }
    var albumsError by remember { mutableStateOf<String?>(null) }
    var albumsReloadKey by remember { mutableIntStateOf(0) }
    var sign by remember { mutableStateOf(XimalayaSignCache.get()) }
    var signError by remember { mutableStateOf<String?>(null) }
    var signReloadKey by remember { mutableIntStateOf(0) }
    var signRefreshes by remember { mutableIntStateOf(0) }

    LaunchedEffect(groupsReloadKey) {
        groupsLoading = true
        groupsError = null
        try {
            val list = api.rankTabs(forceRefresh = groupsReloadKey > 0)
            groups = list
            if (selectedGroupIndex !in list.indices) selectedGroupIndex = 0
            val itemCount = list.getOrNull(selectedGroupIndex)?.items?.size ?: 0
            if (selectedItemIndex !in 0 until itemCount) selectedItemIndex = 0
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            groups = emptyList()
            groupsError = e.message ?: "加载失败"
        }
        groupsLoading = false
    }

    val group = groups.getOrNull(selectedGroupIndex.coerceIn(0, groups.lastIndex.coerceAtLeast(0)))
    val item = group?.items?.getOrNull(selectedItemIndex.coerceIn(0, (group?.items?.lastIndex ?: 0).coerceAtLeast(0)))

    LaunchedEffect(group?.id) {
        if (group != null && selectedItemIndex !in group.items.indices) selectedItemIndex = 0
    }

    LaunchedEffect(item?.rankingId, sign, albumsReloadKey) {
        val currentItem = item
        val currentSign = sign
        if (currentItem == null || currentSign == null) {
            albums = null
            albumsLoading = false
            albumsError = null
            return@LaunchedEffect
        }
        albumsLoading = true
        albumsError = null
        try {
            albums = api.rankAlbums(currentItem.rankingId, currentSign)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            albums = null
            albumsError = e.message ?: "加载失败"
            val message = (e.message ?: "").lowercase()
            if ((message.contains("params") || message.contains("sign")) && signRefreshes < 2) {
                XimalayaSignCache.invalidate()
                sign = null
                signError = null
                signRefreshes++
                signReloadKey++
            }
        }
        albumsLoading = false
    }

    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Column(Modifier.fillMaxSize()) {
            AppTopBar(title = "排行榜", onBack = onBack)
            when {
                groupsLoading -> LoadingBox(Modifier.weight(1f))
                groupsError != null -> ErrorBox(
                    text = "榜单菜单加载失败：$groupsError",
                    modifier = Modifier.weight(1f),
                    onRetry = { groupsReloadKey++ },
                )
                groups.isEmpty() -> EmptyBox("暂无榜单", Modifier.weight(1f))
                group != null -> {
                    HideOnScrollFilterBar(filterBar) {
                        Column(Modifier.fillMaxWidth()) {
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                itemsIndexed(groups, key = { _, g -> g.id }) { index, g ->
                                    FilterChip(
                                        selected = selectedGroupIndex == index,
                                        onClick = {
                                            if (selectedGroupIndex != index) {
                                                selectedGroupIndex = index
                                                selectedItemIndex = 0
                                                albums = null
                                                albumsError = null
                                                albumsLoading = true
                                            }
                                        },
                                        label = { Text(g.name, style = MaterialTheme.typography.labelMedium) },
                                    )
                                }
                            }
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 2.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                itemsIndexed(group.items, key = { _, it -> it.rankingId }) { index, it ->
                                    FilterChip(
                                        selected = selectedItemIndex == index,
                                        onClick = {
                                            if (selectedItemIndex != index) {
                                                selectedItemIndex = index
                                                albums = null
                                                albumsError = null
                                                albumsLoading = true
                                            }
                                        },
                                        label = { Text(it.name, style = MaterialTheme.typography.labelMedium) },
                                    )
                                }
                            }
                        }
                    }
                    if (item != null) {
                        val current = albums
                        val title = current?.title?.takeIf { it.isNotBlank() } ?: item.name
                        Text(
                            "${group.name} · $title",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.fillMaxWidth().padding(start = 16.dp, top = 6.dp),
                        )
                        if (!current?.subtitle.isNullOrBlank()) {
                            Text(
                                current.subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.fillMaxWidth().padding(start = 16.dp, top = 2.dp, bottom = 6.dp),
                            )
                        }
                        when {
                            signError != null -> ErrorBox(
                                text = "排行榜签名生成失败：$signError",
                                modifier = Modifier.weight(1f),
                                onRetry = {
                                    signError = null
                                    signRefreshes = 0
                                    signReloadKey++
                                },
                            )
                            sign == null -> LoadingBox(Modifier.weight(1f))
                            albumsLoading -> LoadingBox(Modifier.weight(1f))
                            albumsError != null -> ErrorBox(
                                text = "榜单加载失败：$albumsError",
                                modifier = Modifier.weight(1f),
                                onRetry = {
                                    XimalayaSignCache.invalidate()
                                    sign = null
                                    signError = null
                                    signRefreshes = 0
                                    signReloadKey++
                                    albumsReloadKey++
                                },
                            )
                            current == null -> LoadingBox(Modifier.weight(1f))
                            current.albums.isEmpty() -> EmptyBox("这个榜单暂无数据", Modifier.weight(1f))
                            else -> Box(Modifier.weight(1f)) {
                                LazyVerticalGrid(
                                    columns = GridCells.Fixed(posterColumns()),
                                    contentPadding = PaddingValues(12.dp, 4.dp, 12.dp, 24.dp),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(14.dp),
                                    modifier = Modifier.fillMaxSize().nestedScroll(filterBar.nestedScrollConnection),
                                ) {
                                    items(current.albums.uniqueAlbums(), key = { it.id }) { album ->
                                        ListenAlbumCard(album = album, onClick = { onOpenAlbum(album.id) })
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        if (sign == null && signError == null) {
            key(signReloadKey) {
                XimalayaSignWebView(
                    onSign = { value ->
                        XimalayaSignCache.put(value)
                        sign = value
                        signError = null
                        signRefreshes = 0
                    },
                    onError = { message -> signError = message },
                    modifier = Modifier.size(1.dp).align(Alignment.BottomEnd),
                )
            }
        }
    }
}
