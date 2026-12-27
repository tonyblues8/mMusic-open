package cn.mmusic.app.ui.comment

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext

/** FG-01：独立影视评论页，复用公共 CommentPanel；数据源为 Maccms JSON。 */
@Composable
fun MovieCommentScreen(vodId: Long, onBack: () -> Unit) {
    val context = LocalContext.current
    val backend = remember(vodId, context) { MaccmsCommentBackend(context) }
    CommentPanel(
        targetId = vodId,
        type = 0,
        embedded = false,
        onClose = onBack,
        backend = backend,
    )
}
