package cn.mmusic.app.ui.zjia

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.UnfoldLess
import androidx.compose.material3.Icon
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import cn.mmusic.app.data.zjia.ZJiaAlbum
import cn.mmusic.app.data.zjia.ZJiaApi
import cn.mmusic.app.data.zjia.ZJiaTree
import cn.mmusic.app.ui.components.AppTopBar
import cn.mmusic.app.ui.components.EmptyBox
import cn.mmusic.app.ui.components.ErrorBox
import cn.mmusic.app.ui.components.LoadingBox
import cn.mmusic.app.ui.components.RefreshContainer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** Z家目录树：getAllLoaclitem 的扁平 fdir → 0-N 级可折叠树；叶子/列出目录可一键生成播放列表。 */
@Composable
fun ZJiaTreeScreen(
    onBack: () -> Unit,
    onOpenAlbum: (path: String, title: String) -> Unit,
) {
    var albums by remember { mutableStateOf<List<ZJiaAlbum>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var expanded by remember { mutableStateOf(setOf<String>()) }
    var refreshKey by remember { mutableIntStateOf(0) }

    LaunchedEffect(refreshKey) {
        loading = true
        error = null
        try {
            albums = ZJiaApi.tree()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            error = e.message ?: "目录树加载失败"
        } finally {
            loading = false
        }
    }

    val roots = remember(albums) { ZJiaTree.build(albums.map { it.fdir }) }
    val rows = remember(roots, expanded) { ZJiaTree.visibleRows(roots, expanded) }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
            AppTopBar(title = "目录树", onBack = onBack)
            when {
                loading && albums.isEmpty() -> LoadingBox()
                error != null && albums.isEmpty() -> ErrorBox(
                    text = "加载失败：$error",
                    onRetry = { refreshKey++ },
                )
                albums.isEmpty() -> EmptyBox("目录树为空")
                else -> RefreshContainer(
                    isRefreshing = loading,
                    onRefresh = { refreshKey++ },
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                ) {
                    LazyColumn(
                        Modifier.fillMaxSize(),
                        state = listState,
                        contentPadding = PaddingValues(bottom = 80.dp),
                    ) {
                        item {
                            Text(
                                "共 ${albums.size} 个目录",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                            )
                        }
                        items(rows, key = { it.node.path }) { row ->
                            val node = row.node
                            val hasChildren = node.children.isNotEmpty()
                            val toggle = {
                                if (hasChildren) {
                                    expanded = if (node.path in expanded) expanded - node.path else expanded + node.path
                                }
                            }
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .clickable {
                                        if (hasChildren) {
                                            toggle()
                                        } else if (node.listed) {
                                            onOpenAlbum(node.path, node.name)
                                        }
                                    }
                                    .padding(start = (12 + row.depth * 16).dp, end = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    imageVector = when {
                                        hasChildren && node.path in expanded -> Icons.Default.ExpandLess
                                        hasChildren -> Icons.Default.ExpandMore
                                        else -> Icons.Default.KeyboardArrowRight
                                    },
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp),
                                )
                                Text(
                                    node.name,
                                    style = MaterialTheme.typography.bodyMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
                                )
                                if (node.listed) {
                                    IconButton(
                                        onClick = { onOpenAlbum(node.path, node.name) },
                                        modifier = Modifier.size(48.dp),
                                    ) {
                                        Icon(
                                            Icons.Default.PlayArrow,
                                            contentDescription = "播放${node.name}",
                                            tint = MaterialTheme.colorScheme.secondary,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    if (albums.isNotEmpty()) {
        ExtendedFloatingActionButton(
            onClick = {
                expanded = emptySet()
                scope.launch { listState.scrollToItem(0) }
            },
            icon = { Icon(Icons.Default.UnfoldLess, contentDescription = "收起全部目录树") },
            text = { Text("收起全部") },
            modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp),
        )
    }
    }
}
