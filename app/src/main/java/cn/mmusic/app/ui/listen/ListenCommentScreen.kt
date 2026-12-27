package cn.mmusic.app.ui.listen

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import cn.mmusic.app.data.ximalaya.listen.ListenApi
import cn.mmusic.app.ui.comment.CommentPanel

/** 听书评论页：复用音乐/视频共用的 CommentPanel，只换数据源。 */
@Composable
fun ListenCommentScreen(trackId: Long, onBack: () -> Unit) {
    val api = remember { ListenApi() }
    val backend = remember(api) { ListenCommentBackend(api) }
    CommentPanel(
        targetId = trackId,
        type = 0,
        embedded = false,
        onClose = onBack,
        backend = backend,
    )
}
