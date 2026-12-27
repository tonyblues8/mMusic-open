package cn.mmusic.app.ui.components

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import cn.mmusic.app.R
import cn.mmusic.app.data.model.toHttps
import cn.mmusic.app.ui.theme.LocalSkinAssets
import cn.mmusic.app.ui.theme.isDarkTheme
import coil.compose.AsyncImage
import coil.request.ImageRequest

/**
 * 统一的封面图。
 *
 * 网络封面拿不到（无封面 / 加载失败 / 地址为空）时，回退到 App 自己的图标，
 * 保证播放页、小播放条、列表不会出现空白方块。
 * 以后新增列表直接用这个，不要再用裸 AsyncImage。
 */
@Composable
fun AppCover(
    url: String?,
    contentDescription: String? = null,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
    colorFilter: androidx.compose.ui.graphics.ColorFilter? = null,
    /**
     * 第二候选地址：主地址加载失败时自动再试一次（R-552 Z家 cover.jpg → furl.jpg）。
     * 默认 null，保持原有调用方行为。
     */
    fallbackUrl: String? = null,
) {
    val context = LocalContext.current
    // R-441：皮肤包的 logo（亮/暗可选）作为界面内默认 logo / 懒加载占位；没有则回退桌面图标
    val assets = LocalSkinAssets.current
    val logoFile = assets.logoFor(isDarkTheme())
    // R-448：同路径替换 logo 后必须重新解码
    val logoStamp = logoFile?.let { "${it.absolutePath}:${it.lastModified()}:${it.length()}" }
    val icon = remember(context, logoStamp) {
        val packLogo = logoFile?.let { runCatching { BitmapFactory.decodeFile(it.absolutePath) }.getOrNull() }
        if (packLogo != null) {
            BitmapPainter(packLogo.asImageBitmap())
        } else {
            // 桌面图标是 adaptive-icon（XML），painterResource 不支持，这里先栅格化成 Bitmap
            val size = 256
            val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            val drawable = ContextCompat.getDrawable(context, R.mipmap.ic_launcher)
            if (drawable != null) {
                drawable.setBounds(0, 0, size, size)
                drawable.draw(Canvas(bmp))
            }
            BitmapPainter(bmp.asImageBitmap())
        }
    }
    val primary = url?.toHttps()?.takeIf { it.isNotBlank() }
    val fallback = fallbackUrl?.toHttps()?.takeIf { it.isNotBlank() && it != primary }
    var useFallback by remember(primary, fallback) { mutableStateOf(false) }
    val current = if (useFallback) fallback else primary
    AsyncImage(
        model = ImageRequest.Builder(context)
            .data(current)
            .crossfade(true)
            .build(),
        contentDescription = contentDescription,
        contentScale = contentScale,
        modifier = modifier,
        colorFilter = colorFilter,
        placeholder = icon,
        error = icon,
        fallback = icon,
        onError = {
            if (!useFallback && fallback != null) useFallback = true
        },
    )
}
