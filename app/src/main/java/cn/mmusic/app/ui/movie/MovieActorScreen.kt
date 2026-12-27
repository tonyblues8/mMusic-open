package cn.mmusic.app.ui.movie

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.mmusic.app.data.movie.MovieActorDetail
import cn.mmusic.app.data.movie.MovieItem
import cn.mmusic.app.data.movie.MovieRepository

@Composable
fun MovieActorScreen(
    name: String,
    onBack: () -> Unit,
    onOpenPlayer: (MovieItem) -> Unit,
) {
    val repo = remember { MovieRepository() }
    var detail by remember { mutableStateOf<MovieActorDetail?>(null) }
    var works by remember { mutableStateOf<List<MovieItem>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var expanded by remember { mutableStateOf(false) }

    LaunchedEffect(name) {
        loading = true
        detail = repo.actorDetail(name)
        works = repo.actorWorks(name)
        loading = false
    }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回") }
            Text("演员资料", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        }
        if (loading) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            return@Column
        }
        val d = detail
        if (d == null) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("没有找到演员资料", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            return@Column
        }
        LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
            item {
                Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(96.dp).clip(CircleShape)) {
                        if (d.pic.isNotBlank()) {
                            MovieCover(d.pic, d.name, Modifier.fillMaxSize(), ContentScale.Crop)
                        } else {
                            Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.secondary.copy(alpha = 0.15f)), contentAlignment = Alignment.Center) {
                                Text(d.name.take(1), color = MaterialTheme.colorScheme.secondary, fontSize = 30.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                    Spacer(Modifier.width(16.dp))
                    Column {
                        Text(d.name, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                        if (d.en.isNotBlank()) Text(d.en, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (d.alias.isNotBlank()) {
                            Text("别名：${d.alias}", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
            item {
                val fields = listOf(
                    "性别" to d.sex, "生日" to d.birthday, "身高" to d.height, "体重" to d.weight,
                    "血型" to d.blood, "地区" to d.area, "出生地" to d.birthArea, "学校" to d.school,
                    "IMDb" to d.imdb,
                ).filter { it.second.isNotBlank() }
                if (fields.isNotEmpty()) {
                    Column(
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp)
                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f), RoundedCornerShape(14.dp))
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        fields.chunked(2).forEach { row ->
                            Row(Modifier.fillMaxWidth()) {
                                row.forEach { (k, v) ->
                                    Text("$k：$v", fontSize = 12.sp, modifier = Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis)
                                }
                                if (row.size == 1) Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
            if (d.blurb.isNotBlank()) {
                item {
                    Column(Modifier.padding(16.dp)) {
                        Text("简介", fontWeight = FontWeight.SemiBold)
                        Text(
                            d.blurb,
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = if (expanded) Int.MAX_VALUE else 5,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            if (expanded) "收起" else "展开",
                            color = MaterialTheme.colorScheme.secondary,
                            fontSize = 12.sp,
                            modifier = Modifier.clickable { expanded = !expanded }.padding(top = 4.dp),
                        )
                    }
                }
            }
            if (works.isNotEmpty()) {
                item {
                    Text("参演作品", fontWeight = FontWeight.SemiBold, fontSize = 16.sp, modifier = Modifier.padding(16.dp))
                    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(works, key = { it.id }) { m ->
                            MoviePosterCard(m, Modifier.width(112.dp), 160.dp, titleFontSize = 12.sp) { onOpenPlayer(m) }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                }
            }
        }
    }
}
