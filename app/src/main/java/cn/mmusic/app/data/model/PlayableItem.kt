package cn.mmusic.app.data.model

/**
 * 统一播放列表项：音频和 MV/视频都放进 Playback 的同一个 playlist。
 * 播放器按类型分别解析地址，但列表/索引/上一首下一首由 Playback 统一持有。
 */
sealed interface PlayableItem {
    val title: String
    val subtitle: String?
    val coverUrl: String?

    data class Audio(val track: Track) : PlayableItem {
        override val title: String get() = track.name
        override val subtitle: String? get() = track.artistsText.ifBlank { null }
        override val coverUrl: String? get() = track.al?.picUrl
    }

    data class Video(val item: MvItem) : PlayableItem {
        override val title: String get() = item.name
        override val subtitle: String? get() = item.artistName
        override val coverUrl: String? get() = item.cover
    }
}

fun List<Track>.asPlayableAudioItems(): List<PlayableItem> =
    map { PlayableItem.Audio(it) }

fun List<MvItem>.asPlayableVideoItems(): List<PlayableItem> =
    map { PlayableItem.Video(it) }
