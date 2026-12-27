package cn.mmusic.app.ui.mine

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import cn.mmusic.app.data.api.CollectionItem
import cn.mmusic.app.data.api.CollectionRepository
import cn.mmusic.app.data.api.CookieStore
import cn.mmusic.app.data.api.NeteaseClient
import cn.mmusic.app.data.api.UserRepository
import cn.mmusic.app.ui.components.AppTopBar
import cn.mmusic.app.ui.components.CoverCard
import cn.mmusic.app.ui.components.PagedGridContainer
import cn.mmusic.app.ui.components.PagedListState

/** 收藏全量页：歌单/专辑/歌手/MV/电台，统一 PagedGridContainer。 */
@Composable
fun CollectionScreen(
    kind: String,
    title: String,
    onBack: () -> Unit,
    onOpenPlaylist: (Long) -> Unit = {},
    onOpenAlbum: (Long) -> Unit = {},
    onOpenArtist: (Long) -> Unit = {},
    onOpenMv: (Long, String, String?, String?) -> Unit = { _, _, _, _ -> },
    onOpenMvQueue: ((List<cn.mmusic.app.data.model.MvItem>, Int) -> Unit)? = null,
    onOpenRadio: (Long) -> Unit = {},
) {
    val context = LocalContext.current
    val cookies = remember { CookieStore(context) }
    val repo = remember { CollectionRepository(NeteaseClient(cookies)) }
    val userRepo = remember { UserRepository(NeteaseClient(cookies), cookies) }

    val fetch: suspend (Int, Int) -> Pair<List<CollectionItem>, Boolean> = remember(kind, repo, userRepo) {
        { offset, limit ->
            when (kind) {
                "playlist" -> {
                    val uid = runCatching { userRepo.currentProfile()?.userId }.getOrNull() ?: 0L
                    if (uid <= 0) emptyList<CollectionItem>() to false
                    else {
                        val (list, more) = userRepo.playlists(uid, limit, offset)
                        list.map { CollectionItem(it.id, it.name, it.picUrl, "${it.trackCount} 首") } to more
                    }
                }
                "album" -> repo.albums(limit, offset)
                "artist" -> repo.artists(limit, offset)
                "mv" -> repo.mvs(limit, offset)
                "radio" -> repo.radios(limit, offset)
                else -> emptyList<CollectionItem>() to false
            }
        }
    }
    val paged = remember(fetch) { PagedListState(30, fetch) }

    LaunchedEffect(kind) { paged.initialLoad() }

    Column(Modifier.fillMaxSize()) {
        AppTopBar(title = title, onBack = onBack)
        PagedGridContainer(
            state = paged,
            columns = 3,
            resetKey = kind,
            contentPadding = PaddingValues(16.dp),
            emptyText = "还没有内容",
        ) {
            items(paged.items) { item ->
                CoverCard(
                    coverUrl = item.cover,
                    title = item.title,
                    subtitle = item.subtitle.ifBlank { item.artist },
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        when (kind) {
                            "playlist" -> onOpenPlaylist(item.id)
                            "album" -> onOpenAlbum(item.id)
                            "artist" -> onOpenArtist(item.id)
                            "mv" -> {
                                if (onOpenMvQueue != null) {
                                    val list = paged.items.map {
                                        cn.mmusic.app.data.model.MvItem(
                                            id = it.id, name = it.title, cover = it.cover,
                                            artistName = it.artist,
                                        )
                                    }
                                    onOpenMvQueue(list, paged.items.indexOf(item).coerceAtLeast(0))
                                } else {
                                    onOpenMv(item.id, item.title, item.cover, item.artist)
                                }
                            }
                            "radio" -> onOpenRadio(item.id)
                        }
                    },
                )
            }
        }
    }
}
