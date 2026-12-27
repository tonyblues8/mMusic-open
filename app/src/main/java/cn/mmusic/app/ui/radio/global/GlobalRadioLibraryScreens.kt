package cn.mmusic.app.ui.radio.global

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import cn.mmusic.app.data.model.isRadio
import cn.mmusic.app.data.radio.RadioFavoritesStore
import cn.mmusic.app.data.radio.RadioHistoryStore
import kotlinx.coroutines.launch
import cn.mmusic.app.player.Playback
import cn.mmusic.app.ui.components.AppTopBar
import cn.mmusic.app.ui.components.EmptyBox
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** 电台收藏页（R-514）：复用公共 SongRow；播放中/收藏操作沿用全局 Playback 与 MiniPlayer。 */
@Composable
fun GlobalRadioFavoritesScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val stations by RadioFavoritesStore.stations.collectAsState()
    val playback by Playback.state.collectAsState()
    var confirmClear by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) { RadioFavoritesStore.init(context) }

    Column(Modifier.fillMaxSize()) {
        AppTopBar(
            title = "电台收藏",
            onBack = onBack,
            trailing = {
                if (stations.isNotEmpty()) {
                    IconButton(onClick = { confirmClear = true }) {
                        Icon(Icons.Default.DeleteSweep, contentDescription = "清空收藏")
                    }
                }
            },
        )
        if (stations.isEmpty()) {
            EmptyBox("还没有收藏电台", Modifier.fillMaxSize())
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 24.dp),
            ) {
                itemsIndexed(stations, key = { _, s -> s.stationUuid.ifBlank { s.name } }) { index, station ->
                    RadioStationSongRow(
                        index = index,
                        station = station,
                        isCurrent = playback.track?.isRadio == true &&
                            playback.track?.radioStation?.stationUuid == station.stationUuid,
                        onPlay = { Playback.playRadioStation(station) },
                        onRemove = { RadioFavoritesStore.toggle(context, station) },
                    )
                }
            }
        }
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("清空电台收藏") },
            text = { Text("确定清空全部已收藏电台吗？") },
            confirmButton = {
                TextButton(onClick = {
                    RadioFavoritesStore.clear(context)
                    confirmClear = false
                }) { Text("清空") }
            },
            dismissButton = {
                TextButton(onClick = { confirmClear = false }) { Text("取消") }
            },
        )
    }
}

/** 电台播放历史（R-514）：按日期分组，复用公共 SongRow；点击重播，更多菜单可删除单条。 */
@Composable
fun GlobalRadioHistoryScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val entries by RadioHistoryStore.entries.collectAsState()
    val playback by Playback.state.collectAsState()
    var confirmClear by remember { mutableStateOf(false) }
    val dayFormat = remember { SimpleDateFormat("yyyy年MM月dd日", Locale.CHINA) }

    LaunchedEffect(Unit) { RadioHistoryStore.init(context) }

    Column(Modifier.fillMaxSize()) {
        AppTopBar(
            title = "电台历史",
            onBack = onBack,
            trailing = {
                if (entries.isNotEmpty()) {
                    IconButton(onClick = { confirmClear = true }) {
                        Icon(Icons.Default.DeleteSweep, contentDescription = "清空历史")
                    }
                }
            },
        )
        if (entries.isEmpty()) {
            EmptyBox("还没有播放过电台", Modifier.fillMaxSize())
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 24.dp),
            ) {
                itemsIndexed(entries, key = { _, e -> "${e.station.stationUuid}-${e.timestamp}" }) { index, entry ->
                    val day = dayFormat.format(Date(entry.timestamp))
                    val prior = entries.getOrNull(index - 1)?.let { dayFormat.format(Date(it.timestamp)) }
                    if (index == 0 || day != prior) {
                        Text(
                            day,
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.7f),
                            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 4.dp),
                        )
                    }
                    RadioStationSongRow(
                        index = index,
                        station = entry.station,
                        isCurrent = playback.track?.isRadio == true &&
                            playback.track?.radioStation?.stationUuid == entry.station.stationUuid,
                        onPlay = { Playback.playRadioStation(entry.station) },
                        onRemove = { RadioHistoryStore.remove(context, entry.timestamp) },
                    )
                }
            }
        }
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("清空电台历史") },
            text = { Text("确定清空全部电台播放历史吗？") },
            confirmButton = {
                TextButton(onClick = {
                    RadioHistoryStore.clear(context)
                    confirmClear = false
                }) { Text("清空") }
            },
            dismissButton = {
                TextButton(onClick = { confirmClear = false }) { Text("取消") }
            },
        )
    }
}

/** 电台设置（R-514）：睡眠定时、数据源（7 个 Radio Browser 地址，tony 默认优先）。 */
@Composable
fun GlobalRadioSettingsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val remaining by cn.mmusic.app.data.radio.RadioSleepTimer.remainingSeconds.collectAsState()
    val currentProvider by cn.mmusic.app.data.radio.RadioBrowserClient.currentProviderName.collectAsState()
    var customMinutes by remember { mutableStateOf("30") }
    var probing by remember { mutableStateOf(false) }
    var switching by remember { mutableStateOf<String?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) { cn.mmusic.app.data.radio.RadioBrowserClient.ensureProvider() }

    Column(Modifier.fillMaxSize()) {
        AppTopBar(title = "电台设置", onBack = onBack)
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 24.dp),
        ) {
            item(key = "sleep") {
                cn.mmusic.app.ui.settings.SettingsSection("睡眠定时") {
                    if (remaining != null) {
                        val sec = remaining ?: 0L
                        Text(
                            "还剩 ${sec / 60} 分 ${sec % 60} 秒",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        TextButton(onClick = {
                            cn.mmusic.app.data.radio.RadioSleepTimer.cancel()
                            notice = "已取消睡眠定时"
                        }) { Text("取消定时") }
                    } else {
                        cn.mmusic.app.ui.settings.SettingsChoiceFlowRow(
                            options = listOf(
                                "15" to "15 分钟",
                                "30" to "30 分钟",
                                "45" to "45 分钟",
                                "60" to "60 分钟",
                                "90" to "90 分钟",
                                "120" to "120 分钟",
                            ),
                            selected = "",
                            onSelect = { value ->
                                value.toIntOrNull()?.let {
                                    cn.mmusic.app.data.radio.RadioSleepTimer.set(it)
                                    notice = "已设置 $it 分钟后暂停"
                                }
                            },
                        )
                        androidx.compose.foundation.layout.Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                        ) {
                            androidx.compose.material3.OutlinedTextField(
                                value = customMinutes,
                                onValueChange = { value -> customMinutes = value.filter { it.isDigit() }.take(3) },
                                label = { Text("自定义分钟") },
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                            )
                            androidx.compose.foundation.layout.Spacer(Modifier.padding(4.dp))
                            androidx.compose.material3.Button(
                                onClick = {
                                    val minutes = customMinutes.toIntOrNull()
                                    if (minutes != null && minutes in 1..480) {
                                        cn.mmusic.app.data.radio.RadioSleepTimer.set(minutes)
                                        notice = "已设置 $minutes 分钟后暂停"
                                    } else {
                                        notice = "请输入 1-480 分钟"
                                    }
                                },
                            ) { Text("设定") }
                        }
                    }
                    Text(
                        "到点后暂停公共播放器（音乐/电台共用同一播放核心）。",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.65f),
                    )
                }
            }
            item(key = "providers") {
                cn.mmusic.app.ui.settings.SettingsSection("电台数据源") {
                    Text(
                        "默认首选：${cn.mmusic.app.data.radio.RadioBrowserProviders.ordered.first().name}；不可用时按顺序自动回退。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.7f),
                    )
                    Text(
                        "当前：${currentProvider.ifBlank { "探测中…" }}",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    androidx.compose.material3.OutlinedButton(
                        onClick = {
                            scope.launch {
                                probing = true
                                runCatching { cn.mmusic.app.data.radio.RadioBrowserClient.refreshProvider() }
                                probing = false
                            }
                        },
                        enabled = !probing,
                    ) { Text(if (probing) "检测中…" else "重新检测数据源") }
                    cn.mmusic.app.data.radio.RadioBrowserProviders.ordered.forEach { provider ->
                        androidx.compose.foundation.layout.Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                        ) {
                            androidx.compose.material3.RadioButton(
                                selected = currentProvider == provider.name,
                                enabled = switching == null,
                                onClick = {
                                    scope.launch {
                                        switching = provider.name
                                        val ok = runCatching {
                                            cn.mmusic.app.data.radio.RadioBrowserClient.switchProvider(provider.name)
                                        }.getOrDefault(false)
                                        switching = null
                                        notice = if (ok) "已切换到 ${provider.name}" else "无法连接 ${provider.name}"
                                    }
                                },
                            )
                            androidx.compose.foundation.layout.Column(Modifier.weight(1f)) {
                                Text(provider.name, style = MaterialTheme.typography.bodyMedium)
                                Text(
                                    provider.baseUrl,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.55f),
                                )
                            }
                        }
                    }
                }
            }
            notice?.let { msg ->
                item(key = "notice") {
                    Text(
                        msg,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    )
                }
            }
        }
    }
}
