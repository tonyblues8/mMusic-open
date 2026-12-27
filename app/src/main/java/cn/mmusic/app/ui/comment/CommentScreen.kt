package cn.mmusic.app.ui.comment

import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.foundation.background
import cn.mmusic.app.ui.components.AppCover
import cn.mmusic.app.ui.components.AppTopBar
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import cn.mmusic.app.data.api.CommentRepository
import cn.mmusic.app.data.api.CookieStore
import cn.mmusic.app.data.api.NeteaseClient
import cn.mmusic.app.data.model.CommentItem
import cn.mmusic.app.data.model.CommentResource
import cn.mmusic.app.data.model.RepliedComment
import cn.mmusic.app.data.model.imageSized
import cn.mmusic.app.player.Playback
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import cn.mmusic.app.ui.components.HideOnScrollFilterBar
import cn.mmusic.app.ui.components.rememberFilterBarScrollState
import androidx.compose.ui.input.nestedscroll.nestedScroll

@Composable
fun CommentScreen(targetId: Long, type: Int, onBack: () -> Unit, backend: CommentBackend? = null) {
    CommentPanel(targetId = targetId, type = type, embedded = false, onClose = onBack, backend = backend)
}

/**
 * 评论区主体：整页用（embedded=false，带返回栏）或嵌在视频播放页下半部分（embedded=true，带关闭按钮）。
 * 两种模式共用同一套排序/输入/分页逻辑，避免复制。
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun CommentPanel(
    targetId: Long,
    type: Int,
    embedded: Boolean = false,
    onClose: () -> Unit = {},
    /** 父级是否已经让出导航栏高度（Scaffold 内容区会；MvScreen 内嵌面板不会） */
    parentReservesNavBar: Boolean = true,
    /** 数据源适配：为空时使用网易（保持原有音乐/视频评论行为）；听书传 ListenCommentBackend */
    backend: CommentBackend? = null,
) {
    val context = LocalContext.current
    val cookies = remember { CookieStore(context) }
    val neteaseRepo = remember { CommentRepository(NeteaseClient(cookies)) }
    val activeBackend = backend ?: remember(targetId, type) {
        NeteaseCommentBackend(neteaseRepo, type, cookies)
    }
    val loggedIn = activeBackend.isLoggedIn(context)
    val scope = rememberCoroutineScope()
    val filterBar = rememberFilterBarScrollState()
    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current

    var sort by remember { mutableIntStateOf(0) } // 0 推荐 1 最热 2 最新
    var total by remember { mutableIntStateOf(0) }
    var input by remember { mutableStateOf("") }
    var hint by remember { mutableStateOf<String?>(null) }
    var sending by remember { mutableStateOf(false) }
    var refreshTick by remember { mutableIntStateOf(0) }
    var replyTo by remember { mutableStateOf<CommentItem?>(null) }

    // R-472：不支持排序的听书后端不能因为发表评论而切换 sort 重建分页状态；
    // sortKey 固定为 0，避免刷新后浏览位置/状态被重建。
    val sortKey = if (activeBackend.supportsSort) sort else 0
    // sort 必须作为 fetch 的 key：否则切换最热/最新后 PagedListState 仍持有推荐接口的旧 lambda
    val commentFetch: suspend (Int, Int) -> Pair<List<CommentItem>, Boolean> = remember(targetId, type, sortKey) {
        { offset, limit ->
            var resp = activeBackend.list(targetId, offset, limit, sortKey)
            // R-472：仅听书旧接口偶发在仍有评论时返回空首屏；不能套到 Z家等新接口，
            // 否则删除最后一条评论后 total 仍为旧值，会被误判并保留已删除的旧列表（R-559）。
            if (activeBackend.retryEmptyWhenTotalPositive && offset == 0 && resp.comments.isEmpty() && total > 0) {
                kotlinx.coroutines.delay(400)
                val retry = runCatching { activeBackend.list(targetId, offset, limit, sortKey) }.getOrNull()
                if (retry != null) resp = retry
                if (resp.comments.isEmpty()) error("评论刷新失败，请稍后重试")
            }
            total = resp.total
            resp.comments to (offset + resp.comments.size < resp.total)
        }
    }
    val paged = remember(commentFetch) {
        cn.mmusic.app.ui.components.PagedListState(20, commentFetch)
    }

    LaunchedEffect(commentFetch, refreshTick) { paged.initialLoad() }

    // R-213：键盘弹出时由 imePadding 在布局阶段把输入框顶到键盘上方，
    // 视频/评论列表不移动（窗口是 adjustNothing）。
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    val density = androidx.compose.ui.platform.LocalDensity.current
    val imePx = WindowInsets.ime.getBottom(density)
    val navPx = WindowInsets.navigationBars.getBottom(density)
    // 触底加载由 PagedListContainer 统一处理，避免页面和容器两个 effect 互相抢

    Column(
        Modifier
            .fillMaxSize()
            .padding(
                bottom = with(density) {
                    val extra = if (imePx > 0) imePx - (if (parentReservesNavBar) navPx else 0) else navPx
                    extra.coerceAtLeast(0).toDp()
                },
            )
            // 左右滑动关闭评论页
            .pointerInput(Unit) {
                val threshold = 90.dp.toPx()
                var accum = 0f
                detectHorizontalDragGestures(
                    onDragStart = { accum = 0f },
                    onHorizontalDrag = { _, dragAmount -> accum += dragAmount },
                    onDragEnd = {
                        if (kotlin.math.abs(accum) > threshold) onClose()
                        accum = 0f
                    },
                    onDragCancel = { accum = 0f },
                )
            },
    ) {
        if (!embedded) {
            AppTopBar(title = "评论 $total", onBack = onClose) {
                if (activeBackend.supportsSort) {
                    HideOnScrollFilterBar(filterBar) { SortChips(sort) { sort = it } }
                }
            }
        } else {
            Row(
                Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 6.dp, bottom = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "评论 $total",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                )
                Spacer(Modifier.width(12.dp))
                if (activeBackend.supportsSort) {
                    HideOnScrollFilterBar(filterBar) { SortChips(sort) { sort = it } }
                }
                Spacer(Modifier.weight(1f))
                IconButton(onClick = onClose) {
                    Icon(Icons.Default.Close, contentDescription = "关闭评论")
                }
            }
        }

        hint?.let {
            Text(
                it,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 16.dp, bottom = 4.dp),
            )
        }

        // R-477：接口分页边界/并发刷新可能带回重复 commentId；LazyColumn 的 key 重复会直接崩。
        // 只把去重后的列表交给渲染层，PagedListState 仍保留原始分页偏移语义。
        val uniqueItems = paged.items.distinctBy { it.commentId }
        val allIds = uniqueItems.map { it.commentId }.toSet()
        val replies = uniqueItems
            .filter { it.beReplied.isNotEmpty() && it.beReplied.first().beRepliedCommentId in allIds }
            .groupBy { it.beReplied.first().beRepliedCommentId }
        val roots = uniqueItems.filter {
            it.beReplied.isEmpty() || it.beReplied.first().beRepliedCommentId !in allIds
        }

        Box(Modifier.fillMaxWidth().weight(1f)) {
        cn.mmusic.app.ui.components.PagedListContainer(
            state = paged,
            listState = listState,
            modifier = Modifier.nestedScroll(filterBar.nestedScrollConnection),
            contentPadding = PaddingValues(16.dp),
            emptyText = "暂无评论",
            renderedItemCount = roots.size,
            onRefreshExtra = { activeBackend.clearCache() },
        ) {
            // 稳定 key：追加分页时避免行错位/闪烁（R-210）
            items(roots, key = { it.commentId }) { comment ->
                val groupedReplies = replies[comment.commentId].orEmpty()
                // 父评论自带的 beReplied（旧接口会直接内联）；已经作为独立条目渲染过的就不再重复
                // R-466：喜马拉雅接口把 replies 直接放在父评论内，走 inlineReplies，避免被当成独立回复过滤掉父评论
                val inlineReplies = comment.beReplied.filterNot { r ->
                    groupedReplies.any { g -> g.user?.userId == r.user?.userId && g.content == r.content }
                } + comment.inlineReplies
                CommentBlock(
                    comment = comment,
                    replies = groupedReplies,
                    inlineReplies = inlineReplies,
                    onReply = { replyTo = comment },
                    onDelete = { target ->
                        if (activeBackend.supportsDelete && loggedIn) {
                            scope.launch {
                                activeBackend.delete(targetId, target.commentId)
                                    .onSuccess { hint = "已删除"; paged.initialLoad() }
                                    .onFailure {
                                        hint = it.message
                                        android.widget.Toast.makeText(
                                            context,
                                            "删除失败：${it.message ?: "请稍后重试"}",
                                            android.widget.Toast.LENGTH_LONG,
                                        ).show()
                                    }
                            }
                        }
                    },
                    onDeleteInline = { reply ->
                        if (activeBackend.supportsDelete && loggedIn && reply.replyId > 0) {
                            scope.launch {
                                activeBackend.delete(targetId, reply.replyId)
                                    .onSuccess { hint = "已删除"; paged.initialLoad() }
                                    .onFailure {
                                        hint = it.message
                                        android.widget.Toast.makeText(
                                            context,
                                            "删除失败：${it.message ?: "请稍后重试"}",
                                            android.widget.Toast.LENGTH_LONG,
                                        ).show()
                                    }
                            }
                        }
                    },
                    onClick = { replyTo = comment },
                )
            }
        }
        }

        // R-209：输入框放到底部、高度约为原来的 2/3
        Row(
            Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.background)
                .padding(horizontal = 12.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // R-209：Material3 OutlinedTextField 有 56dp 最小高度，强压会裁字；
            // 这里用 BasicTextField 自绘，高度约原来的 2/3（38dp）且文字垂直居中。
            BasicTextField(
                value = input,
                onValueChange = { input = it },
                enabled = loggedIn,
                singleLine = true,
                textStyle = MaterialTheme.typography.bodySmall.copy(color = MaterialTheme.colorScheme.onSurface),
                cursorBrush = androidx.compose.ui.graphics.SolidColor(MaterialTheme.colorScheme.primary),
                modifier = Modifier
                    .weight(1f)
                    .height(38.dp)
                    .clip(RoundedCornerShape(19.dp))
                    .border(
                        1.dp,
                        MaterialTheme.colorScheme.outline.copy(alpha = 0.5f),
                        RoundedCornerShape(19.dp),
                    )
                    .padding(horizontal = 14.dp),
                decorationBox = { inner ->
                    Box(contentAlignment = Alignment.CenterStart) {
                        if (input.isEmpty()) {
                            val who = replyTo?.user?.nickname
                            Text(
                                when {
                                    who != null -> "回复 @$who："
                                    loggedIn -> "说点什么…"
                                    else -> "登录后才能评论"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        inner()
                    }
                },
            )
            if (replyTo != null) {
                TextButton(onClick = { replyTo = null }, contentPadding = PaddingValues(horizontal = 6.dp)) {
                    Icon(Icons.Default.Close, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(2.dp))
                    Text("取消", style = MaterialTheme.typography.labelMedium)
                }
            }
            TextButton(
                enabled = loggedIn && input.isNotBlank() && !sending,
                contentPadding = PaddingValues(horizontal = 8.dp),
                onClick = {
                    // R-212：点发送立刻收起输入法，不等接口返回
                    focusManager.clearFocus()
                    keyboard?.hide()
                    scope.launch {
                        sending = true
                        hint = null
                        val text = input
                        val target = replyTo
                        val action = if (target != null) {
                            activeBackend.reply(targetId, text, target.commentId)
                        } else {
                            activeBackend.post(targetId, text)
                        }
                        action
                            .onSuccess {
                                input = ""
                                replyTo = null
                                hint = if (target != null) "已回复" else "已发送"
                                // 新评论在「推荐/最热」第一页里看不到，发完切到「最新」再刷新，
                                // 保证刚发的评论立刻出现在首条（R-212 的 1.2s 写延迟仍保留）
                                // R-472：只有支持排序的后端才切到「最新」；听书后端不重建分页状态
                                if (target == null && activeBackend.supportsSort && sort != 2) sort = 2
                                scope.launch {
                                    kotlinx.coroutines.delay(1200)
                                    refreshTick++
                                    // 回到顶部，方便看到刚发的评论
                                    runCatching { listState.animateScrollToItem(0) }
                                }
                            }
                            .onFailure {
                                hint = it.message
                                android.widget.Toast.makeText(
                                    context,
                                    "发送失败：${it.message ?: "请稍后重试"}",
                                    android.widget.Toast.LENGTH_LONG,
                                ).show()
                            }
                        sending = false
                    }
                },
            ) {
                Icon(Icons.AutoMirrored.Filled.Send, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(2.dp))
                Text("发送", style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}

/** 一条评论 + 挂在它下面的回复 */
@Composable
private fun CommentBlock(
    comment: CommentItem,
    replies: List<CommentItem>,
    inlineReplies: List<RepliedComment>,
    onReply: () -> Unit,
    onDelete: (CommentItem) -> Unit,
    onDeleteInline: (RepliedComment) -> Unit,
    onClick: () -> Unit,
) {
    Column(Modifier.fillMaxWidth().padding(bottom = 14.dp)) {
        CommentRow(comment, onReply = onReply, onDelete = onDelete, onClick = onClick)

        replies.forEach { reply ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(start = 46.dp, top = 8.dp)
                    .combinedClickable(
                        onClick = { onReply() },
                        onLongClick = { onDelete(reply) },
                    ),
            ) {
                AppCover(
                    url = reply.user?.avatarUrl?.imageSized(60),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(26.dp).clip(CircleShape),
                )
                Spacer(Modifier.width(8.dp))
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            reply.user?.nickname ?: "匿名",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.secondary,
                        )
                        Text(
                            " 回复 " + (comment.user?.nickname ?: ""),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    voiceDisplayContent(reply)?.let { text ->
                        Text(
                            text,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(top = 2.dp),
                        )
                    }
                    if (reply.contentResource?.url != null) {
                        VoiceComment(reply.contentResource)
                    }
                }
            }
        }

        inlineReplies.forEach { reply ->
            InlineReplyRow(
                reply = reply,
                parentName = comment.user?.nickname ?: "",
                onReply = onReply,
                onDelete = if (reply.replyId > 0) ({ onDeleteInline(reply) }) else null,
            )
        }
    }
}

@Composable
private fun CommentRow(
    comment: CommentItem,
    onReply: () -> Unit,
    onDelete: (CommentItem) -> Unit,
    onClick: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .combinedClickable(
                onClick = { onClick() },
                onLongClick = { onDelete(comment) },
            ),
    ) {
        AppCover(
            url = comment.user?.avatarUrl?.imageSized(80),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(36.dp).clip(CircleShape),
        )
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                comment.user?.nickname ?: "匿名",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.secondary,
            )
            voiceDisplayContent(comment)?.let { text ->
                Text(
                    text,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
            if (comment.contentResource?.url != null) {
                VoiceComment(comment.contentResource)
            }
        }
        Text(
            "${comment.likedCount}",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}


/** 父评论里内联的回复（旧接口的 beReplied，没有独立 commentId，长按不删）。 */
@Composable
private fun InlineReplyRow(
    reply: RepliedComment,
    parentName: String,
    onReply: () -> Unit,
    onDelete: (() -> Unit)? = null,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = 46.dp, top = 8.dp)
            .combinedClickable(
                onClick = onReply,
                onLongClick = { onDelete?.invoke() },
            ),
    ) {
        AppCover(
            url = reply.user?.avatarUrl?.imageSized(60),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(26.dp).clip(CircleShape),
        )
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    reply.user?.nickname ?: "匿名",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.secondary,
                )
                Text(
                    " 回复 " + parentName,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            displayCommentContent(reply.content)?.let { text ->
                Text(
                    text,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
            reply.contentResource?.url?.let { VoiceComment(reply.contentResource) }
        }
    }
}

/** 语音评论的 content 常带新版客户端占位提示；隐藏这些占位。 */
private fun voiceDisplayContent(comment: CommentItem): String? =
    displayCommentContent(comment.content)

/**
 * 去掉新版客户端的语音占位文案，保留用户真实正文。
 * 回复（beReplied）里没有 contentResource 字段，也要一样剥掉，否则会露出「[发布了语音…]」。
 */
private fun displayCommentContent(raw: String?): String? {
    val text = raw?.trim().orEmpty()
    if (text.isEmpty()) return null
    return text
        .replace("[发布了语音，请前往最新移动端版本查看]", "")
        .replace("发布了语音，请前往最新移动端版本查看", "")
        .replace("[语音]", "")
        .trim()
        .takeIf { it.isNotBlank() }
}

/** 语音评论：点击播放/暂停评论音频（阶段 2：播放器归音频核心 VoicePreview，UI 不再自己建 ExoPlayer）。 */
@Composable
private fun VoiceComment(resource: CommentResource) {
    val context = LocalContext.current
    val url = remember(resource.url) {
        resource.url.orEmpty().replaceFirst("http://", "https://")
    }
    val st by cn.mmusic.app.player.VoicePreview.state.collectAsState()
    val mine = st.url == url

    DisposableEffect(Unit) {
        onDispose {
            // 离开评论页：停掉语音并释放预览通道
            if (cn.mmusic.app.player.VoicePreview.state.value.url == url) {
                cn.mmusic.app.player.VoicePreview.stop()
            }
        }
    }

    Row(
        Modifier
            .padding(top = 4.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(MaterialTheme.colorScheme.onBackground.copy(alpha = 0.10f))
            .clickable {
                if (mine && st.failed) return@clickable
                cn.mmusic.app.player.VoicePreview.toggle(context, url, resource.duration * 1000L)
            }
            .padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            if (mine && st.playing) Icons.Default.Pause else Icons.Default.PlayArrow,
            contentDescription = if (mine && st.playing) "暂停语音" else "播放语音",
            tint = MaterialTheme.colorScheme.secondary,
            modifier = Modifier.size(18.dp),
        )
        Spacer(Modifier.width(6.dp))
        Text(
            when {
                mine && st.failed -> "语音加载失败"
                mine && st.preparing -> "语音加载中…"
                else -> "语音 " + formatVoiceTime(
                    when {
                        mine && st.playing -> st.positionMs
                        mine && st.durationMs > 0 -> st.durationMs
                        else -> resource.duration * 1000L
                    },
                )
            },
            style = MaterialTheme.typography.labelSmall,
            color = if (mine && st.failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.secondary,
        )
    }
}

private fun formatVoiceTime(ms: Long): String {
    val total = (ms / 1000).coerceAtLeast(0)
    return "%d:%02d".format(total / 60, total % 60)
}

@Composable
private fun SortChips(selected: Int, onSelect: (Int) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        FilterChip(selected = selected == 0, onClick = { onSelect(0) }, label = { Text("推荐") })
        FilterChip(selected = selected == 1, onClick = { onSelect(1) }, label = { Text("最热") })
        FilterChip(selected = selected == 2, onClick = { onSelect(2) }, label = { Text("最新") })
    }
}
