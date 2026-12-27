package cn.mmusic.app.ui.radio

import cn.mmusic.app.ui.components.RefreshContainer

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.CheckBoxOutlineBlank
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import cn.mmusic.app.ui.components.AppCover
import cn.mmusic.app.ui.components.AppTopBar
import cn.mmusic.app.ui.components.LoadingBox
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import cn.mmusic.app.data.Settings
import cn.mmusic.app.data.api.CookieStore
import cn.mmusic.app.data.api.DjDetail
import cn.mmusic.app.data.api.DjProgramItem
import cn.mmusic.app.data.api.NeteaseClient
import cn.mmusic.app.data.api.RadioRepository
import cn.mmusic.app.data.model.AlbumRef
import cn.mmusic.app.data.model.CommentItem
import cn.mmusic.app.data.model.CommentResponse
import cn.mmusic.app.data.model.Track
import cn.mmusic.app.data.model.isNetease
import cn.mmusic.app.player.Downloads
import cn.mmusic.app.player.Playback
import cn.mmusic.app.ui.components.SongRow
import coil.compose.AsyncImage
import kotlinx.coroutines.launch

/**
 * 电台详情（R-145/R-148/R-149）：
 * 单集 / 评论 / 推荐 三个 tab；单集支持排序切换、多选（下一首播放、下载、全选）。
 * 播放统一按整张节目表入队，所以能自动连播；节目封面统一用电台封面兜底，播放页才有旋转唱片。
 */
@Composable
fun RadioDetailScreen(rid: Long, onBack: () -> Unit, onOpenSubscribers: (Long) -> Unit) {
    val context = LocalContext.current
    val repo = remember { RadioRepository(NeteaseClient(CookieStore(context))) }
    val scope = rememberCoroutineScope()
    var detail by remember { mutableStateOf<DjDetail?>(null) }
    // 节目表分页统一走 PagedListState（R-176）
    var subscribed by remember { mutableStateOf(false) }
    var subscribeBusy by remember { mutableStateOf(false) }
    var subCount by remember { mutableStateOf(0L) }
    var tab by remember { mutableIntStateOf(0) }
    var asc by remember { mutableStateOf(false) }
    // R-215：asc 只在调用时读取，不能作为 remember key —— 否则切换排序会重建 PagedListState，
    // 而点击回调里的 loadPrograms 仍指向旧 state，新 state 永远空着（列表全消失）。
    val programsFetch: suspend (Int, Int) -> Pair<List<DjProgramItem>, Boolean> = remember(rid) {
        { offset, limit -> repo.programs(rid, limit, offset, asc) }
    }
    val pagedPrograms = remember(programsFetch) {
        cn.mmusic.app.ui.components.PagedListState(30, programsFetch)
    }
    var selecting by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf<Set<Long>>(emptySet()) }
    var comments by remember { mutableStateOf<CommentResponse?>(null) }
    var recos by remember { mutableStateOf<List<DjProgramItem>>(emptyList()) }

    val playbackState by Playback.state.collectAsState()
    val currentSongId = playbackState.track?.takeIf { it.isNetease }?.id

    fun withCover(song: Track?): Track? = song?.let { s ->
        // 节目自带的封面常常是 http://p3.music.126.net/...，统一升成 https 再交给 Coil，
        // 避免明文图片被拦截后播放页只剩占位图（R-149）
        // 优先用电台自己的封面（详情页已验证可加载），节目自带封面作为兜底
        val cover = (detail?.picUrl?.takeIf { it.isNotBlank() } ?: s.al?.picUrl?.takeIf { it.isNotBlank() })
            ?.replace("http://", "https://")
        s.copy(al = (s.al ?: AlbumRef()).copy(picUrl = cover))
    }

    fun songs(): List<Track> = pagedPrograms.items.mapNotNull { withCover(it.mainSong) }

    // 列表续播（R-185）
    val resumeKey = cn.mmusic.app.data.PlaylistResume.keyRadio(rid)
    fun resumeStartIndex(): Int {
        if (!cn.mmusic.app.data.config.AppConfig.defaults.continuousPlayback) return 0
        val e = cn.mmusic.app.data.resume.ResumeRepository.music(resumeKey) ?: return 0
        val list = songs()
        val idx = list.indexOfFirst { it.id == e.trackId }
        return if (idx >= 0) idx else e.index.coerceIn(0, (list.size - 1).coerceAtLeast(0))
    }

    fun playFrom(index: Int) {
        val list = songs()
        if (list.isEmpty()) return
        Playback.playQueue(list, index.coerceIn(0, list.lastIndex), resumeKey = resumeKey, explicitContinuous = true)
        val t = list.getOrNull(index.coerceIn(0, list.lastIndex)) ?: return
        cn.mmusic.app.data.resume.ResumeRepository.saveMusic(resumeKey, t.id, index.coerceIn(0, list.lastIndex), 0L)
    }

    suspend fun loadPrograms(reset: Boolean) {
        if (reset) pagedPrograms.initialLoad() else pagedPrograms.loadMore()
    }

    LaunchedEffect(rid) {
        detail = repo.detail(rid)
        subCount = detail?.subCount ?: 0L
        // 订阅状态按「我的订阅」列表判定，避免详情接口不返回 subscribed 时永远显示「订阅」
        subscribed = runCatching {
            repo.subList(limit = 100, offset = 0).any { it.id == rid }
        }.getOrDefault(false)
        loadPrograms(reset = true)
    }

    LaunchedEffect(tab) {
        if (tab == 2 && recos.isEmpty()) recos = repo.recommendPrograms(20)
    }

    // 评论 tab 用最新一集（列表第一条）的 program id
    LaunchedEffect(pagedPrograms.items.firstOrNull()?.id) {
        pagedPrograms.items.firstOrNull()?.let { first ->
            comments = repo.programComments(first.id, 20, 0)
        }
    }

    Column(Modifier.fillMaxSize()) {
        AppTopBar(title = detail?.name ?: "电台", onBack = onBack) {
            Box(Modifier.weight(1f))
            if (tab == 0) {
                TextButton(onClick = {
                    asc = !asc
                    scope.launch { loadPrograms(reset = true) }
                }) {
                    Text(if (asc) "时间 ↑" else "时间 ↓", style = MaterialTheme.typography.labelMedium)
                }
                IconButton(onClick = {
                    selecting = !selecting
                    selected = emptySet()
                }) {
                    Icon(
                        if (selecting) Icons.Filled.Check else Icons.Outlined.CheckBoxOutlineBlank,
                        contentDescription = "多选",
                    )
                }
            }
        }
        if (detail == null) {
            LoadingBox()
            return
        }
        val listState = androidx.compose.foundation.lazy.rememberLazyListState()
        // 上拉自动加载更多：滚到倒数第 3 条就拉下一页
        cn.mmusic.app.ui.components.PagedLoadMoreEffect(
            listState = listState,
            enabled = tab == 0 && !selecting,
            hasMore = pagedPrograms.hasMore,
            loadingMore = pagedPrograms.loadingMore,
        ) { scope.launch { loadPrograms(reset = false) } }
        RefreshContainer(
            isRefreshing = pagedPrograms.refreshing,
            onRefresh = {
                scope.launch {
                    detail = repo.detail(rid)
                    subCount = detail?.subCount ?: 0L
                    pagedPrograms.refresh()
                }
            },
            modifier = Modifier.weight(1f).fillMaxWidth(),
        ) {
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(bottom = if (selecting) 12.dp else 24.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            item {
                cn.mmusic.app.ui.components.DetailHeader(
                    coverUrl = detail?.picUrl,
                    title = detail?.name ?: "电台",
                    subtitle = null,
                    meta = "${detail?.programCount ?: 0} 个节目 · $subCount 订阅",
                    primaryText = "播放全部",
                    onPrimary = { playFrom(resumeStartIndex()) },
                    extraContent = {
                        Box(
                            Modifier
                                .clip(RoundedCornerShape(16.dp))
                                .background(MaterialTheme.colorScheme.onBackground.copy(alpha = 0.12f))
                                .clickable {
                                    if (!subscribeBusy) {
                                        if (!cn.mmusic.app.data.api.CookieStore(context).isLoggedIn) {
                                            android.widget.Toast.makeText(
                                                context,
                                                "请先登录后再订阅电台",
                                                android.widget.Toast.LENGTH_SHORT,
                                            ).show()
                                        } else {
                                            subscribeBusy = true
                                            val target = !subscribed
                                            scope.launch {
                                                val ok = repo.setSubscribed(rid, target)
                                                subscribeBusy = false
                                                if (ok) {
                                                    subscribed = target
                                                    subCount = (subCount + if (target) 1 else -1).coerceAtLeast(0)
                                                    android.widget.Toast.makeText(
                                                        context,
                                                        if (target) "已订阅电台" else "已取消订阅",
                                                        android.widget.Toast.LENGTH_SHORT,
                                                    ).show()
                                                } else {
                                                    android.widget.Toast.makeText(
                                                        context,
                                                        "订阅失败：可能网络异常，请稍后重试",
                                                        android.widget.Toast.LENGTH_SHORT,
                                                    ).show()
                                                }
                                            }
                                        }
                                    }
                                }
                                .padding(horizontal = 12.dp, vertical = 5.dp),
                        ) {
                            Text(
                                when {
                                    subscribeBusy -> "处理中…"
                                    subscribed -> "已订阅"
                                    else -> "订阅"
                                },
                                style = MaterialTheme.typography.labelMedium,
                                color = cn.mmusic.app.ui.theme.TextOnDark,
                            )
                        }
                    },
                )
            }
            detail?.desc?.takeIf { it.isNotBlank() }?.let { desc ->
                item {
                    Text(
                        desc,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 4,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                    )
                }
            }
            item {
                TabRow(selectedTabIndex = tab) {
                    listOf("单集", "评论", "推荐").forEachIndexed { index, title ->
                        Tab(selected = tab == index, onClick = { tab = index }, text = { Text(title) })
                    }
                }
            }
            when (tab) {
                0 -> {
                    itemsIndexed(pagedPrograms.items) { index, program ->
                        val song = withCover(program.mainSong)
                        if (selecting) {
                            SelectableProgramRow(
                                program = program,
                                coverUrl = detail?.picUrl,
                                checked = selected.contains(program.id),
                                onToggle = {
                                    selected = if (selected.contains(program.id)) selected - program.id
                                    else selected + program.id
                                },
                                duration = formatDuration(song?.dt ?: 0L),
                            )
                        } else {
                            SongRow(
                                index = index,
                                title = program.name,
                                subtitle = song?.name?.takeIf { it != program.name } ?: detail?.name,
                                coverUrl = detail?.picUrl,
                                duration = formatDuration(song?.dt ?: 0L),
                                isCurrent = song != null && song.id == currentSongId,
                                onClick = { playFrom(index) },
                                onPlayNext = song?.let { s -> { Playback.insertNext(s) } },
                                onDownload = song?.let { s -> { Downloads.enqueue(context, s, Settings.quality) } },
                            )
                        }
                    }
                    if (!selecting) {
                        item {
                            cn.mmusic.app.ui.components.PagedFooter(
                                loadingMore = pagedPrograms.loadingMore,
                                hasMore = pagedPrograms.hasMore,
                                itemCount = pagedPrograms.items.size,
                                onLoadMore = { scope.launch { pagedPrograms.loadMore() } },
                            )
                        }
                    }
                }
                1 -> {
                    val list = comments
                    if (list == null) {
                        item { Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(strokeWidth = 3.dp) } }
                    } else {
                        val all = (list.hotComments + list.comments).distinctBy { it.commentId }
                        item {
                            Text(
                                "共 ${list.total} 条评论",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                            )
                        }
                        itemsIndexed(all) { _, c -> CommentRow(c) }
                    }
                }
                else -> {
                    if (recos.isEmpty()) {
                        item { Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(strokeWidth = 3.dp) } }
                    }
                    itemsIndexed(recos) { index, program ->
                        val song = withCover(program.mainSong)
                        SongRow(
                            index = index,
                            title = program.name,
                            subtitle = program.radio?.name ?: song?.name,
                            coverUrl = program.radio?.picUrl ?: detail?.picUrl,
                            duration = formatDuration(song?.dt ?: 0L),
                            isCurrent = song != null && song.id == currentSongId,
                            onClick = {
                                val list = recos.mapNotNull { p -> p.mainSong }
                                if (song != null) Playback.playQueue(listOf(song) + list.filter { it.id != song.id }, 0, explicitContinuous = true)
                            },
                        )
                    }
                }
            }
        }
        }
        if (selecting) {
            MultiSelectBar(
                allSelected = pagedPrograms.items.isNotEmpty() && selected.size == pagedPrograms.items.size,
                count = selected.size,
                onSelectAll = {
                    selected = if (pagedPrograms.items.isNotEmpty() && selected.size == pagedPrograms.items.size) emptySet()
                    else pagedPrograms.items.map { it.id }.toSet()
                },
                onPlayNext = {
                    val picked = pagedPrograms.items.filter { selected.contains(it.id) }.mapNotNull { withCover(it.mainSong) }
                    Playback.insertNextAll(picked)
                    selecting = false
                },
                onDownload = {
                    pagedPrograms.items.filter { selected.contains(it.id) }.forEach { p ->
                        withCover(p.mainSong)?.let { Downloads.enqueue(context, it, Settings.quality) }
                    }
                    selecting = false
                },
            )
        }
    }
}

@Composable
private fun SelectableProgramRow(
    program: DjProgramItem,
    coverUrl: String?,
    checked: Boolean,
    onToggle: () -> Unit,
    duration: String,
) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onToggle).padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = checked, onCheckedChange = { onToggle() })
        AppCover(
            url = coverUrl,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(40.dp).clip(RoundedCornerShape(6.dp)),
        )
        Column(Modifier.weight(1f).padding(start = 10.dp)) {
            Text(program.name, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                program.mainSong?.name ?: "",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Text(duration, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun MultiSelectBar(
    allSelected: Boolean,
    count: Int,
    onSelectAll: () -> Unit,
    onPlayNext: () -> Unit,
    onDownload: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceVariant).padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TextButton(onClick = onSelectAll) { Text(if (allSelected) "取消全选" else "全选") }
        Box(Modifier.weight(1f))
        Text("已选 $count", style = MaterialTheme.typography.labelMedium)
        TextButton(onClick = onPlayNext, enabled = count > 0) { Text("下一首播放") }
        TextButton(onClick = onDownload, enabled = count > 0) { Text("下载") }
    }
}

@Composable
private fun CommentRow(comment: CommentItem) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            AppCover(
                url = comment.user?.avatarUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(28.dp).clip(CircleShape),
            )
            Text(
                comment.user?.nickname ?: "匿名用户",
                style = MaterialTheme.typography.labelMedium,
                modifier = Modifier.padding(start = 8.dp),
            )
        }
        Text(
            comment.content.orEmpty(),
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}

private fun formatDuration(ms: Long): String {
    val total = (ms / 1000).coerceAtLeast(0)
    return "%d:%02d".format(total / 60, total % 60)
}
