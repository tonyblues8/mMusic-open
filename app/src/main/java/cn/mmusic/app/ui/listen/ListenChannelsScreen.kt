package cn.mmusic.app.ui.listen

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import cn.mmusic.app.data.ximalaya.listen.ListenApi
import cn.mmusic.app.data.ximalaya.listen.ListenChannel
import cn.mmusic.app.ui.components.AppTopBar

/** R-470：频道从听书起始页顶部图标进入，复用原有频道组/子频道数据组件。 */
@Composable
fun ListenChannelsScreen(
    onBack: () -> Unit,
    onOpenChannel: (ListenChannel) -> Unit,
) {
    val api = remember { ListenApi() }
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        AppTopBar(title = "频道", onBack = onBack)
        ListenChannelHome(
            api = api,
            onOpenChannel = onOpenChannel,
            modifier = Modifier.weight(1f),
        )
    }
}
