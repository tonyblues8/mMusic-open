package cn.mmusic.app.ui.movie

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.mmusic.app.data.movie.MovieItem

/**
 * 影视全局封面规格（与 docs/DESIGN-MOVIE.md 对齐）：
 * - 10dp 圆角，2:3 竖图裁切；
 * - 左上角最多 4 个 tag：年份 / 类型 / 地区 / 备注（更新至第 x 集、HD 中字等）；
 * - tag 黑底 55%、白字 10sp、4dp 圆角；不叠简介。
 */
@Composable
fun MoviePoster(
    item: MovieItem,
    modifier: Modifier = Modifier,
) {
    Box(modifier.clip(RoundedCornerShape(10.dp))) {
        MovieCover(
            item.pic,
            contentDescription = item.name,
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Crop,
        )
        Box(
            Modifier.fillMaxSize().background(
                androidx.compose.ui.graphics.Brush.verticalGradient(
                    listOf(Color.Black.copy(alpha = 0.30f), Color.Transparent, Color.Black.copy(alpha = 0.28f)),
                ),
            ),
        )
        val tags = listOf(item.year, item.typeName.ifBlank { item.clazz }, item.area, item.remarks)
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .distinct()
            .take(4)
        if (tags.isNotEmpty()) {
            Column(
                Modifier.align(Alignment.TopStart).padding(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                tags.forEach { tag ->
                    Text(
                        tag,
                        color = Color.White,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        modifier = Modifier
                            .background(Color.Black.copy(alpha = 0.58f), RoundedCornerShape(4.dp))
                            .padding(horizontal = 7.dp, vertical = 3.dp),
                    )
                }
            }
        }
    }
}


/** 全局影视卡：封面 tag + 标题 + 演员一行（小字、单行省略）。 */
@Composable
fun MoviePosterCard(
    item: MovieItem,
    modifier: Modifier = Modifier,
    imageHeight: Dp = 160.dp,
    titleFontSize: androidx.compose.ui.unit.TextUnit = 13.sp,
    onClick: () -> Unit,
) {
    Column(modifier.clickable(onClick = onClick)) {
        MoviePoster(item, Modifier.fillMaxWidth().height(imageHeight))
        Text(
            item.name,
            fontSize = titleFontSize,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 5.dp),
        )
        val cast = item.actor.replace(",", " / ").trim()
        if (cast.isNotBlank()) {
            Text(
                cast,
                fontSize = 10.sp,
                color = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
    }
}
