package cn.mmusic.app.ui.wiki

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import cn.mmusic.app.ui.components.AppCover
import cn.mmusic.app.ui.components.AppTopBar
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import cn.mmusic.app.data.api.CookieStore
import cn.mmusic.app.data.api.NeteaseClient
import cn.mmusic.app.data.api.SheetInfo
import cn.mmusic.app.data.api.SimilarSong
import cn.mmusic.app.data.api.WikiRepository
import cn.mmusic.app.data.model.Track
import cn.mmusic.app.data.model.imageSized
import cn.mmusic.app.player.Playback

/** 音乐百科：歌曲简介 + 相似歌曲 + 乐谱（点开看大图） */
@Composable
fun SongWikiScreen(title: String?, songId: Long, onBack: () -> Unit, onOpenSheet: (Long, String) -> Unit = { _, _ -> }) {
    val context = LocalContext.current
    val repo = remember { WikiRepository(NeteaseClient(CookieStore(context))) }

    var loading by remember { mutableStateOf(true) }
    var info by remember { mutableStateOf(cn.mmusic.app.data.api.WikiInfo()) }
    var sheets by remember { mutableStateOf<List<SheetInfo>>(emptyList()) }

    LaunchedEffect(songId) {
        loading = true
        info = repo.wiki(songId)
        sheets = repo.sheets(songId)
        loading = false
    }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            AppTopBar(title = "音乐百科", onBack = onBack) {
                title?.takeIf { it.isNotBlank() }?.let {
                    Text(
                        it,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(end = 12.dp).width(120.dp),
                    )
                }
            }

            if (loading) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(strokeWidth = 3.dp)
                }
                return@Column
            }

            LazyColumn(contentPadding = PaddingValues(16.dp), modifier = Modifier.fillMaxSize()) {
                // ① 简要信息（来自「乐评」块时标出来源）
                item { SectionHeader("简要信息") }
                item {
                    val desc = info.description
                    if (desc.isNullOrBlank()) {
                        Text(
                            "这首歌暂时没有百科简介",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            info.descriptionSource?.let { src ->
                                Text(
                                    src,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                            Text(
                                desc.trim(),
                                style = MaterialTheme.typography.bodyMedium,
                                lineHeight = MaterialTheme.typography.bodyMedium.fontSize * 1.6f,
                            )
                        }
                    }
                }

                // ①-b 标签：曲风 / 推荐标签 / 语种 / BPM
                if (info.tags.isNotEmpty()) {
                    item { SectionHeader("曲风 · 标签") }
                    items(info.tags) { tag ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
                            Text(
                                tag.label,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.width(72.dp).padding(top = 6.dp),
                            )
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.weight(1f),
                            ) {
                                tag.values.forEach { v ->
                                    Text(
                                        v,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(MaterialTheme.colorScheme.surfaceVariant)
                                            .padding(horizontal = 10.dp, vertical = 5.dp),
                                    )
                                }
                            }
                        }
                    }
                }

                // ①-c 影视节目
                if (info.entertainment.isNotEmpty()) {
                    item { SectionHeader("影视节目") }
                    items(info.entertainment) { e ->
                        Text(
                            "· $e",
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(vertical = 3.dp),
                        )
                    }
                }

                // ② 相似歌曲
                if (info.similar.isNotEmpty()) {
                    item { SectionHeader("相似歌曲") }
                    items(info.similar) { song ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable {
                                    val tracks = info.similar.map { Track(id = it.id, name = it.title) }
                                    Playback.playQueue(tracks, info.similar.indexOf(song))
                                }
                                .padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            AppCover(
                                url = song.cover?.imageSized(90),
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.size(42.dp).clip(RoundedCornerShape(6.dp)),
                            )
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(song.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    song.artist,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }

                // ③ 乐谱
                item { SectionHeader("乐谱") }
                if (sheets.isEmpty()) {
                    item {
                        Text(
                            "这首歌暂时没有乐谱",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                } else {
                    items(sheets) { sheet ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable { onOpenSheet(sheet.id, sheet.name) }
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            AppCover(
                                url = sheet.coverImageUrl?.imageSized(90),
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.size(42.dp).clip(RoundedCornerShape(6.dp)),
                            )
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    listOf(sheet.name, sheet.musicKey, sheet.chordName, sheet.playVersion)
                                        .filter { it.isNotBlank() }
                                        .joinToString(" · "),
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Text("查看大图", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
        }

    }
}

@Composable
private fun SectionHeader(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(top = 16.dp, bottom = 8.dp),
    )
}
