package cn.mmusic.app.data.zjia

/**
 * R-593：Z家目录再次进入 / 点击文件时的续播选择。
 *
 * - 文件：按 url 找到同类型（音频/视频）的最新历史，返回它的 resumeMs（开头/尾 5s 规则仍由
 *   ZJiaHistoryEntry.resumeMs / VideoResumePolicy 处理）。
 * - 目录：优先选「该目录内最近播放过的条目」（不是永远第一条）；没有历史才选第一个可播放条目。
 */
object ZJiaDirectoryResume {
    fun pick(items: List<ZJiaMedia>, history: List<ZJiaHistoryEntry>): ZJiaMedia? {
        val playable = items.filter { it.mediaType != ZJiaMediaType.UNKNOWN }
        if (playable.isEmpty()) return null
        val latest = latestEntry(playable, history)
        return latest?.let { entry -> playable.firstOrNull { it.networkUrl == entry.url } }
            ?: playable.first()
    }

    fun latestEntry(items: List<ZJiaMedia>, history: List<ZJiaHistoryEntry>): ZJiaHistoryEntry? {
        val byUrl = items
            .filter { it.mediaType != ZJiaMediaType.UNKNOWN }
            .associateBy { it.networkUrl }
        if (byUrl.isEmpty()) return null
        return history
            .filter { entry -> byUrl[entry.url]?.let { kindOf(entry.kind) == it.mediaType } == true }
            .maxByOrNull { it.updatedAt }
    }

    fun resumeMs(media: ZJiaMedia, history: List<ZJiaHistoryEntry>): Long =
        history
            .filter { it.url == media.networkUrl && kindOf(it.kind) == media.mediaType }
            .maxByOrNull { it.updatedAt }
            ?.resumeMs
            ?: 0L

    private fun kindOf(kind: ZJiaHistoryKind): ZJiaMediaType =
        if (kind == ZJiaHistoryKind.AUDIO) ZJiaMediaType.AUDIO else ZJiaMediaType.VIDEO
}
