package cn.mmusic.app.ui.mv

import cn.mmusic.app.data.model.MvItem

/**
 * 视频播放列表种子（R-182）：从列表页进视频时把整批视频放进来，
 * 这样进入播放页后能像 MV tab 一样上下滑切换，而不是只播一条。
 */
object MvSeed {
    var items: List<MvItem> = emptyList()
        private set

    fun set(list: List<MvItem>) {
        items = list
    }

    fun clear() {
        items = emptyList()
    }
}
