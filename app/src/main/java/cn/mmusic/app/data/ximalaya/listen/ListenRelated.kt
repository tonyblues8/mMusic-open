package cn.mmusic.app.data.ximalaya.listen

/**
 * 相关专辑选择（R-466）：移植旧 zplayer.js `extractCoreWords` / `isTitleMatch` /
 * `getRelatedAlbums`，并保留旧版 xgalarms 兜底（PHP `ajaxgetmoresongnew` 的 hotWordAlbums）。
 * 纯函数，JVM 可测。
 */
internal object ListenRelated {
    private const val LIMIT = 12

    fun extractCoreWords(title: String): String {
        var t = title
        t = t.replace(Regex("[（(【\\[].*?[）)】\\]]"), "")
        t = t.replace(Regex("[《》<>]"), "")
        t = t.replace(Regex("[|｜].*$"), "")
        t = t.replace(Regex("\\s+.*$"), "")
        t = t.replace(Regex("(演播作品|演播|有声书|有声小说|广播剧|多人剧|作品|原著|全集|完结|连载|二月河|纪涵邦)"), "")
        t = t.replace(Regex("\\s+"), "")
        t = t.replace(Regex("[·•:：].*$"), "")
        return t
    }

    fun isTitleMatch(title: String, coreWords: String): Boolean {
        if (title.isBlank() || coreWords.isBlank()) return false
        val key = coreWords.take(4)
        return key.length >= 2 && title.contains(key)
    }

    /**
     * 搜索相关 > hotWordAlbums 标题相关 > hotWordAlbums 兜底（旧版 PHP 的 xgalbums 路径）。
     * 排除当前专辑，按 id 去重，最多 12 个。
     */
    fun select(
        albumId: Long,
        albumTitle: String,
        hotWords: List<ListenAlbum>,
        searched: List<ListenAlbum>,
    ): List<ListenAlbum> {
        val core = extractCoreWords(albumTitle)
        val fallbackRelated = hotWords.filter { it.id != albumId && isTitleMatch(it.title, core) }
        val fallbackOthers = hotWords.filter { it.id != albumId }
        val searchRelated = searched.filter { it.id != albumId && isTitleMatch(it.title, core) }
        val seen = mutableSetOf(albumId)
        val result = mutableListOf<ListenAlbum>()
        fun pushAll(list: List<ListenAlbum>) {
            for (item in list) {
                if (result.size >= LIMIT) return
                if (!seen.add(item.id)) continue
                result += item
            }
        }
        pushAll(searchRelated)
        pushAll(fallbackRelated)
        if (result.isEmpty()) pushAll(fallbackOthers)
        return result
    }
}
