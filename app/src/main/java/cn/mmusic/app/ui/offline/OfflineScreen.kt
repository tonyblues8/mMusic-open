package cn.mmusic.app.ui.offline

import cn.mmusic.app.data.model.isNetease
import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import cn.mmusic.app.data.local.LocalSong
import cn.mmusic.app.data.local.queryLocalSongs
import cn.mmusic.app.data.local.toPlaybackItems
import cn.mmusic.app.player.Playback

/**
 * 离线模式（飞机上很常用）：
 * 1) 先确保有读音频权限
 * 2) 扫描本机音乐 → 建成播放队列
 * 3) 队列非空才打开播放页；扫不到就停在这里告诉用户原因
 */
@Composable
fun OfflineScreen(onRetryNetwork: () -> Unit) {
    val context = LocalContext.current

    var granted by remember {
        mutableStateOf(
            Build.VERSION.SDK_INT < 33 ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.READ_MEDIA_AUDIO) ==
                PackageManager.PERMISSION_GRANTED ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.READ_EXTERNAL_STORAGE) ==
                PackageManager.PERMISSION_GRANTED,
        )
    }
    var loading by remember { mutableStateOf(false) }
    var scanned by remember { mutableStateOf(false) }
    var songs by remember { mutableStateOf<List<LocalSong>>(emptyList()) }
    var showPlayer by remember { mutableStateOf(false) }
    val playbackState by Playback.state.collectAsState()

    // 离线播放页不是 AppRoot 的返回栈成员；没有这层 BackHandler 时系统返回会直接退出 App。
    BackHandler(enabled = showPlayer) { showPlayer = false }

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

    // 没权限先要权限（离线时用户可能从没进过本地音乐页）
    LaunchedEffect(Unit) {
        if (!granted) launcher.launch(permissions)
    }

    LaunchedEffect(granted) {
        if (!granted) return@LaunchedEffect
        loading = true
        var found = queryLocalSongs(context)
        if (found.isEmpty()) {
            // MediaStore 没索引到（常见于自己拷进来的歌），直接扫目录
            found = cn.mmusic.app.data.local.scanByFileSystem(context)
        }
        songs = found
        android.util.Log.d("mMusic", "offline songs=${songs.size}")
        loading = false
        scanned = true
        // 关键：先把歌单建好，有歌才进播放页
        if (songs.isNotEmpty()) {
            Playback.playLocalQueue(songs.toPlaybackItems(), 0, autoPlay = false)
            showPlayer = true
        }
    }

    fun playFrom(index: Int) {
        if (songs.isEmpty()) return
        Playback.playLocalQueue(songs.toPlaybackItems(), index.coerceIn(0, songs.lastIndex), autoPlay = true)
        showPlayer = true
    }

    if (showPlayer) {
        cn.mmusic.app.ui.player.PlayerScreen(
            onBack = { showPlayer = false },
            onOpenComments = {
                android.widget.Toast.makeText(context, "离线模式看不了评论", android.widget.Toast.LENGTH_SHORT).show()
            },
            onOpenWiki = { _, _ ->
                android.widget.Toast.makeText(context, "离线模式看不了百科", android.widget.Toast.LENGTH_SHORT).show()
            },
        )
        return
    }

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("离线模式", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f))
            TextButton(onClick = onRetryNetwork) {
                Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("联网")
            }
        }

        when {
            !granted -> Column(
                Modifier.fillMaxSize().padding(24.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text("需要读取本机音乐", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.padding(6.dp))
                Text(
                    "离线模式靠本机音乐播放，需要「音乐和音频」权限",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.padding(10.dp))
                Button(onClick = { launcher.launch(permissions) }) {
                    Icon(Icons.Default.Lock, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("去授权")
                }
            }

            loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator(strokeWidth = 3.dp)
                    Spacer(Modifier.padding(8.dp))
                    Text("正在扫描本机音乐…", style = MaterialTheme.typography.bodySmall)
                }
            }

            songs.isEmpty() -> Column(
                Modifier.fillMaxSize().padding(24.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text("本机没有找到音乐文件", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.padding(6.dp))
                Text(
                    "把歌拷到手机的 Music 目录后再打开，或联网后下载；下载的文件在 Music 目录里",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
                    !android.os.Environment.isExternalStorageManager()
                ) {
                    Spacer(Modifier.padding(10.dp))
                    Text(
                        "如果歌在别的目录（网易云、QQ音乐等），需要开启「所有文件访问」才能扫到",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.padding(6.dp))
                    Button(onClick = {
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
                    }) {
                        Icon(Icons.Default.Lock, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("开启所有文件访问")
                    }
                }
                Spacer(Modifier.padding(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = {
                        granted = true
                        loading = true
                        // 触发重新扫描
                        songs = emptyList()
                        scanned = false
                    }) {
                        Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("重新扫描")
                    }
                    Button(onClick = onRetryNetwork) {
                        Text("联网")
                    }
                }
            }

            else -> {
                Text(
                    "已载入本机歌曲 ${songs.size} 首",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 20.dp),
                )
                Spacer(Modifier.padding(4.dp))
                Button(
                    onClick = { playFrom(0) },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
                ) {
                    Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("播放全部（${songs.size}）")
                }
                Spacer(Modifier.padding(4.dp))
                LazyColumn(contentPadding = PaddingValues(vertical = 8.dp), modifier = Modifier.fillMaxSize()) {
                    items(songs) { song ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable {
                                    val index = songs.indexOf(song).coerceAtLeast(0)
                                    playFrom(index)
                                }
                                .padding(horizontal = 20.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            val current = playbackState.track?.takeIf { it.isNetease }
                            val isCurrent = current != null && (
                                (song.songId > 0 && current.id == song.songId) ||
                                    current.name == song.title
                                )
                            if (isCurrent) {
                                cn.mmusic.app.ui.components.PlayingBars(
                                    modifier = Modifier.size(width = 18.dp, height = 14.dp),
                                )
                                Spacer(Modifier.width(8.dp))
                            }
                            Column(Modifier.weight(1f)) {
                                Text(
                                    song.title,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    color = MaterialTheme.colorScheme.onBackground,
                                )
                                Text(
                                    listOf(song.artist, song.folder).filter { it.isNotBlank() }.joinToString(" · "),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
