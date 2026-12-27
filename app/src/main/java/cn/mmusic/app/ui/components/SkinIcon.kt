package cn.mmusic.app.ui.components

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import cn.mmusic.app.ui.theme.LocalSkinAssets

/** R-441：固定槽位图标（0.9.379）。皮肤包提供则用包图标，否则回退 Material 图标。 */
@Composable
fun SkinIcon(
    slot: String,
    fallback: ImageVector,
    contentDescription: String?,
    tint: Color,
    modifier: Modifier = Modifier,
) {
    val file = LocalSkinAssets.current.icon(slot)
    // R-448：包内替换图标路径不变，必须把 mtime/size 纳入 key，否则 remember 会留旧图
    val stamp = file?.let { "${it.absolutePath}:${it.lastModified()}:${it.length()}" }
    val bmp = remember(stamp) {
        file?.let { runCatching { BitmapFactory.decodeFile(it.absolutePath) }.getOrNull() }
    }
    if (bmp != null) {
        Image(
            bitmap = bmp.asImageBitmap(),
            contentDescription = contentDescription,
            modifier = modifier,
            contentScale = ContentScale.Fit,
        )
    } else {
        Icon(imageVector = fallback, contentDescription = contentDescription, tint = tint, modifier = modifier)
    }
}

/** 文字圆按钮（电影「弹/头/尾」）：包提供对应槽位图标则用图标，否则回退文字。 */
@Composable
fun SkinTextIcon(
    slot: String,
    text: String,
    color: Color,
    fontSize: TextUnit,
    iconSize: Dp,
    fontWeight: FontWeight = FontWeight.Bold,
) {
    val file = LocalSkinAssets.current.icon(slot)
    val stamp = file?.let { "${it.absolutePath}:${it.lastModified()}:${it.length()}" }
    val bmp = remember(stamp) {
        file?.let { runCatching { BitmapFactory.decodeFile(it.absolutePath) }.getOrNull() }
    }
    if (bmp != null) {
        Image(
            bitmap = bmp.asImageBitmap(),
            contentDescription = text,
            modifier = Modifier.size(iconSize),
            contentScale = ContentScale.Fit,
        )
    } else {
        Text(text = text, color = color, fontSize = fontSize, fontWeight = fontWeight)
    }
}
