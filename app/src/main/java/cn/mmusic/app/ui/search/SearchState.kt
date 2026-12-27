package cn.mmusic.app.ui.search

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import cn.mmusic.app.data.model.SearchSong

/**
 * 搜索页状态放在页面外：去播放页再返回时页面会重建，
 * rememberSaveable 只在 Activity 重建时生效，救不了这种导航。
 */
object SearchState {
    var keyword by mutableStateOf("")
    var results by mutableStateOf<List<SearchSong>>(emptyList())
    var searched by mutableStateOf("")
}
