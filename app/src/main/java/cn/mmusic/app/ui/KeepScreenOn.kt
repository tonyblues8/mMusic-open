package cn.mmusic.app.ui

import android.app.Activity
import android.view.WindowManager
import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import java.util.WeakHashMap

/**
 * 共享「保持屏幕常亮」（R-432）：影视播放页 / MV / 音乐播放页的视频，都通过它申请/释放。
 *
 * 之前三个页面各自 `addFlags` / `clearFlags`：任一页面退出都会无条件清掉窗口上的
 * FLAG_KEEP_SCREEN_ON，把其它仍在播放视频的页面的常亮一起清掉（全屏看片时可能熄屏/锁屏）。
 * 这里按 Activity 做引用计数：只有最后一个持有者释放时才清标记；切全屏（转屏/重排）时页面重新
 * 申请（见 MoviePlayerScreen 的 fullscreen 效果），避免某些系统上转屏丢 flag。
 */
object KeepScreenOn {
    private val holders = WeakHashMap<Activity, Int>()

    fun acquire(activity: Activity) {
        synchronized(holders) {
            holders[activity] = (holders[activity] ?: 0) + 1
        }
        runCatching {
            activity.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    fun release(activity: Activity) {
        val left = synchronized(holders) {
            val n = ((holders[activity] ?: 0) - 1).coerceAtLeast(0)
            if (n == 0) {
                holders.remove(activity)
            } else {
                holders[activity] = n
            }
            n
        }
        if (left == 0) {
            runCatching {
                activity.window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }
        }
    }
}

/** 页面/组件级用法：组合期间持有常亮；[enabled] 为 false 时不持有（例如音乐页只有视频才需要）。 */
@Composable
fun KeepScreenOnEffect(enabled: Boolean = true, reassertKey: Any? = null) {
    val activity = LocalActivity.current ?: return
    val hold = enabled
    // reassertKey 变化（例如画面在页面/小窗/全屏之间切换）时重新申请一次，防止转屏/重排丢 window flag
    DisposableEffect(activity, hold, reassertKey) {
        if (hold) KeepScreenOn.acquire(activity)
        onDispose { if (hold) KeepScreenOn.release(activity) }
    }
}
