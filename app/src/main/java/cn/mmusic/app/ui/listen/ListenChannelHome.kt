package cn.mmusic.app.ui.listen

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import cn.mmusic.app.data.ximalaya.listen.ListenApi
import cn.mmusic.app.data.ximalaya.listen.ListenChannel
import cn.mmusic.app.data.ximalaya.listen.ListenChannelGroup
import cn.mmusic.app.ui.components.EmptyBox
import cn.mmusic.app.ui.components.ErrorBox
import cn.mmusic.app.ui.components.LoadingBox
import cn.mmusic.app.ui.theme.posterColumns
import kotlinx.coroutines.CancellationException
import cn.mmusic.app.ui.components.HideOnScrollFilterBar
import cn.mmusic.app.ui.components.rememberFilterBarScrollState
import androidx.compose.ui.input.nestedscroll.nestedScroll

/**
 * 频道数据（旧 JS getChannel/getListCBofangren 的对应）：
 * 一级 group/all → 二级 group/channels?groupId= → 子频道卡；点频道再进 channel/albums。
 * 全部原生直连 Ximalaya，不经过旧 PHP。
 */
@Composable
fun ListenChannelHome(
    api: ListenApi,
    onOpenChannel: (ListenChannel) -> Unit,
    modifier: Modifier = Modifier,
) {
    var groups by remember { mutableStateOf<List<ListenChannelGroup>>(emptyList()) }
    var groupsLoading by remember { mutableStateOf(true) }
    var groupsError by remember { mutableStateOf<String?>(null) }
    var selectedGroupIndex by remember { mutableIntStateOf(0) }
    var groupsReloadKey by remember { mutableIntStateOf(0) }

    var channels by remember { mutableStateOf<List<ListenChannel>>(emptyList()) }
    var channelsLoading by remember { mutableStateOf(false) }
    var channelsError by remember { mutableStateOf<String?>(null) }
    var channelsReloadKey by remember { mutableIntStateOf(0) }
    val filterBar = rememberFilterBarScrollState()

    LaunchedEffect(groupsReloadKey) {
        groupsLoading = true
        groupsError = null
        try {
            val list = api.channelGroups()
            groups = list
            if (selectedGroupIndex !in list.indices) selectedGroupIndex = 0
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            groups = emptyList()
            groupsError = e.message ?: "加载失败"
        }
        groupsLoading = false
    }

    val group = groups.getOrNull(selectedGroupIndex.coerceIn(0, groups.lastIndex.coerceAtLeast(0)))

    LaunchedEffect(group?.id, channelsReloadKey) {
        val current = group
        if (current == null) {
            channels = emptyList()
            channelsError = null
            channelsLoading = false
            return@LaunchedEffect
        }
        channelsLoading = true
        channelsError = null
        channels = emptyList()
        try {
            channels = api.groupChannels(current.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            channels = emptyList()
            channelsError = e.message ?: "加载失败"
        }
        channelsLoading = false
    }

    Column(modifier.fillMaxSize()) {
        when {
            groupsLoading -> LoadingBox(Modifier.weight(1f))
            groupsError != null -> ErrorBox(
                text = "频道组加载失败：$groupsError",
                modifier = Modifier.weight(1f),
                onRetry = { groupsReloadKey++ },
            )
            groups.isEmpty() -> EmptyBox("暂无频道", Modifier.weight(1f))
            else -> {
                HideOnScrollFilterBar(filterBar) {
                    LazyRow(
                        modifier = Modifier.fillMaxWidth(),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        itemsIndexed(groups, key = { _, item -> item.id }) { index, item ->
                            FilterChip(
                                selected = selectedGroupIndex == index,
                                onClick = {
                                    if (selectedGroupIndex != index) {
                                        selectedGroupIndex = index
                                        channels = emptyList()
                                        channelsError = null
                                        channelsLoading = true
                                    }
                                },
                                label = { Text(item.name, style = MaterialTheme.typography.labelMedium) },
                            )
                        }
                    }
                }
                if (group != null) {
                    when {
                        channelsLoading -> LoadingBox(Modifier.weight(1f))
                        channelsError != null -> ErrorBox(
                            text = "频道加载失败：$channelsError",
                            modifier = Modifier.weight(1f),
                            onRetry = { channelsReloadKey++ },
                        )
                        channels.isEmpty() -> EmptyBox("这个频道组暂无频道", Modifier.weight(1f))
                        else -> Box(Modifier.weight(1f)) {
                            LazyVerticalGrid(
                                columns = GridCells.Fixed(posterColumns()),
                                contentPadding = PaddingValues(12.dp, 6.dp, 12.dp, 24.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalArrangement = Arrangement.spacedBy(14.dp),
                                modifier = Modifier.fillMaxSize().nestedScroll(filterBar.nestedScrollConnection),
                            ) {
                                items(channels, key = { it.id }) { channel ->
                                    ListenChannelCard(
                                        channel = channel,
                                        onClick = { onOpenChannel(channel) },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
