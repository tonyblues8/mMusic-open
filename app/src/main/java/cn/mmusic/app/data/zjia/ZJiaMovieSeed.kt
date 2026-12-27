package cn.mmusic.app.data.zjia

import cn.mmusic.app.data.model.MvItem

/** R-581：Z家视频借用影视播放器时传入的目录队列（同目录视频，一条一行选集）。 */
data class ZJiaMovieSeed(
    val directory: String,
    val title: String,
    val items: List<MvItem>,
)
