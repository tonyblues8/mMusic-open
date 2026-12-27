package cn.mmusic.app.ui.local

import androidx.compose.material3.AlertDialog
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Spacer
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Lock
import android.Manifest
import android.content.ContentUris
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import cn.mmusic.app.ui.components.EmptyBox
import cn.mmusic.app.ui.components.AppTopBar
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import cn.mmusic.app.player.Playback
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

private data class LocalTrack(
    val id: Long,
    val title: String,
    val artist: String,
    val durationMs: Long,
    val uri: Uri,
    val folder: String = "",
    /** 文件名「歌名_id」里解析出来的网易云 songId，0 表示没有 */
    val songId: Long = 0,
    val fileName: String = "",
    val isVideo: Boolean = false,
    /** R-483：来源（文件名 `_xm_` 为听书，其余为网易音乐） */
    val source: String = cn.mmusic.app.data.model.Track.SOURCE_NETEASE,
    /** R-510/R-511：视频文件名里的网易 id（数字 MV id 或 hex vid） */
    val videoId: String? = null,
) {
    /** 文件名是否已经是「xxx_id.ext」 */
    val hasId: Boolean
        get() = cn.mmusic.app.data.local.parseIdFromFileName(fileName) > 0
}

/** 扫设备上所有音乐（不管在哪个目录），排除铃声/通知音这类短音频 */
private const val LOCAL_RESUME_KEY = "local"

/** 本地列表的时长格式化（与歌曲行一致：m:ss） */
private fun formatLocalDuration(ms: Long): String {
    if (ms <= 0) return ""
    val total = ms / 1000
    return "%d:%02d".format(total / 60, total % 60)
}

@Composable
fun LocalMediaScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    var granted by remember {
        mutableStateOf(
            Build.VERSION.SDK_INT < 33 ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.READ_MEDIA_AUDIO) ==
                PackageManager.PERMISSION_GRANTED,
        )
    }
    var tracks by remember { mutableStateOf<List<LocalTrack>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var reload by remember { mutableStateOf(0) }
    var fixTrigger by remember { mutableIntStateOf(0) }
    var fixing by remember { mutableStateOf(false) }
    var fixSummary by remember { mutableStateOf<String?>(null) }
    var progressText by remember { mutableStateOf<String?>(null) }
    // R-253：SAF 目录授权批量补标签
    var safBusy by remember { mutableStateOf(false) }
    var safProgress by remember { mutableStateOf<String?>(null) }
    var safSummary by remember { mutableStateOf<String?>(null) }
    // R-475：本地播放列表的目录来源（all 默认旧行为 / dir 选中的文件夹 / empty 删除后待重建）
    val initialPlaylistState = remember { cn.mmusic.app.data.local.LocalPlaylistDirStore.state(context) }
    var playlistMode by remember { mutableStateOf(initialPlaylistState.mode) }
    var playlistDirPath by remember { mutableStateOf(initialPlaylistState.path) }
    var showClearPlaylist by remember { mutableStateOf(false) }


    // Android 13+ 音频/视频是两个独立权限，要一起申请，否则查不到别人的视频
    val permissions = remember {
        if (Build.VERSION.SDK_INT >= 33) {
            arrayOf(Manifest.permission.READ_MEDIA_AUDIO, Manifest.permission.READ_MEDIA_VIDEO)
        } else {
            arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
        }
    }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        granted = result[Manifest.permission.READ_MEDIA_AUDIO] == true ||
            result[Manifest.permission.READ_MEDIA_VIDEO] == true ||
            result[Manifest.permission.READ_EXTERNAL_STORAGE] == true ||
            Build.VERSION.SDK_INT < 33
    }

    LaunchedEffect(granted, reload, playlistMode, playlistDirPath) {
        if (!granted) return@LaunchedEffect
        loading = true
        if (playlistMode == cn.mmusic.app.data.local.LocalPlaylistDirStore.MODE_EMPTY) {
            tracks = emptyList()
        } else {
            val all = withContext(Dispatchers.IO) { queryLocal(context) }
            tracks = if (playlistMode == cn.mmusic.app.data.local.LocalPlaylistDirStore.MODE_DIR) {
                val path = playlistDirPath
                if (path == null) emptyList() else all.filter {
                    cn.mmusic.app.data.local.LocalPlaylistDirStore.matchesFolder(it.folder, path)
                }
            } else {
                all
            }
        }
        loading = false
    }

    val netease = remember {
        cn.mmusic.app.data.api.NeteaseClient(
            cn.mmusic.app.data.api.CookieStore(context),
            useQuickTimeouts = true,
        )
    }
    val fixer = remember { cn.mmusic.app.data.api.LocalFixRepository(netease) }
    val listenApi = remember { cn.mmusic.app.data.ximalaya.listen.ListenApi() }
    val scope = rememberCoroutineScope()
    // R-475：添加本地文件夹 → 作为本地播放列表来源（替换旧来源）；只筛选 MediaStore，不改文件。
    val addDirLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree(),
    ) { tree ->
        if (tree == null) return@rememberLauncherForActivityResult
        runCatching {
            context.contentResolver.takePersistableUriPermission(
                tree,
                android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION,
            )
        }.onFailure { android.util.Log.w("mMusic", "local dir permission: ${it.message}") }
        val path = cn.mmusic.app.data.local.LocalPlaylistDirStore.relativePathFromTree(tree)
        if (path == null) {
            android.widget.Toast.makeText(
                context,
                "暂不支持这个目录来源，请选择本机存储中的文件夹",
                android.widget.Toast.LENGTH_LONG,
            ).show()
            return@rememberLauncherForActivityResult
        }
        val before = cn.mmusic.app.data.local.LocalPlaylistDirStore.state(context)
        val same = before.mode == cn.mmusic.app.data.local.LocalPlaylistDirStore.MODE_DIR && before.path == path
        cn.mmusic.app.data.local.LocalPlaylistDirStore.setDirectory(context, tree, path)
        playlistMode = cn.mmusic.app.data.local.LocalPlaylistDirStore.MODE_DIR
        playlistDirPath = path
        // 列表来源变了就清掉旧的本地续播；同一目录重扫则保留（R-476）
        if (!same) cn.mmusic.app.data.resume.ResumeRepository.clearMusic(LOCAL_RESUME_KEY)
        android.widget.Toast.makeText(
            context,
            "已切换本地播放列表：" + path.ifBlank { "存储根目录" },
            android.widget.Toast.LENGTH_SHORT,
        ).show()
    }
    // 用户选目录 → 持久化授权 → 对目录内非本应用文件回写 MP3/FLAC 标签
    val treeLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree(),
    ) { tree ->
        if (tree == null) return@rememberLauncherForActivityResult
        runCatching {
            context.contentResolver.takePersistableUriPermission(
                tree,
                android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or
                    android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
            )
        }.onFailure { android.util.Log.w("mMusic", "saf takePermission: ${it.message}") }
        android.util.Log.d("mMusic", "saf tree=$tree")
        safBusy = true
        safProgress = "正在扫描目录…"
        scope.launch {
            val summary = runCatching {
                withContext(Dispatchers.IO) {
                    cn.mmusic.app.data.local.SafTagBackfill.run(
                        context, tree, netease, listenApi,
                    ) { text -> safProgress = text }
                }
            }.getOrNull()
            safBusy = false
            safProgress = null
            safSummary = summary?.toText() ?: "批量补标签失败（目录授权可能被系统收回）"
            reload++
        }
    }
    var pendingPlans by remember { mutableStateOf<List<Pair<Uri, String>>>(emptyList()) }

    val writeConsent = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult(),
    ) { result ->
        var ok = 0
        if (result.resultCode == android.app.Activity.RESULT_OK) {
            pendingPlans.forEach { pair: Pair<Uri, String> ->
                if (applyRename(context, pair.first, pair.second)) ok++
            }
        }
        android.widget.Toast.makeText(
            context,
            if (ok > 0) "已重命名 $ok 首" else "没有改成功（可能没授权）",
            android.widget.Toast.LENGTH_LONG,
        ).show()
        pendingPlans = emptyList()
        fixing = false
        reload++
    }

    // 授权弹窗如果一直不回调（某些 ROM 不出弹窗），15 秒后把状态收回来，避免永久转圈
    LaunchedEffect(pendingPlans) {
        if (pendingPlans.isEmpty()) return@LaunchedEffect
        kotlinx.coroutines.delay(15_000)
        if (pendingPlans.isNotEmpty()) {
            pendingPlans = emptyList()
            fixing = false
            android.widget.Toast.makeText(
                context,
                "没拿到改名授权（不是本 App 下载的文件，系统默认不允许改）",
                android.widget.Toast.LENGTH_LONG,
            ).show()
        }
    }

    // 用自增计数器当 key：如果在 effect 里把 key 改回 false，协程会把自己取消掉
    LaunchedEffect(fixTrigger) {
        if (fixTrigger == 0) return@LaunchedEffect
        // 唯一的判据：文件名是不是「下划线 + id + 扩展名」，例如 xxx_2038820566.mp3。
        // 不带这个后缀的一律要处理（包括纯数字文件名 1295009639.mp3）。
        // 整理文件名只按歌曲「歌名_id」查网易；视频不参与，避免把 MV id 当歌曲 id 改名。
        val targets = tracks.filter { !it.hasId && !it.isVideo }
        android.util.Log.d(
            "mMusic",
            "fix: total=${tracks.size} targets=${targets.size} " +
                "sample=" + tracks.take(3).map { "${it.title}(id=${it.songId},file=${it.fileName})" },
        )
        if (targets.isEmpty()) {
            fixSummary = "本机共 ${tracks.size} 首，全部已经带 id（文件名形如「歌名_id」），\n不需要整理。"
            return@LaunchedEffect
        }

        // 需要「所有文件访问」才能改不是本 App 创建的文件
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
            !android.os.Environment.isExternalStorageManager()
        ) {
            runCatching {
                context.startActivity(
                    android.content.Intent(
                        android.provider.Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                        android.net.Uri.parse("package:" + context.packageName),
                    ),
                )
            }.onFailure {
                runCatching {
                    context.startActivity(
                        android.content.Intent(android.provider.Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION),
                    )
                }
            }
            fixSummary = "需要「所有文件访问」权限才能改文件名。\n\n" +
                "已为你打开设置页，开启后返回，再点一次整理即可。"
            return@LaunchedEffect
        }

        fixing = true
        var ok = 0
        var fail = 0
        var noMatch = 0
        var skip = 0
        val existing = tracks.map { it.title }.toMutableSet()

        // 边查边改：每首单独 25 秒超时，改完立刻落盘，
        // 不再"全部查完再统一改"——文件一多会撞总超时，导致一条都不改。
        withContext(Dispatchers.IO) {
            targets.forEachIndexed { idx, t ->
                progressText = "正在处理 ${idx + 1}/${targets.size}：${t.title.take(18)}"
                // 扩展名保留原始大小写（.MP3 还是 .MP3），只在比较时转小写
                val ext = t.fileName.substringAfterLast('.', "").ifBlank { "mp3" }
                val newName = withTimeoutOrNull(25_000) {
                    val t2 = t.title.trim()
                    if (t2.length >= 5 && t2.all { it.isDigit() }) {
                        fixer.nameById(t2.toLong())?.let { "${it}_${t2.toLong()}.$ext" }
                    } else {
                        fixer.searchByName(t2)?.let { pair -> "${pair.second}_${pair.first}.$ext" }
                    }
                }
                if (newName.isNullOrBlank()) {
                    noMatch++
                    return@forEachIndexed
                }
                val base = newName.substringBeforeLast('.')
                if (base == t.title || base in existing) {
                    skip++
                    return@forEachIndexed
                }
                existing += base
                val renamed = cn.mmusic.app.data.local.renameLocalFile(
                    context,
                    cn.mmusic.app.data.local.LocalSong(
                        uri = t.uri,
                        title = t.title,
                        artist = t.artist,
                        durationMs = t.durationMs,
                        folder = t.folder,
                        songId = t.songId,
                        fileName = t.fileName,
                        source = t.source,
                    ),
                    newName,
                )
                if (renamed) ok++ else fail++
            }
        }

        fixing = false
        progressText = null
        android.util.Log.d("mMusic", "fix: done ok=$ok noMatch=$noMatch fail=$fail skip=$skip of ${targets.size}")
        val lines = buildList {
            add("本机共 ${tracks.size} 首，本次待处理 ${targets.size} 首")
            if (targets.size < tracks.size) {
                val skipped = tracks.filterNot { it in targets }
                val demo = skipped.take(2).joinToString("、") { "${it.title}(id=${it.songId})" }
                add("跳过 ${skipped.size} 首（判定为已带 id）：$demo")
            }
            add("已重命名 $ok 首")
            if (noMatch > 0) add("未匹配到 $noMatch 首（服务端限流或歌名不符）")
            if (fail > 0) add("改名失败 $fail 首（写权限/目标已存在）")
            if (skip > 0) add("跳过 $skip 首（已有同名文件）")
        }
        fixSummary = lines.joinToString("\n")
        reload++
    }

    fixSummary?.let { text ->
        AlertDialog(
            onDismissRequest = { fixSummary = null },
            title = { Text("整理结果") },
            text = { Text(text) },
            confirmButton = {
                TextButton(onClick = { fixSummary = null }) { Text("知道了") }
            },
        )
    }

    safSummary?.let { text ->
        AlertDialog(
            onDismissRequest = { safSummary = null },
            title = { Text("补全标签结果") },
            text = { Text(text) },
            confirmButton = {
                TextButton(onClick = { safSummary = null }) { Text("知道了") }
            },
        )
    }

    if (showClearPlaylist) {
        AlertDialog(
            onDismissRequest = { showClearPlaylist = false },
            title = { Text("删除全部播放列表") },
            text = {
                Text("只清空本地播放列表的目录选择，不删除设备上的音频/视频文件。删除后点右上角“添加本地文件夹”重新选择目录即可重建播放列表。")
            },
            confirmButton = {
                TextButton(onClick = {
                    cn.mmusic.app.data.local.LocalPlaylistDirStore.clear(context)
                    playlistMode = cn.mmusic.app.data.local.LocalPlaylistDirStore.MODE_EMPTY
                    playlistDirPath = null
                    cn.mmusic.app.data.resume.ResumeRepository.clearMusic(LOCAL_RESUME_KEY)
                    showClearPlaylist = false
                    android.widget.Toast.makeText(
                        context,
                        "已清空本地播放列表（文件未删除）",
                        android.widget.Toast.LENGTH_SHORT,
                    ).show()
                }) { Text("删除") }
            },
            dismissButton = { TextButton(onClick = { showClearPlaylist = false }) { Text("取消") } },
        )
    }

    // R-476：本地队列与在线列表共用 ResumeRepository；按保存的标题找到上次条目，连同毫秒位置一起续播。
    // 列表已变化（标题找不到）时从 0 开始，避免拿旧下标续到别的歌。
    fun localResumeTarget(): Pair<Int, Long> {
        if (!cn.mmusic.app.data.config.AppConfig.defaults.continuousPlayback) return 0 to 0L
        val e = cn.mmusic.app.data.resume.ResumeRepository.music(LOCAL_RESUME_KEY) ?: return 0 to 0L
        val label = e.label
        if (label.isNotBlank()) {
            val idx = tracks.indexOfFirst { it.title == label }
            return if (idx >= 0) idx to e.position.coerceAtLeast(0) else 0 to 0L
        }
        val idx = e.index.coerceIn(0, (tracks.size - 1).coerceAtLeast(0))
        return idx to 0L
    }

    fun localResumePositionAt(index: Int): Long {
        val (savedIndex, pos) = localResumeTarget()
        return if (savedIndex == index) pos else 0L
    }

    Column(Modifier.fillMaxSize()) {
        AppTopBar(title = "本地音乐", onBack = onBack) {
            IconButton(onClick = { reload++ }) {
                Icon(Icons.Default.Refresh, contentDescription = "重新扫描")
            }
            IconButton(onClick = { fixTrigger++ }) {
                Icon(Icons.Default.Edit, contentDescription = "整理文件名")
            }
            // R-475：添加本地文件夹并替换本地播放列表（只筛选目录，不删除文件）
            IconButton(
                onClick = { addDirLauncher.launch(null) },
                enabled = !safBusy && !fixing,
            ) {
                Icon(Icons.Default.FolderOpen, contentDescription = "添加本地文件夹")
            }
            IconButton(onClick = { showClearPlaylist = true }) {
                Icon(Icons.Default.Delete, contentDescription = "删除全部播放列表")
            }
            // R-253：不走「所有文件访问」，用 SAF 目录授权给别人的文件补内嵌标签
            IconButton(onClick = { treeLauncher.launch(null) }, enabled = !safBusy && !fixing) {
                Icon(Icons.Default.CreateNewFolder, contentDescription = "补全标签")
            }
        }

        if (fixing) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(8.dp))
                Text(progressText ?: "正在匹配并整理文件名…", style = MaterialTheme.typography.bodySmall)
            }
        }

        if (safBusy) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(8.dp))
                Text(safProgress ?: "正在补全标签…", style = MaterialTheme.typography.bodySmall)
            }
        }

        if (!granted) {
            Column(
                Modifier.fillMaxSize().padding(32.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text("需要读取音频权限", style = MaterialTheme.typography.titleMedium)
                Text(
                    "需要读取设备上的音乐文件，用来列出本地歌曲（不会上传）",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                TextButton(onClick = { launcher.launch(permissions) }) {
                    Icon(Icons.Default.Lock, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("授权")
                }
            }
            return
        }

        when {
            loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(strokeWidth = 3.dp)
            }
            tracks.isEmpty() -> EmptyBox(
                when (playlistMode) {
                    cn.mmusic.app.data.local.LocalPlaylistDirStore.MODE_EMPTY ->
                        "本地播放列表已清空（不会删除文件）。点右上角“添加本地文件夹”重新选择目录。"
                    cn.mmusic.app.data.local.LocalPlaylistDirStore.MODE_DIR ->
                        "这个文件夹里没有找到音频文件，点右上角“添加本地文件夹”重新选择。"
                    else -> "这台设备上没扫到音乐文件，点右上角刷新试试"
                },
            )
            else -> LazyColumn(contentPadding = PaddingValues(vertical = 8.dp), modifier = Modifier.fillMaxSize()) {
                item {
                    // 与其它播放列表一致的头部：标题 + 统计 + 全宽「播放全部」胶囊（R-189）
                    Column(Modifier.fillMaxWidth().padding(16.dp)) {
                        Text(
                            "本地音乐",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Spacer(Modifier.height(4.dp))
                        val folderHint = if (playlistMode == cn.mmusic.app.data.local.LocalPlaylistDirStore.MODE_DIR) {
                            " · 文件夹: " + (playlistDirPath?.ifBlank { "存储根目录" } ?: "")
                        } else ""
                        Text(
                            "${tracks.size} 首 · ${formatLocalDuration(tracks.sumOf { it.durationMs })}$folderHint",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.7f),
                        )
                        Spacer(Modifier.height(12.dp))
                        androidx.compose.material3.Button(
                            onClick = {
                                val queue = tracks.map {
                                    Playback.LocalItem(
                                        it.uri, it.title, it.artist, it.songId,
                                        isVideo = it.isVideo,
                                        source = it.source,
                                        videoId = it.videoId,
                                        durationMs = it.durationMs,
                                    )
                                }
                                val (start, startPositionMs) = localResumeTarget()
                                Playback.playLocalQueue(
                                    queue,
                                    start.coerceIn(0, (queue.size - 1).coerceAtLeast(0)),
                                    resumeKey = LOCAL_RESUME_KEY,
                                    startPositionMs = startPositionMs,
                                    explicitContinuous = true,
                                )
                            },
                            modifier = Modifier.fillMaxWidth(),
                            colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.onBackground,
                                contentColor = MaterialTheme.colorScheme.background,
                            ),
                            shape = androidx.compose.foundation.shape.RoundedCornerShape(24.dp),
                            contentPadding = PaddingValues(vertical = 10.dp),
                        ) {
                            Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("播放全部", style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
                itemsIndexed(tracks) { index, item ->
                    val realName = item.fileName.substringBeforeLast('.')
                    val extra = if (realName.isNotBlank() && realName != item.title) "文件:$realName" else ""
                    // R-234：列表封面/标题/歌手优先取文件内标签（离线也能看到封面）
                    val ctx = LocalContext.current
                    val coverKey = remember(item.uri) {
                        if (item.songId > 0) item.songId.toString() else item.uri.toString().hashCode().toString()
                    }
                    val meta by produceState<Pair<cn.mmusic.app.data.local.LocalTags?, String?>>(
                        initialValue = cn.mmusic.app.data.local.LocalTagCache.get(item.uri.toString()) to
                            cn.mmusic.app.data.local.LocalCoverStore.cached(ctx, coverKey),
                        item.uri,
                    ) {
                        if (value.first == null || value.second == null) {
                            value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                                val tags = cn.mmusic.app.data.local.LocalTagCache.getOrLoad(ctx, item.uri)
                                val cover = tags.coverBytes?.let {
                                    cn.mmusic.app.data.local.LocalCoverStore.save(ctx, coverKey, it)
                                }
                                tags to (cover ?: cn.mmusic.app.data.local.LocalCoverStore.cached(ctx, coverKey))
                            }
                        }
                    }
                    val tagTitle = meta.first?.title
                    val tagArtist = meta.first?.artist
                    cn.mmusic.app.ui.components.SongRow(
                        index = index,
                        title = tagTitle ?: item.title,
                        subtitle = listOf(tagArtist ?: item.artist, item.folder, extra).filter { it.isNotBlank() }.joinToString(" · "),
                        coverUrl = meta.second,
                        duration = formatLocalDuration(item.durationMs),
                        showCover = true,
                        onClick = {
                            val queue = tracks.map {
                                Playback.LocalItem(
                                    it.uri, it.title, it.artist, it.songId,
                                    isVideo = it.isVideo,
                                    source = it.source,
                                    videoId = it.videoId,
                                    coverUrl = meta.second,
                                    durationMs = it.durationMs,
                                )
                            }
                            Playback.playLocalQueue(
                                queue,
                                index.coerceAtLeast(0),
                                resumeKey = LOCAL_RESUME_KEY,
                                startPositionMs = localResumePositionAt(index),
                            )
                        },
                    )
                }
            }
        }
    }
}

private suspend fun queryLocal(context: android.content.Context): List<LocalTrack> =
    cn.mmusic.app.data.local.queryLocalSongs(context).map { song ->
        LocalTrack(
            id = 0,
            title = song.title,
            artist = song.artist,
            durationMs = song.durationMs,
            uri = song.uri,
            folder = song.folder,
            songId = song.songId,
            fileName = song.fileName,
            isVideo = song.isVideo,
            source = song.source,
            videoId = song.videoId,
        )
    }



private fun formatDuration(ms: Long): String {
    val total = (ms / 1000).coerceAtLeast(0)
    return "%d:%02d".format(total / 60, total % 60)
}

/** 真正改文件名：MediaStore 里改 DISPLAY_NAME；返回是否真的改成功 */
private fun applyRename(context: android.content.Context, uri: Uri, newName: String): Boolean = runCatching {
    val values = android.content.ContentValues().apply {
        put(MediaStore.MediaColumns.DISPLAY_NAME, newName)
    }
    context.contentResolver.update(uri, values, null, null) > 0
}.getOrDefault(false)
