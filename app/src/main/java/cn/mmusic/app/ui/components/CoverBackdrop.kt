package cn.mmusic.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import cn.mmusic.app.data.model.imageSized
import cn.mmusic.app.player.Playback
import cn.mmusic.app.ui.theme.LocalElderMode
import cn.mmusic.app.ui.theme.LocalSkinAssets
import cn.mmusic.app.ui.theme.isDarkTheme
import coil.compose.AsyncImage
import coil.request.ImageRequest

/**
 * 全局封面背景（R-152）：所有视图（首页/歌单/搜索/评论/我的/电台…）共用正在播放的封面氛围底。
 * 统一降饱和 + 压暗，保证前景文字可读；播放页与 MV 页有各自的背景，不叠加这一层。
 */
@Composable
fun CoverBackdrop(
    modifier: Modifier = Modifier,
    blurDp: Int = 18,
    saturation: Float = 0.45f,
    scrim: Float = 0.6f,
) {
    if (LocalElderMode.current) {
        Box(modifier.fillMaxSize().background(MaterialTheme.colorScheme.background))
        return
    }
    // R-441：皮肤包亮/暗背景优先；没有则继续用当前封面氛围底
    val assets = LocalSkinAssets.current
    val packBackground = assets.background(isDarkTheme())
    if (packBackground != null) {
        val ctx = LocalContext.current
        // R-448：同路径替换背景后不命中旧 Coil 内存缓存
        val bgRequest = ImageRequest.Builder(ctx)
            .data(packBackground)
            .memoryCacheKey("skin-bg:${packBackground.absolutePath}:${packBackground.lastModified()}:${packBackground.length()}")
            .build()
        Box(modifier.fillMaxSize()) {
            AsyncImage(
                model = bgRequest,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            // 很轻的底色遮罩，保证前景文字可读；不模糊/不裁切用户背景
            Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background.copy(alpha = 0.18f)))
        }
        return
    }
    val state by Playback.state.collectAsState()
    // 亮色主题用白色遮罩，否则 #2E2E2E 文字压在深色图上会看不清
    val dark = cn.mmusic.app.ui.theme.isDarkTheme()
    val scrimColor = if (dark) Color.Black else Color.White
    val cover = state.track?.al?.picUrl?.imageSized(600)
    Box(modifier.fillMaxSize()) {
        AsyncImage(
            model = cover,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            colorFilter = ColorFilter.colorMatrix(
                ColorMatrix().apply { setToSaturation(saturation) },
            ),
            modifier = Modifier.fillMaxSize().blur(blurDp.dp),
        )
        Box(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        listOf(
                            scrimColor.copy(alpha = scrim),
                            scrimColor.copy(alpha = (scrim + 0.1f).coerceAtMost(1f)),
                            scrimColor.copy(alpha = (scrim + 0.22f).coerceAtMost(1f)),
                        ),
                    ),
                ),
        )
    }
}

/**
 * P3：播放页/MV 用的皮肤包背景（比全局 CoverBackdrop 更暗的遮罩，保证播放器白色控件可读）。
 * 返回 true 表示已铺了包背景；false 表示没有包背景/长者模式，调用方走原封面/黑底。
 */
@Composable
fun SkinPackBackdrop(modifier: Modifier = Modifier, scrim: Float = 0.6f): Boolean {
    if (LocalElderMode.current) return false
    val bg = LocalSkinAssets.current.background(isDarkTheme()) ?: return false
    val ctx = LocalContext.current
    val bgRequest = ImageRequest.Builder(ctx)
        .data(bg)
        .memoryCacheKey("skin-bg:${bg.absolutePath}:${bg.lastModified()}:${bg.length()}")
        .build()
    Box(modifier.fillMaxSize()) {
        AsyncImage(
            model = bgRequest,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = scrim)))
    }
    return true
}
