package cn.mmusic.app.ui.components

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import coil.ImageLoader
import coil.compose.AsyncImage
import coil.decode.ImageDecoderDecoder
import coil.decode.GifDecoder
import java.io.File

/**
 * R-441：App 内开屏（皮肤包 splash，支持静态图 + GIF/WebP 序列帧）。
 * 时长/进入主界面的时机由 App 控制（MainActivity 固定短时覆盖，不阻塞启动）；系统启动页仍固定。
 */
@Composable
fun SplashOverlay(file: File) {
    val context = LocalContext.current
    val loader = remember(context, file.absolutePath) {
        ImageLoader.Builder(context)
            .components {
                if (Build.VERSION.SDK_INT >= 28) add(ImageDecoderDecoder.Factory()) else add(GifDecoder.Factory())
            }
            .build()
    }
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        AsyncImage(
            model = file,
            contentDescription = null,
            imageLoader = loader,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
    }
}
