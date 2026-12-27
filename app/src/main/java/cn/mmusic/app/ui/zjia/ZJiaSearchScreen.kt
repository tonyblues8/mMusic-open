package cn.mmusic.app.ui.zjia

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import cn.mmusic.app.data.zjia.ZJiaAlbum
import cn.mmusic.app.data.zjia.ZJiaApi
import cn.mmusic.app.ui.components.AppTopBar
import cn.mmusic.app.ui.components.EmptyBox
import cn.mmusic.app.ui.components.PagedGridContainer
import cn.mmusic.app.ui.components.PagedListState

/**
 * Z家搜索：原样把 kwd 交给 9443 searchalbum。
 * 服务端 2026-12-21 实测：空格 = 目录结果并集（或），& 是更严格条件；App 不把 & 改写成空格，也不拆 query。
 */
@Composable
fun ZJiaSearchScreen(
    onBack: () -> Unit,
    onOpenAlbum: (path: String, title: String, count: Int) -> Unit,
) {
    var keyword by remember { mutableStateOf("") }
    var submitted by remember { mutableStateOf("") }
    var requestId by remember { mutableIntStateOf(0) }
    val focusManager = LocalFocusManager.current

    val paged = remember(submitted, requestId) {
        if (submitted.isBlank()) {
            null
        } else {
            PagedListState<ZJiaAlbum>(pageSize = 500) { _, _ ->
                // 搜索接口一次返回全部（countc 即总数），无翻页参数。
                val result = ZJiaApi.search(submitted)
                result.albums to false
            }
        }
    }
    LaunchedEffect(paged) { paged?.initialLoad() }

    val submit = {
        val kw = keyword.trim()
        if (kw.isNotEmpty()) {
            submitted = kw
            requestId++
            focusManager.clearFocus()
        }
    }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).imePadding()) {
        AppTopBar(title = "搜索 Z家", onBack = onBack)
        OutlinedTextField(
            value = keyword,
            onValueChange = { keyword = it },
            placeholder = { Text("搜索目录（支持空格、&）") },
            singleLine = true,
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
            trailingIcon = {
                IconButton(onClick = submit) {
                    Icon(Icons.Default.Search, contentDescription = "搜索")
                }
            },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { submit() }),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
        )
        when {
            paged == null -> EmptyBox("输入目录名搜索 Z家媒体", Modifier.weight(1f))
            else -> Box(Modifier.weight(1f)) {
                PagedGridContainer(
                    state = paged,
                    columns = 2,
                    contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 24.dp),
                    emptyText = "没有找到相关目录",
                ) {
                    items(paged.items, key = { it.fdir }) { album ->
                        ZJiaAlbumGridCard(album) {
                            onOpenAlbum(album.path, album.title, album.count)
                        }
                    }
                }
            }
        }
    }
}
