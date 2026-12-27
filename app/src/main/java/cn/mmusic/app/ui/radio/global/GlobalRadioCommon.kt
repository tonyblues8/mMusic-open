package cn.mmusic.app.ui.radio.global

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import cn.mmusic.app.data.radio.RadioStation
import cn.mmusic.app.ui.components.CoverCard
import cn.mmusic.app.ui.components.SectionTitle
import cn.mmusic.app.ui.components.SongRow

/** 电台卡片横滑区：复用公共 SectionTitle + CoverCard，不另写卡片。 */
@Composable
fun RadioStationRow(
    title: String,
    stations: List<RadioStation>,
    onOpenStation: (RadioStation) -> Unit,
    action: String? = null,
    onAction: (() -> Unit)? = null,
) {
    val visible = stations.distinctBy { it.stationUuid.ifBlank { it.name } }
    if (visible.isEmpty()) return
    SectionTitle(title, action = action, onAction = onAction)
    LazyRow(
        contentPadding = PaddingValues(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        items(visible, key = { it.stationUuid.ifBlank { it.name } }) { station ->
            CoverCard(
                coverUrl = station.favicon.takeIf { it.isNotBlank() },
                title = station.name.ifBlank { "未知电台" },
                subtitle = station.displayCountry,
                onClick = { onOpenStation(station) },
            )
        }
    }
}

/** 电台列表行：复用公共 SongRow（封面/标题/副标题/播放中指示/删除菜单）。 */
@Composable
fun RadioStationSongRow(
    index: Int,
    station: RadioStation,
    isCurrent: Boolean,
    onPlay: () -> Unit,
    onRemove: (() -> Unit)? = null,
) {
    SongRow(
        index = index,
        title = station.name.ifBlank { "未知电台" },
        subtitle = station.displayMeta,
        coverUrl = station.favicon.takeIf { it.isNotBlank() },
        duration = "直播",
        isCurrent = isCurrent,
        onClick = onPlay,
        onRemove = onRemove,
    )
}

/** 电台分享用系统分享面板（不另写分享弹层）。 */
fun shareRadioStation(context: Context, station: RadioStation) {
    val text = buildString {
        append(station.name.ifBlank { "未知电台" })
        if (station.country.isNotBlank()) append(" · ").append(station.country)
        station.homepage.takeIf { it.isNotBlank() }?.let { append("\n").append(it) }
        station.streamUrl.takeIf { it.isNotBlank() }?.let { append("\n").append(it) }
    }
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_SUBJECT, station.name.ifBlank { "全球电台" })
        putExtra(Intent.EXTRA_TEXT, text)
    }
    runCatching { context.startActivity(Intent.createChooser(send, "分享电台")) }
}
