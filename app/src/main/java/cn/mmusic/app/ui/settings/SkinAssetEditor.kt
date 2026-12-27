package cn.mmusic.app.ui.settings

import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.Typeface
import android.net.Uri
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import cn.mmusic.app.data.config.AppConfig
import cn.mmusic.app.data.config.SkinAssetUpdate
import cn.mmusic.app.data.config.SkinPack
import cn.mmusic.app.data.config.SkinIconSlots
import java.io.File

internal data class AssetSlot(
    val base: String,
    val label: String,
    val allowedExt: List<String>,
    val isFont: Boolean = false,
    val targetPx: Int = 0,
    val cropSquare: Boolean = false,
    val preserveAnimation: Boolean = false,
    val hint: String = "",
)

internal val IMAGE_SLOTS = listOf(
    AssetSlot("logo", "默认 logo / 图片占位", listOf("png", "jpg", "jpeg", "webp"), targetPx = 512,
        hint = "PNG/JPG/WebP；≤4MB；自动缩到 ≤512px（JPG 无透明）"),
    AssetSlot("logo-dark", "暗色 logo", listOf("png", "jpg", "jpeg", "webp"), targetPx = 512,
        hint = "PNG/JPG/WebP；≤4MB；自动缩到 ≤512px（JPG 无透明）"),
    AssetSlot("splash", "App 内开屏（静态 / GIF / WebP）", listOf("png", "jpg", "jpeg", "webp", "gif"), targetPx = 1920, preserveAnimation = true,
        hint = "PNG/JPG/WebP/GIF；≤24MB；静态图自动缩到 ≤1920px，GIF 保留动画不缩放"),
    AssetSlot("bg-light", "亮色背景", listOf("png", "jpg", "jpeg", "webp"), targetPx = 2560,
        hint = "PNG/JPG/WebP；≤16MB；自动缩到 ≤2560px"),
    AssetSlot("bg-dark", "暗色背景", listOf("png", "jpg", "jpeg", "webp"), targetPx = 2560,
        hint = "PNG/JPG/WebP；≤16MB；自动缩到 ≤2560px"),
    AssetSlot("font-body", "正文字体（ttf / otf）", listOf("ttf", "otf"), isFont = true,
        hint = "ttf/otf；≤32MB；不自动处理"),
    AssetSlot("font-title", "标题字体（ttf / otf）", listOf("ttf", "otf"), isFont = true,
        hint = "ttf/otf；≤32MB；不自动处理"),
)

internal val ICON_LABELS = mapOf(
    "nav-music" to "底部导航 · 音乐", "nav-listen" to "底部导航 · 听书", "nav-zhome" to "底部导航 · Z家",
    "nav-movie" to "底部导航 · 影视", "nav-mine" to "底部导航 · 我的",
    "player-play" to "播放器 · 播放", "player-pause" to "播放器 · 暂停", "player-prev" to "播放器 · 上一首",
    "player-next" to "播放器 · 下一首", "player-queue" to "播放器 · 队列",
    "mini-play" to "小窗 · 播放", "mini-pause" to "小窗 · 暂停", "mini-close" to "小窗 · 关闭",
    "movie-danmaku" to "影视 · 弹幕", "movie-intro" to "影视 · 跳过片头", "movie-play" to "影视 · 播放",
    "movie-pause" to "影视 · 暂停", "movie-fullscreen" to "影视 · 全屏", "movie-exit-fullscreen" to "影视 · 退出全屏",
    "movie-outro" to "影视 · 跳过片尾", "movie-next" to "影视 · 下一个",
    "player-favorite" to "播放器 · 红心/喜欢", "player-download" to "播放器 · 下载", "player-comment" to "播放器 · 评论",
    "player-lyrics" to "播放器 · 歌词", "player-repeat" to "播放器 · 重复模式",
    "mini-favorite" to "小窗 · 红心/喜欢", "mini-download" to "小窗 · 下载",
    "movie-favorite" to "影视 · 收藏", "mv-favorite" to "MV · 红心/喜欢", "mv-download" to "MV · 下载", "mv-comment" to "MV · 评论",
)

internal fun currentFile(pack: SkinPack?, base: String): File? {
    val p = pack ?: return null
    return when (base) {
        "logo" -> p.assets.logo
        "logo-dark" -> p.assets.logoDark
        "splash" -> p.assets.splash
        "bg-light" -> p.assets.backgroundLight
        "bg-dark" -> p.assets.backgroundDark
        "font-body" -> p.assets.bodyFont
        "font-title" -> p.assets.titleFont
        else -> if (base.startsWith("icons/")) p.assets.icons[base.removePrefix("icons/")] else null
    }
}

internal fun displayName(ctx: Context, uri: Uri): String {
    runCatching {
        ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                val i = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (i >= 0) return c.getString(i) ?: ""
            }
        }
    }
    return uri.lastPathSegment ?: ""
}

internal fun extFor(ctx: Context, uri: Uri, name: String): String? {
    val fromName = name.substringAfterLast('.', "").lowercase()
    if (fromName.isNotBlank()) return fromName
    val mime = ctx.contentResolver.getType(uri)?.lowercase() ?: ""
    MimeTypeMap.getSingleton().getExtensionFromMimeType(mime)?.lowercase()?.let { if (it.isNotBlank()) return it }
    return when (mime) {
        "image/png" -> "png"
        "image/webp" -> "webp"
        "image/jpeg" -> "jpg"
        "image/gif" -> "gif"
        "font/ttf", "application/x-font-ttf", "application/font-sfnt" -> "ttf"
        "font/otf", "application/x-font-otf" -> "otf"
        else -> null
    }
}

/**
 * R-445：设置内皮肤资源可视化编辑。
 * 每个槽位选择图片/字体，写入当前皮肤包（SkinPackStore.updateAsset）；可移除（恢复默认）。
 * 不修改布局/位置/尺寸；系统启动页/桌面图标不在可改范围。
 */
@Composable
internal fun SkinResourcesSection(
    pack: SkinPack?,
    staged: Map<String, SkinAssetUpdate>,
    busy: Boolean,
    onPick: (AssetSlot) -> Unit,
    onRemove: (AssetSlot) -> Unit,
    onUndo: (AssetSlot) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            "选中后下方即时预览；图片会按槽位自动裁切/缩放/编码，保存时统一写入。各槽位格式、大小、尺寸和自动处理规则写在行内；系统启动页/桌面图标不变。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
        )
        Text("图片 / 开屏 / 背景 / 字体", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
        IMAGE_SLOTS.forEach { slot ->
            AssetRow(pack, slot, staged[slot.base], busy, onPick, onRemove, onUndo)
        }
        Text("固定图标槽位（共 ${SkinIconSlots.all.size} 个）", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
        SkinIconSlots.all.forEach { icon ->
            val slot = AssetSlot(
                "icons/$icon", ICON_LABELS[icon] ?: icon, listOf("png", "jpg", "jpeg", "webp"),
                targetPx = 96, cropSquare = true,
                hint = "PNG/JPG/WebP；自动裁成 96×96 PNG；JPG 无透明、白底保留；App 22dp/26dp 显示且不对自定义图 tint",
            )
            AssetRow(pack, slot, staged[slot.base], busy, onPick, onRemove, onUndo)
        }
    }
}

@Composable
private fun AssetRow(
    pack: SkinPack?,
    slot: AssetSlot,
    staged: SkinAssetUpdate?,
    busy: Boolean,
    onPick: (AssetSlot) -> Unit,
    onRemove: (AssetSlot) -> Unit,
    onUndo: (AssetSlot) -> Unit,
) {
    val ctx = LocalContext.current
    val current = currentFile(pack, slot.base)
    val removed = staged != null && staged.name == null
    val stagedBytes = if (!removed) staged?.bytes else null
    val stagedName = if (!removed) staged?.name else null
    val shownName = when {
        removed -> "保存后移除（恢复默认）"
        stagedName != null -> stagedName
        current != null -> current.name
        else -> "未设置（跟随默认）"
    }
    val canRemove = !removed && (current != null || stagedName != null)
    val bmp = remember(stagedBytes) {
        stagedBytes?.let { runCatching { BitmapFactory.decodeByteArray(it, 0, it.size) }.getOrNull() }
    }
    val currentStamp = current?.let { "${it.absolutePath}:${it.lastModified()}:${it.length()}" }
    val currentBmp = remember(currentStamp) {
        current?.let { runCatching { BitmapFactory.decodeFile(it.absolutePath) }.getOrNull() }
    }
    val preview = if (stagedBytes != null) bmp else if (!removed) currentBmp else null
    val typeface = remember(stagedBytes, current, currentStamp) {
        if (!slot.isFont) null else runCatching {
            val f = if (stagedBytes != null) {
                val ext = stagedName?.substringAfterLast('.', "ttf") ?: "ttf"
                File(ctx.cacheDir, "skin-font-preview-${slot.base}.$ext").also { it.writeBytes(stagedBytes) }
            } else current
            f?.let { Typeface.createFromFile(it) }
        }.getOrNull()
    }
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.32f)).padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (preview != null && !slot.isFont) {
                Image(
                    bitmap = preview.asImageBitmap(),
                    contentDescription = slot.label,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.size(if (slot.base.startsWith("icons/")) 48.dp else 64.dp).clip(RoundedCornerShape(8.dp)),
                )
            }
            Column(Modifier.weight(1f)) {
                Text(slot.label, style = MaterialTheme.typography.bodyMedium)
                Text(
                    shownName + (if (stagedBytes != null) " · ${stagedBytes.size / 1024}KB（暂存）" else ""),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (slot.hint.isNotBlank()) {
                    Text(slot.hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f))
                }
            }
            OutlinedButton(enabled = !busy, onClick = { onPick(slot) }) { Text("选择") }
            if (canRemove) {
                TextButton(enabled = !busy, onClick = { onRemove(slot) }) { Text("移除") }
            }
            if (removed) {
                TextButton(enabled = !busy, onClick = { onUndo(slot) }) { Text("撤销") }
            }
        }
        if (slot.isFont && typeface != null) {
            Text("字体预览 Aa 123 · mMusic", fontFamily = FontFamily(typeface), style = MaterialTheme.typography.bodyMedium)
        }
        if (slot.base.startsWith("icons/") && preview != null) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("实际占位 22dp（亮 / 暗）", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f))
                listOf(Color.White, Color(0xFF1E1E1E)).forEach { bg ->
                    Box(Modifier.size(38.dp).clip(RoundedCornerShape(8.dp)).background(bg), contentAlignment = Alignment.Center) {
                        Image(
                            bitmap = preview.asImageBitmap(),
                            contentDescription = null,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }
            }
        }
    }
}
