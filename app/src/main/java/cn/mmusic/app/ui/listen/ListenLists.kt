package cn.mmusic.app.ui.listen

import cn.mmusic.app.data.ximalaya.listen.ListenAlbum
import cn.mmusic.app.data.ximalaya.listen.ListenTrack

/**
 * R-536：喜马拉雅搜索/分页接口可能跨页返回重复专辑或章节；不得直接用 id 作 Lazy key，
 * 否则 Compose 抛 IllegalArgumentException("Key ... was already used") 崩溃。
 * 只对渲染列表去重，PagedListState 仍保留原始条数计算下一页 offset。
 */
internal fun List<ListenAlbum>.uniqueAlbums(): List<ListenAlbum> = distinctBy { it.id }

internal fun List<ListenTrack>.uniqueTracks(): List<ListenTrack> = distinctBy { it.id }
