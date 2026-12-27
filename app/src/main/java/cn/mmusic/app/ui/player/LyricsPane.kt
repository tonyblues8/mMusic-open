package cn.mmusic.app.ui.player

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.mmusic.app.data.model.Lyrics

/** 歌词面板（R-178：从 PlayerScreen 抽出，逐字卡拉 OK 效果） */
@Composable
internal fun LyricsPane(lyrics: Lyrics, positionMs: Long, modifier: Modifier = Modifier.fillMaxSize()) {
    val listState = rememberLazyListState()
    val current = lyrics.indexAt(positionMs)
    LaunchedEffect(current) {
        if (current >= 0) listState.animateScrollToItem(index = current, scrollOffset = -220)
    }

    LazyColumn(
        state = listState,
        contentPadding = PaddingValues(vertical = 140.dp, horizontal = 24.dp),
        modifier = modifier,
    ) {
        itemsIndexed(lyrics.lines) { index, line ->
            val active = index == current
            if (active && line.chars.isNotEmpty()) {
                val annotated = buildAnnotatedString {
                    line.chars.forEach { c ->
                        // 逐字卡拉OK：已唱完的字用满色+加粗，未唱的字压到半透明（R-156）
                        val passed = positionMs >= c.startMs
                        withStyle(
                            SpanStyle(
                                color = if (passed) {
                                    cn.mmusic.app.ui.theme.TextOnDark
                                } else {
                                    cn.mmusic.app.ui.theme.TextOnDark.copy(alpha = 0.35f)
                                },
                                fontWeight = if (passed) FontWeight.SemiBold else FontWeight.Normal,
                            ),
                        ) { append(c.text) }
                    }
                }
                Text(
                    text = annotated,
                    fontSize = 20.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
                )
            } else {
                Text(
                    text = line.text,
                    color = if (active) cn.mmusic.app.ui.theme.TextOnDark else cn.mmusic.app.ui.theme.TextOnDark.copy(alpha = 0.45f),
                    fontSize = if (active) 20.sp else 16.sp,
                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
                )
            }
        }
    }
}