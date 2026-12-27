package cn.mmusic.app.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import cn.mmusic.app.player.Playback

/**
 * R-260：复制当前实际在用的播放地址（音频/MV/视频共用）。
 * 地址来自 `Playback.state.playingUrl`，和解析日志、player 实际请求的是同一条。
 */
fun copyPlayingUrl(context: Context) {
    val url = Playback.state.value.playingUrl
    if (url.isNullOrBlank()) {
        Toast.makeText(context, "暂无播放地址（本地文件或尚未解析完成）", Toast.LENGTH_SHORT).show()
        return
    }
    android.util.Log.d("mMusic", "copy playing url: $url")
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
    cm?.setPrimaryClip(ClipData.newPlainText("播放地址", url))
    Toast.makeText(context, "已复制播放地址", Toast.LENGTH_SHORT).show()
}
