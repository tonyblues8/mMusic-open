package cn.mmusic.app.data.model

/** 节目/搜索等入口拿到的 Track 常缺封面，用外部封面补上，保证播放页/小播放条有图。 */
fun Track.withCover(url: String?): Track {
    if (url.isNullOrBlank()) return this
    if (!al?.picUrl.isNullOrBlank()) return this
    return copy(al = (al ?: AlbumRef()).copy(picUrl = url))
}
