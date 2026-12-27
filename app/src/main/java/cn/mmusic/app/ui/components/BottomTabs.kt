package cn.mmusic.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Podcasts
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SmartDisplay
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import cn.mmusic.app.ui.theme.LocalElderMode
import androidx.compose.ui.unit.sp
import cn.mmusic.app.ui.Route

private data class Tab(val route: Route, val label: String, val icon: ImageVector, val slot: String)

private val TABS = listOf(
    // R-552：Z家 tab 已接入 9443 媒体站。
    Tab(Route.Home, "音乐", Icons.Default.MusicNote, "nav-music"),
    Tab(Route.Listen, "听书", Icons.Default.Headphones, "nav-listen"),
    Tab(Route.Discover, "Z家", Icons.Default.Podcasts, "nav-zhome"),
    Tab(Route.Movie, "影视", Icons.Default.Movie, "nav-movie"),
    Tab(Route.Mine, "我的", Icons.Default.Person, "nav-mine"),
)

@Composable
fun BottomTabs(current: Route, onSelect: (Route) -> Unit, translucent: Boolean = false) {
    val elder = LocalElderMode.current
    Column(
        Modifier
            .fillMaxWidth()
            .background(
                when {
                    translucent -> Color(0xB3000000)
                    cn.mmusic.app.ui.theme.isDarkTheme() -> MaterialTheme.colorScheme.background
                    else -> MaterialTheme.colorScheme.surface
                },
            ),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .height(if (elder) 68.dp else 56.dp)
                .padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TABS.forEach { tab ->
                val selected = tab.route == current
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .selectable(selected = selected, onClick = { onSelect(tab.route) })
                        .padding(vertical = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    SkinIcon(
                        slot = tab.slot,
                        fallback = tab.icon,
                        contentDescription = tab.label,
                        tint = when {
                            translucent && selected -> Color.White
                            translucent -> Color(0x99FFFFFF)
                            selected -> MaterialTheme.colorScheme.onBackground
                            else -> MaterialTheme.colorScheme.onBackground.copy(alpha = 0.6f)
                        },
                        modifier = Modifier.size(if (elder) 26.dp else 22.dp),
                    )
                    Text(
                        text = tab.label,
                        color = when {
                            translucent && selected -> Color.White
                            translucent -> Color(0x99FFFFFF)
                            selected -> MaterialTheme.colorScheme.onBackground
                            else -> MaterialTheme.colorScheme.onBackground.copy(alpha = 0.6f)
                        },
                        fontSize = 10.sp,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        style = MaterialTheme.typography.labelSmall,
                    )
                }
            }
        }
    }
}
