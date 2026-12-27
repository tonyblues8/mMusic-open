package cn.mmusic.app.ui.radio

import cn.mmusic.app.ui.components.RefreshContainer

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import cn.mmusic.app.ui.components.EmptyBox
import cn.mmusic.app.ui.components.AppTopBar
import cn.mmusic.app.ui.components.LoadingBox
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import cn.mmusic.app.data.api.CookieStore
import cn.mmusic.app.data.api.NeteaseClient
import cn.mmusic.app.data.api.RadioItem
import cn.mmusic.app.data.api.RadioRepository
import cn.mmusic.app.ui.components.CoverCard
import kotlinx.coroutines.launch

/** 某个主播的电台列表（R-148） */
@Composable
fun RadioUserScreen(uid: Long, name: String, onBack: () -> Unit, onOpenRadio: (Long) -> Unit) {
    val context = LocalContext.current
    val repo = remember { RadioRepository(NeteaseClient(CookieStore(context))) }
    val scope = rememberCoroutineScope()
    var radios by remember { mutableStateOf<List<RadioItem>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var refreshing by remember { mutableStateOf(false) }

    LaunchedEffect(uid) {
        radios = repo.userRadios(uid)
        loading = false
    }

    Column(Modifier.fillMaxSize()) {
        AppTopBar(title = name.ifBlank { "主播电台" }, onBack = onBack)
        if (loading) {
            LoadingBox()
            return
        }
        if (radios.isEmpty()) {
            EmptyBox("这位主播还没有电台")
            return
        }
        RefreshContainer(
            isRefreshing = refreshing,
            onRefresh = {
                refreshing = true
                scope.launch { radios = repo.userRadios(uid); refreshing = false }
            },
            modifier = Modifier.fillMaxSize(),
        ) {
        LazyColumn(contentPadding = PaddingValues(bottom = 24.dp), modifier = Modifier.fillMaxSize()) {
            items(radios.chunked(3)) { row ->
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                ) {
                    row.forEach { radio ->
                        CoverCard(
                            coverUrl = radio.picUrl,
                            title = radio.name,
                            subtitle = "${radio.programCount} 个节目",
                            modifier = Modifier.weight(1f),
                            onClick = { onOpenRadio(radio.id) },
                        )
                    }
                    repeat(3 - row.size) { Box(Modifier.weight(1f)) }
                }
            }
        }
        }
    }
}
