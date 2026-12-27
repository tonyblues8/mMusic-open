package cn.mmusic.app.ui.genre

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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import cn.mmusic.app.ui.components.RefreshContainer
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import cn.mmusic.app.ui.components.LoadingBox
import cn.mmusic.app.ui.components.AppTopBar
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import cn.mmusic.app.data.api.CategoryRepository
import cn.mmusic.app.data.api.CookieStore
import cn.mmusic.app.data.api.NeteaseClient
import cn.mmusic.app.data.model.CatItem
import cn.mmusic.app.ui.components.HideOnScrollFilterBar
import cn.mmusic.app.ui.components.rememberFilterBarScrollState
import androidx.compose.ui.input.nestedscroll.nestedScroll

private val CATEGORY_NAMES = mapOf(0 to "语种", 1 to "风格", 2 to "场景", 3 to "情感", 4 to "主题")
private val CARD_COLORS = listOf(
    Color(0xFF7B4BC4), Color(0xFF2E7DD1), Color(0xFFC2703A), Color(0xFF2F8A5B), Color(0xFFB23B5B),
)

@Composable
fun GenreListScreen(onBack: () -> Unit, onOpen: (String) -> Unit) {
    val context = LocalContext.current
    val filterBar = rememberFilterBarScrollState()
    val repo = remember { CategoryRepository(NeteaseClient(CookieStore(context))) }
    var cats by remember { mutableStateOf<List<CatItem>>(emptyList()) }
    var category by remember { mutableIntStateOf(1) }
    var loading by remember { mutableStateOf(true) }
    var refreshing by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    suspend fun load() {
        cats = runCatching { repo.catList() }.getOrNull()?.first ?: cats
    }

    LaunchedEffect(Unit) {
        load()
        loading = false
    }

    Column(Modifier.fillMaxSize()) {
        AppTopBar(title = "全部曲风", onBack = onBack)

        if (loading) {
            LoadingBox()
            return
        }

        HideOnScrollFilterBar(filterBar) {
            LazyRow(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(CATEGORY_NAMES.keys.toList()) { key ->
                    FilterChip(
                        selected = category == key,
                        onClick = { category = key },
                        label = { Text(CATEGORY_NAMES[key] ?: "") },
                    )
                }
            }
        }

        val filtered = cats.filter { it.category == category }
        RefreshContainer(
            isRefreshing = refreshing,
            onRefresh = { scope.launch { refreshing = true; load(); refreshing = false } },
            modifier = Modifier.fillMaxSize().nestedScroll(filterBar.nestedScrollConnection),
        ) {
        LazyColumn(
            contentPadding = PaddingValues(16.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            items(filtered.chunked(2)) { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(bottom = 12.dp)) {
                    row.forEachIndexed { index, cat ->
                        val color = CARD_COLORS[(cat.name.hashCode() and 0x7FFFFFFF) % CARD_COLORS.size]
                        Column(
                            Modifier
                                .weight(1f)
                                .height(76.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(Brush.verticalGradient(listOf(color, color.copy(alpha = 0.6f))))
                                .clickable { onOpen(cat.name) }
                                .padding(12.dp),
                            verticalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(cat.name, color = MaterialTheme.colorScheme.onBackground, fontWeight = FontWeight.SemiBold)
                            Text("${cat.resourceCount} 个歌单", color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.8f), style = MaterialTheme.typography.labelSmall)
                        }
                    }
                    if (row.size == 1) Box(Modifier.weight(1f))
                }
            }
        }
        }
    }
}
