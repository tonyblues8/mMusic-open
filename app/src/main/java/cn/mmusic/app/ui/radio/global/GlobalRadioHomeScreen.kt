package cn.mmusic.app.ui.radio.global

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import cn.mmusic.app.data.radio.RadioBrowserClient
import cn.mmusic.app.data.radio.RadioStation
import cn.mmusic.app.ui.components.AppTopBar
import cn.mmusic.app.ui.components.EmptyBox
import cn.mmusic.app.ui.components.ErrorBox
import cn.mmusic.app.ui.components.LoadingBox
import cn.mmusic.app.ui.components.RefreshContainer
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

/**
 * 全球电台首页（R-514）：热门/推荐/最新/随机 + 搜索/收藏/历史/设置入口。
 * 所有卡片、标题、空态、下拉刷新都复用 App 公共组件；播放入口由详情页和公共 MiniPlayer 提供。
 */
@Composable
fun GlobalRadioHomeScreen(
    onBack: () -> Unit,
    onOpenSearch: () -> Unit,
    onOpenFavorites: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenStation: (RadioStation) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var top by remember { mutableStateOf<List<RadioStation>>(emptyList()) }
    var latest by remember { mutableStateOf<List<RadioStation>>(emptyList()) }
    var random by remember { mutableStateOf<List<RadioStation>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var refreshing by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var reloadKey by remember { mutableIntStateOf(0) }

    suspend fun load(bypassCache: Boolean) {
        val loaded = coroutineScope {
            val topDeferred = async { runCatching { RadioBrowserClient.topStations(50, bypassCache) } }
            val latestDeferred = async { runCatching { RadioBrowserClient.latestStations(50, bypassCache) } }
            val randomDeferred = async { runCatching { RadioBrowserClient.randomStations(50, bypassCache) } }
            Triple(topDeferred.await(), latestDeferred.await(), randomDeferred.await())
        }
        top = loaded.first.getOrDefault(emptyList())
        latest = loaded.second.getOrDefault(emptyList())
        random = loaded.third.getOrDefault(emptyList())
        error = if (top.isEmpty() && latest.isEmpty() && random.isEmpty()) {
            listOf(loaded.first, loaded.second, loaded.third)
                .firstNotNullOfOrNull { it.exceptionOrNull()?.message }
                ?: "电台加载失败"
        } else {
            null
        }
    }

    LaunchedEffect(reloadKey) {
        loading = true
        error = null
        load(bypassCache = false)
        loading = false
    }

    Column(Modifier.fillMaxSize()) {
        AppTopBar(
            title = "全球电台",
            onBack = onBack,
            trailing = {
                IconButton(onClick = onOpenSearch) {
                    Icon(Icons.Default.Search, contentDescription = "搜索电台")
                }
                IconButton(onClick = onOpenFavorites) {
                    Icon(Icons.Default.FavoriteBorder, contentDescription = "电台收藏")
                }
                IconButton(onClick = onOpenHistory) {
                    Icon(Icons.Default.History, contentDescription = "播放历史")
                }
                IconButton(onClick = onOpenSettings) {
                    Icon(Icons.Default.Settings, contentDescription = "电台设置")
                }
            },
        )
        when {
            loading -> LoadingBox(Modifier.fillMaxSize())
            error != null && top.isEmpty() && latest.isEmpty() && random.isEmpty() -> ErrorBox(
                text = "电台加载失败：$error",
                modifier = Modifier.fillMaxSize(),
                onRetry = { reloadKey++ },
            )
            else -> RefreshContainer(
                isRefreshing = refreshing,
                onRefresh = {
                    scope.launch {
                        refreshing = true
                        load(bypassCache = true)
                        refreshing = false
                    }
                },
                modifier = Modifier.fillMaxSize(),
            ) {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 24.dp),
                ) {
                    item(key = "top") {
                        RadioStationRow(
                            title = "热门电台",
                            stations = top.take(12),
                            onOpenStation = onOpenStation,
                            action = "刷新",
                            onAction = {
                                scope.launch {
                                    refreshing = true
                                    load(bypassCache = true)
                                    refreshing = false
                                }
                            },
                        )
                    }
                    item(key = "recommend") {
                        RadioStationRow(
                            title = "为你推荐",
                            stations = top.shuffled().take(10),
                            onOpenStation = onOpenStation,
                        )
                    }
                    item(key = "random") {
                        RadioStationRow(
                            title = "随便听听",
                            stations = random.take(10),
                            onOpenStation = onOpenStation,
                            action = "换一批",
                            onAction = {
                                scope.launch {
                                    random = runCatching { RadioBrowserClient.randomStations(50) }
                                        .getOrDefault(emptyList())
                                }
                            },
                        )
                    }
                    item(key = "latest") {
                        RadioStationRow(
                            title = "最新电台",
                            stations = latest.take(12),
                            onOpenStation = onOpenStation,
                        )
                    }
                    if (top.isEmpty() && latest.isEmpty() && random.isEmpty()) {
                        item(key = "empty") {
                            EmptyBox("暂时没有电台", Modifier.fillMaxSize())
                        }
                    }
                }
            }
        }
    }
}
