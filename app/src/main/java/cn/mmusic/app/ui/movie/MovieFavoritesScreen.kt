package cn.mmusic.app.ui.movie

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import cn.mmusic.app.ui.theme.posterColumns
import cn.mmusic.app.data.movie.MovieFavoriteStore
import cn.mmusic.app.data.movie.MovieItem

@Composable
fun MovieFavoritesScreen(
    onBack: () -> Unit,
    onOpen: (MovieItem, Int, Long) -> Unit,
) {
    val context = LocalContext.current
    var items by remember { mutableStateOf<List<MovieItem>>(emptyList()) }
    LaunchedEffect(Unit) { items = MovieFavoriteStore.load(context) }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回") }
            Text("我的收藏", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        }
        if (items.isEmpty()) {
            cn.mmusic.app.ui.components.AppStateView(
                title = "还没有收藏影视",
                message = "在播放页点星标即可收藏",
            )
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(posterColumns()),
                contentPadding = PaddingValues(16.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(items, key = { it.id }) { m ->
                    MoviePosterCard(m, Modifier.fillMaxWidth(), 160.dp) {
                        val h = cn.mmusic.app.data.resume.ResumeRepository.movie(context)
                        if (h?.item?.id == m.id) onOpen(m, h.episodeIndex, h.positionMs)
                        else onOpen(m, 0, -1L)
                    }
                }
            }
        }
    }
}
