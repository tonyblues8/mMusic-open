package cn.mmusic.app.ui.movie

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.mmusic.app.ui.theme.posterColumns
import cn.mmusic.app.data.movie.MovieActorItem
import cn.mmusic.app.data.movie.MovieActorType
import cn.mmusic.app.data.movie.MovieRepository
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter

@Composable
fun MovieActorListScreen(
    onBack: () -> Unit,
    onOpenActor: (String) -> Unit,
) {
    val repo = remember { MovieRepository() }
    var items by remember { mutableStateOf<List<MovieActorItem>>(emptyList()) }
    var total by remember { mutableStateOf(0) }
    var page by remember { mutableStateOf(1) }
    var pageCount by remember { mutableStateOf(1) }
    var typeId by remember { mutableStateOf(0) }
    var types by remember {
        mutableStateOf(
            listOf(
                MovieActorType(0, "全部", 0),
                MovieActorType(37, "内地", 0),
                MovieActorType(38, "港台", 0),
                MovieActorType(39, "日韩", 0),
                MovieActorType(40, "东南亚", 0),
                MovieActorType(41, "欧美", 0),
                MovieActorType(42, "其他", 0),
            ),
        )
    }
    var loading by remember { mutableStateOf(false) }
    var end by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val gridState = rememberLazyGridState()

    suspend fun load(reset: Boolean) {
        if (loading || (!reset && end)) return
        loading = true
        if (reset) { items = emptyList(); page = 1; end = false; error = null }
        val result = repo.actors(page, typeId)
        loading = false
        if (result == null) {
            error = "加载失败"
            return
        }
        items = (if (reset) result.items else items + result.items).distinctBy { it.id }
        total = result.total
        pageCount = result.pageCount
        end = result.page >= pageCount || result.items.isEmpty()
        if (!end) page = result.page + 1
    }

    LaunchedEffect(Unit) {
        val remote = repo.actorTypes()
        if (remote != null) types = listOf(MovieActorType(0, "全部", 0)) + remote
    }

    LaunchedEffect(typeId) { load(true) }
    LaunchedEffect(gridState, items.size) {
        snapshotFlow { gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1 }
            .distinctUntilChanged()
            .filter { it >= items.size - 6 && items.isNotEmpty() && !end }
            .collect { load(false) }
    }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回") }
            Text("全部演员", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            androidx.compose.foundation.layout.Spacer(Modifier.weight(1f))
            Text("$total 位", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(end = 12.dp))
        }
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(types.size) { i ->
                val type = types[i]
                val label = if (type.id == 0) "全部" else type.name.removeSuffix("明星")
                val selected = typeId == type.id
                Text(
                    if (type.count > 0) "$label ${type.count}" else label,
                    fontSize = 12.sp,
                    color = if (selected) androidx.compose.ui.graphics.Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .background(
                            if (selected) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.surfaceVariant,
                            androidx.compose.foundation.shape.RoundedCornerShape(12.dp),
                        )
                        .clickable { typeId = type.id }
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                )
            }
        }

        if (loading && items.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        } else if (error != null && items.isEmpty()) {
            cn.mmusic.app.ui.components.AppStateView(
                title = "加载失败",
                message = error,
                actionLabel = "重试",
                onAction = { loading = false; end = false; error = null },
            )
        } else {
            LazyVerticalGrid(
                state = gridState,
                columns = GridCells.Fixed(posterColumns()),
                contentPadding = PaddingValues(16.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                items(items, key = { it.id }) { a ->
                    Column(
                        Modifier.fillMaxWidth().clickable { onOpenActor(a.name) }.padding(4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Box(Modifier.size(86.dp).clip(CircleShape)) {
                            if (a.pic.isNotBlank()) {
                                MovieCover(a.pic, a.name, Modifier.fillMaxSize(), ContentScale.Crop)
                            } else {
                                Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) {
                                    Text(a.name.take(1), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 24.sp)
                                }
                            }
                        }
                        Text(a.name, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
                        if (a.area.isNotBlank()) Text(a.area, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                    }
                }
                if (loading && items.isNotEmpty()) {
                    item(span = { GridItemSpan(3) }) {
                        Box(Modifier.fillMaxWidth().height(52.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                    }
                }
            }
        }
    }
}
