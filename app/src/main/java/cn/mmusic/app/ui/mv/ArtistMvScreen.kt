package cn.mmusic.app.ui.mv

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import cn.mmusic.app.ui.components.LoadingBox
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import cn.mmusic.app.data.api.AlbumRepository
import cn.mmusic.app.data.api.CookieStore
import cn.mmusic.app.data.api.NeteaseClient
import cn.mmusic.app.data.model.MvItem

/**
 * 歌手 MV：拉 /artist/mv 后交给 MvPagerScreen（与底部 MV tab 同一套播放界面）。
 */
@Composable
fun ArtistMvScreen(
    artistId: Long,
    startIndex: Int,
    onBack: () -> Unit,
    onOpenComments: (Long) -> Unit,
) {
    val context = LocalContext.current
    val repo = remember { AlbumRepository(NeteaseClient(CookieStore(context))) }
    var items by remember { mutableStateOf<List<MvItem>?>(null) }

    LaunchedEffect(artistId) {
        val (mvs, _) = repo.artistMvs(artistId, limit = 60)
        items = mvs.map { mv ->
            MvItem(
                id = mv.id,
                name = mv.name,
                cover = mv.imgurl16v9.ifBlank { mv.imgurl },
                artistName = null,
                playCount = mv.playCount,
                duration = mv.duration,
            )
        }
    }

    val list = items
    if (list == null) {
        LoadingBox()
        return
    }
    MvPagerScreen(
        items = list,
        startIndex = startIndex.coerceIn(0, (list.size - 1).coerceAtLeast(0)),
        onBack = onBack,
        onOpenComments = onOpenComments,
    )
}
