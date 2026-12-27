package cn.mmusic.app.ui.zjia

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import cn.mmusic.app.data.model.MvItem
import cn.mmusic.app.data.model.Track
import cn.mmusic.app.data.resume.ResumeRepository
import cn.mmusic.app.data.zjia.ZJiaApi
import cn.mmusic.app.data.zjia.ZJiaDirectoryResume
import cn.mmusic.app.data.zjia.ZJiaMedia
import cn.mmusic.app.data.zjia.ZJiaMediaType
import cn.mmusic.app.data.zjia.toMvItem
import cn.mmusic.app.data.zjia.toTrack
import cn.mmusic.app.ui.components.AppTopBar
import cn.mmusic.app.ui.components.EmptyBox
import cn.mmusic.app.ui.components.ErrorBox
import cn.mmusic.app.ui.components.LoadingBox
import cn.mmusic.app.ui.components.RefreshContainer
import cn.mmusic.app.ui.components.SongRow
import kotlinx.coroutines.CancellationException

/**
 * Z家目录内媒体：getalbumlist 只提供文件名/URL/封面。整目录按 p=1..N 拉全（当前服务端常用一页全量），
 * 点击同类型媒体时把该目录同类型文件组成播放队列，复用唯一 Playback/PlayerScreen/MvPagerScreen。
 */
@Composable
fun ZJiaAlbumScreen(
    path: String,
    title: String,
    expectedCount: Int,
    autoPlay: Boolean,
    onBack: () -> Unit,
    onPlayAudio: (tracks: List<Track>, index: Int, startPositionMs: Long) -> Unit,
    onPlayVideo: (items: List<MvItem>, index: Int, startPositionMs: Long) -> Unit,
) {
    val context = LocalContext.current
    var items by remember(path) { mutableStateOf<List<ZJiaMedia>>(emptyList()) }
    var loading by remember(path) { mutableStateOf(true) }
    var error by remember(path) { mutableStateOf<String?>(null) }
    var refreshKey by remember(path) { mutableIntStateOf(0) }
    var autoStarted by remember(path, autoPlay) { mutableStateOf(false) }
    val listState = rememberLazyListState()

    LaunchedEffect(path, refreshKey) {
        loading = true
        error = null
        try {
            items = ZJiaApi.albumAll(path)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            error = e.message ?: "目录加载失败"
        } finally {
            loading = false
        }
    }

    fun toast(message: String) {
        android.widget.Toast.makeText(context, message, android.widget.Toast.LENGTH_SHORT).show()
    }

    fun play(media: ZJiaMedia) {
        // R-557：同一 url 有历史进度时从上次位置继续（音频/视频都走；完成/开头则从头）。
        val resumeMs = ZJiaDirectoryResume.resumeMs(media, ResumeRepository.zJiaHistory(context))
        when (media.mediaType) {
            ZJiaMediaType.AUDIO -> {
                val tracks = items.mapNotNull { it.toTrack() }
                val index = tracks.indexOfFirst { it.directUrl == media.networkUrl }
                if (index >= 0) onPlayAudio(tracks, index, resumeMs) else toast("这个文件暂时无法播放")
            }
            ZJiaMediaType.VIDEO -> {
                val videos = items.mapNotNull { it.toMvItem() }
                val index = videos.indexOfFirst { it.directUrl == media.networkUrl }
                if (index >= 0) onPlayVideo(videos, index, resumeMs) else toast("这个文件暂时无法播放")
            }
            ZJiaMediaType.UNKNOWN -> toast("暂不支持这个文件类型")
        }
    }

    LaunchedEffect(items, loading, autoPlay, path) {
        if (autoPlay && !autoStarted && !loading && items.isNotEmpty()) {
            autoStarted = true
            // R-593：目录再次进入要续到该目录最近播放的条目（含位置），不是永远第一条。
            val target = ZJiaDirectoryResume.pick(items, ResumeRepository.zJiaHistory(context))
            if (target != null) {
                play(target)
                val targetIndex = items.indexOfFirst { it.networkUrl == target.networkUrl }
                if (targetIndex >= 0) {
                    try {
                        // 第 0 项是「共 N 个文件」，媒体从 1 开始。
                        listState.animateScrollToItem(targetIndex + 1)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                    }
                }
            }
        }
    }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        AppTopBar(title = title.ifBlank { path }, onBack = onBack)
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when {
                loading && items.isEmpty() -> LoadingBox()
                error != null && items.isEmpty() -> ErrorBox(
                    text = "加载失败：$error",
                    onRetry = { refreshKey++ },
                )
                items.isEmpty() -> EmptyBox("这个目录暂时没有可播放的文件")
                else -> RefreshContainer(
                    isRefreshing = loading,
                    onRefresh = { refreshKey++ },
                    modifier = Modifier.fillMaxSize(),
                ) {
                    LazyColumn(Modifier.fillMaxSize(), state = listState) {
                        item {
                            Text(
                                text = if (expectedCount > items.size) {
                                    "共 ${items.size} 个文件（目录标注 $expectedCount）"
                                } else {
                                    "共 ${items.size} 个文件"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                            )
                        }
                        itemsIndexed(
                            items,
                            key = { index, media -> "${media.furl}#$index" },
                        ) { index, media ->
                            SongRow(
                                index = index,
                                title = media.displayName.ifBlank { media.fname },
                                subtitle = when (media.mediaType) {
                                    ZJiaMediaType.AUDIO -> "音频"
                                    ZJiaMediaType.VIDEO -> "视频"
                                    ZJiaMediaType.UNKNOWN -> "不支持"
                                },
                                coverUrl = media.coverUrl.takeIf { it.isNotBlank() },
                                duration = "",
                                onClick = { play(media) },
                            )
                        }
                    }
                }
            }
        }
    }
}
