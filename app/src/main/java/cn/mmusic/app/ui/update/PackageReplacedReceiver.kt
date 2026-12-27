package cn.mmusic.app.ui.update

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import androidx.core.content.ContextCompat
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import cn.mmusic.app.MainActivity
import cn.mmusic.app.data.update.UpdateChecker

/**
 * 应用内升级完成后自动重新打开（R-133）。
 *
 * 新版本被安装后系统会发 ACTION_MY_PACKAGE_REPLACED；这里先尝试直接拉起主界面。
 * Android 10+ 对后台启动 Activity 有限制（详见 developer.android.com 的 secure-bal 文档），
 * 厂商 ROM 也可能拦，所以同时发一条「点我打开」的通知兜底。
 */
class PackageReplacedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        android.util.Log.d("mMusic", "package replaced: version=${UpdateChecker.currentVersion(context)}")
        // 已经装上了，把预约的延时启动撤掉，避免一会儿又弹一次
        runCatching { cancelRelaunch(context) }
        openAfterUpdate(context)
    }

    companion object {
        const val CHANNEL_ID = "update_done"
        const val NOTIF_ID = 1001
    }
}

/** 安装完成后的统一兜底：先发高优先级通知，再尝试直接拉起主界面。 */
internal fun openAfterUpdate(context: Context) {
    notifyUpdateReady(context)
    runCatching {
        context.startActivity(
            Intent(context, MainActivity::class.java).addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP,
            ),
        )
    }.onFailure {
        android.util.Log.w("mMusic", "update: 自动打开失败 ${it.message}")
    }
}

private fun notifyUpdateReady(context: Context) {
    runCatching {
        val manager = context.getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager?.createNotificationChannel(
                NotificationChannel(
                    PackageReplacedReceiver.CHANNEL_ID,
                    "升级完成",
                    NotificationManager.IMPORTANCE_HIGH,
                ),
            )
        }
        val open = PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(context, PackageReplacedReceiver.CHANNEL_ID)
            .setContentTitle("mMusic 已更新到 ${UpdateChecker.currentVersion(context)}")
            .setContentText("点此打开应用")
            .setSmallIcon(android.R.drawable.stat_notify_sync)
            .setContentIntent(open)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_EVENT)
            .setDefaults(NotificationCompat.DEFAULT_ALL)
            // 横幅/锁屏直接弹出；Android 14+ 需要「全屏通知」权限，没有就自动退化成横幅
            .apply {
                runCatching { setFullScreenIntent(open, true) }
            }
            .build()
        val canNotify = Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(
                context,
                android.Manifest.permission.POST_NOTIFICATIONS,
            ) == android.content.pm.PackageManager.PERMISSION_GRANTED
        if (canNotify && NotificationManagerCompat.from(context).areNotificationsEnabled()) {
            runCatching {
                NotificationManagerCompat.from(context).notify(
                    PackageReplacedReceiver.NOTIF_ID,
                    notification,
                )
            }
        }
    }
}
