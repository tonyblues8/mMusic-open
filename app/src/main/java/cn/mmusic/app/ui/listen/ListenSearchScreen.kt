package cn.mmusic.app.ui.listen

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import cn.mmusic.app.data.ximalaya.listen.ListenAlbum
import cn.mmusic.app.data.ximalaya.listen.ListenApi
import cn.mmusic.app.ui.components.AppTopBar
import cn.mmusic.app.ui.components.EmptyBox
import cn.mmusic.app.ui.components.PagedGridContainer
import cn.mmusic.app.ui.components.PagedListState
import cn.mmusic.app.ui.theme.posterColumns

@Composable
fun ListenSearchScreen(
    onBack: () -> Unit,
    onOpenAlbum: (Long) -> Unit,
) {
    val api = remember { ListenApi() }
    var keyword by remember { mutableStateOf("") }
    var submitted by remember { mutableStateOf("") }
    val focusManager = LocalFocusManager.current

    val submit = {
        val kw = keyword.trim()
        if (kw.isNotEmpty()) {
            submitted = kw
            focusManager.clearFocus()
        }
    }

    val paged = remember(submitted) {
        if (submitted.isBlank()) null
        else PagedListState<ListenAlbum>(pageSize = 20) { offset, limit ->
            val page = offset / limit + 1
            val result = api.searchAlbums(submitted, page, limit)
            result.albums to result.hasMore
        }
    }
    LaunchedEffect(paged) { paged?.initialLoad() }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        AppTopBar(title = "搜索听书", onBack = onBack)
        OutlinedTextField(
            value = keyword,
            onValueChange = { keyword = it },
            placeholder = { Text("搜索专辑、主播") },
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
            paged == null -> EmptyBox("输入专辑名搜索喜马拉雅内容", Modifier.weight(1f))
            else -> Box(Modifier.weight(1f)) {
                PagedGridContainer(
                    state = paged,
                    columns = posterColumns(),
                    emptyText = "没有找到相关专辑",
                    contentPadding = PaddingValues(12.dp, 8.dp, 12.dp, 24.dp),
                ) {
                    items(paged.items.uniqueAlbums(), key = { it.id }) { album ->
                        ListenAlbumCard(album = album, onClick = { onOpenAlbum(album.id) })
                    }
                }
            }
        }
    }
}
