package cn.mmusic.app.ui.zjia

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import cn.mmusic.app.ui.components.EmptyBox

/** R-564：Z家浏览权限只看 mMusic 账号用户组；未登录按 0 组处理。 */
object ZJiaAccessPolicy {
    const val VIP_ONLY_MESSAGE = "只有VIP用户才能浏览"

    fun canBrowse(isLoggedIn: Boolean, groupId: Int): Boolean = isLoggedIn && groupId > 2
}

@Composable
fun ZJiaVipGateScreen() {
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Text(
            "Z家",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(start = 18.dp, top = 10.dp, bottom = 4.dp),
        )
        Box(Modifier.fillMaxWidth().weight(1f)) {
            EmptyBox(ZJiaAccessPolicy.VIP_ONLY_MESSAGE)
        }
    }
}
